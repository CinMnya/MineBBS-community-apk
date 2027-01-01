package net.cinmnya.minebbs.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import net.cinmnya.minebbs.data.AuthGate
import net.cinmnya.minebbs.data.ChallengeRequired
import net.cinmnya.minebbs.data.DataRepo
import net.cinmnya.minebbs.data.ModAction

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ThreadScreen(
    url: String,
    onBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onReply: (String) -> Unit,
    onOpenWeb: (String) -> Unit
) {
    var activeUrl by remember(url) { mutableStateOf(url) }
    var refreshToken by remember { mutableIntStateOf(0) }
    var menuOpen by remember { mutableStateOf(false) }
    var modMenuOpen by remember { mutableStateOf(false) }
    var showPagePicker by remember { mutableStateOf(false) }
    var pendingSwitch by remember { mutableStateOf<ModAction?>(null) }
    var switching by remember { mutableStateOf(false) }
    var modNotice by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val (state, _) = rememberLoad(activeUrl, refreshToken, initial = DataRepo.cachedThread(activeUrl)) {
        DataRepo.thread(activeUrl)
    }
    val dark = useDarkTheme()
    val context = LocalContext.current
    val data = (state as? LoadState.Ok)?.value
    val topTitle = data?.prefix?.takeIf { it.isNotBlank() } ?: "帖子"
    val baseThreadUrl = remember(url) {
        url.substringBefore("#").substringBefore("?")
            .replace(Regex("""/page-\d+/?$"""), "/")
            .trimEnd('/') + "/"
    }

    fun buildPageUrl(page: Int): String =
        if (page <= 1) baseThreadUrl else "${baseThreadUrl}page-$page"

    fun handleLink(linkUrl: String) {
        val clean = linkUrl.substringBefore("#").substringBefore("?")
        if (clean.startsWith(baseThreadUrl) && Regex("""^${Regex.escape(baseThreadUrl)}(?:page-\d+/?)?$""").matches(clean.trimEnd('/') + "/")) {
            activeUrl = linkUrl
            return
        }
        onOpenUrl(linkUrl)
    }

    if (showPagePicker && data != null && data.totalPages > 1) {
        AppDialog(
            onDismissRequest = { showPagePicker = false },
            title = "跳转到指定页",
            actions = listOf(
                DialogAction("取消", DialogBtnStyle.Secondary) { showPagePicker = false }
            )
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 280.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (p in 1..data.totalPages) {
                        val current = p == data.currentPage
                        val pillShape = RoundedCornerShape(8.dp)
                        Box(
                            modifier = Modifier
                                .width(44.dp)
                                .height(36.dp)
                                .clip(pillShape)
                                .background(
                                    if (current) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceVariant,
                                    pillShape
                                )
                                .clickable {
                                    showPagePicker = false
                                    if (p != data.currentPage) {
                                        activeUrl = buildPageUrl(p)
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "$p",
                                fontSize = 13.5.sp,
                                fontWeight = if (current) FontWeight.Bold else FontWeight.Medium,
                                color = if (current) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }

    pendingSwitch?.let { action ->
        AppConfirmDialog(
            onDismissRequest = { if (!switching) pendingSwitch = null },
            title = "确认版主操作",
            message = "确定要对当前主题执行「${action.label}」吗？",
            confirmText = if (switching) "执行中…" else "确认",
            cancelText = "取消",
            busy = switching,
            onConfirm = {
                switching = true
                modNotice = null
                scope.launch {
                    try {
                        val r = DataRepo.performModSwitch(
                            actionUrl = action.url,
                            token = data?.xfToken.orEmpty(),
                            referer = url
                        )
                        modNotice = r.message ?: if (r.ok) "操作已完成" else "操作失败"
                        if (r.ok) refreshToken++
                    } catch (e: ChallengeRequired) {
                        AuthGate.open(e.url)
                        modNotice = "需要完成安全验证"
                    } catch (e: Exception) {
                        modNotice = e.message?.takeIf { it.isNotBlank() } ?: "操作失败"
                    } finally {
                        switching = false
                        pendingSwitch = null
                    }
                }
            }
        )
    }

    fun share() {
        val title = data?.title ?: "MineBBS 帖子"
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, "$title\n$url")
        }
        runCatching { context.startActivity(Intent.createChooser(intent, "分享帖子")) }
    }

    fun copyLink() {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("MineBBS 链接", activeUrl))
        Toast.makeText(context, "已复制链接", Toast.LENGTH_SHORT).show()
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
    ) {
        TopBar(
            title = topTitle,
            onBack = onBack,
            actions = {
                if (!data?.modActions.isNullOrEmpty()) {
                    Box {
                        IconButton(onClick = { modMenuOpen = true }) {
                            Icon(Icons.Filled.Build, contentDescription = "版主管理")
                        }
                        DropdownMenu(expanded = modMenuOpen, onDismissRequest = { modMenuOpen = false }) {
                            data.modActions.forEach { action ->
                                DropdownMenuItem(
                                    text = { Text(action.label) },
                                    onClick = {
                                        modMenuOpen = false
                                        if (action.isSwitch) {
                                            pendingSwitch = action
                                        } else {
                                            onOpenUrl(action.url)
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
                IconButton(onClick = { share() }) {
                    Icon(Icons.Filled.Share, contentDescription = "分享")
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "更多")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("在应用内网页中打开") },
                            onClick = {
                                menuOpen = false
                                onOpenWeb(url)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("用系统浏览器打开") },
                            onClick = {
                                menuOpen = false
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("复制链接") },
                            onClick = {
                                menuOpen = false
                                copyLink()
                            }
                        )
                    }
                }
                RefreshAction { refreshToken++ }
            }
        )
        if (!modNotice.isNullOrBlank()) {
            Text(
                text = modNotice.orEmpty(),
                fontSize = 12.5.sp,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            )
            RowDivider()
        }
        StateHost(
            state = state,
            onRetry = { refreshToken++ },
            loadingContent = { ArticleDetailSkeleton() }
        ) { data ->
            Column(Modifier.fillMaxSize()) {
                HtmlPage(
                    html = buildThreadPage(data, dark),
                    dark = dark,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    onLink = ::handleLink
                )
                RowDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val inputShape = RoundedCornerShape(50)
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(inputShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant, inputShape)
                            .clickable { onReply(data.id) }
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "写下你的回复…",
                            fontSize = 13.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    val hasPaging = data.totalPages > 1 || data.prevPageUrl != null || data.nextPageUrl != null
                    if (hasPaging) {
                        val pagerShape = RoundedCornerShape(50)
                        Row(
                            modifier = Modifier
                                .height(40.dp)
                                .clip(pagerShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant, pagerShape)
                                .border(0.6.dp, MaterialTheme.colorScheme.outlineVariant, pagerShape),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val hasPrev = data.prevPageUrl != null || data.currentPage > 1
                            val hasNext = data.nextPageUrl != null || data.currentPage < data.totalPages
                            Box(
                                modifier = Modifier
                                    .height(40.dp)
                                    .clickable(enabled = hasPrev) {
                                        activeUrl = data.prevPageUrl ?: buildPageUrl(data.currentPage - 1)
                                    }
                                    .padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "‹",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (hasPrev) MaterialTheme.colorScheme.onSurface
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .height(40.dp)
                                    .clickable(enabled = data.totalPages > 1) { showPagePicker = true }
                                    .padding(horizontal = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${data.currentPage}/${data.totalPages}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .height(40.dp)
                                    .clickable(enabled = hasNext) {
                                        activeUrl = data.nextPageUrl ?: buildPageUrl(data.currentPage + 1)
                                    }
                                    .padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "›",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (hasNext) MaterialTheme.colorScheme.onSurface
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
