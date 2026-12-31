package net.cinmnya.minebbs.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import net.cinmnya.minebbs.data.AuthGate
import net.cinmnya.minebbs.data.ChallengeRequired
import net.cinmnya.minebbs.data.DataRepo
import net.cinmnya.minebbs.data.ModAction

@Composable
fun ThreadScreen(
    url: String,
    onBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onReply: (String) -> Unit,
    onOpenWeb: (String) -> Unit
) {
    var refreshToken by remember { mutableIntStateOf(0) }
    var menuOpen by remember { mutableStateOf(false) }
    var modMenuOpen by remember { mutableStateOf(false) }
    var pendingSwitch by remember { mutableStateOf<ModAction?>(null) }
    var switching by remember { mutableStateOf(false) }
    var modNotice by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val (state, _) = rememberLoad(url, refreshToken) { DataRepo.thread(url) }
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val data = (state as? LoadState.Ok)?.value
    val topTitle = data?.prefix?.takeIf { it.isNotBlank() } ?: "帖子"

    pendingSwitch?.let { action ->
        AlertDialog(
            onDismissRequest = { if (!switching) pendingSwitch = null },
            title = { Text("确认版主操作") },
            text = { Text("确定要对当前主题执行「${action.label}」吗？") },
            confirmButton = {
                TextButton(
                    enabled = !switching,
                    onClick = {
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
                ) { Text(if (switching) "执行中…" else "确认") }
            },
            dismissButton = {
                TextButton(enabled = !switching, onClick = { pendingSwitch = null }) { Text("取消") }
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
        cm.setPrimaryClip(ClipData.newPlainText("MineBBS 链接", url))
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
        StateHost(state, onRetry = { refreshToken++ }) { data ->
            Column(Modifier.fillMaxSize()) {
                HtmlPage(
                    html = buildThreadPage(data, dark),
                    dark = dark,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    onLink = onOpenUrl
                )
                RowDivider()
                Button(
                    onClick = { onReply(data.id) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) { Text("写回复") }
            }
        }
    }
}
