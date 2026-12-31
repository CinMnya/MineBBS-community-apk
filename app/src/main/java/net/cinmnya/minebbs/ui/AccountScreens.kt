package net.cinmnya.minebbs.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import net.cinmnya.minebbs.data.AccountStore
import net.cinmnya.minebbs.data.AuthGate
import net.cinmnya.minebbs.data.DataRepo
import net.cinmnya.minebbs.data.MineBbs

private data class MessageRow(
    val key: String,
    val title: String,
    val url: String,
    val sub: String?,
    val date: String?,
    val unread: Boolean,
    val avatar: String?
)

@Composable
fun MessagesTabScreen(onOpenUrl: (String) -> Unit, onLogin: () -> Unit) {
    val gate = AuthGate.finished.value
    val loggedIn = remember(gate) { MineBbs.isLoggedIn() }
    var segment by remember { mutableIntStateOf(0) }
    var reload by remember { mutableIntStateOf(0) }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        TopBar(title = "消息", actions = { if (loggedIn) RefreshAction { reload++ } })
        if (!loggedIn) {
            LoginRequired(
                title = "登录后查看消息",
                message = "通知和私信需要登录 MineBBS 才能读取。\n登录后这里会直接显示列表，不用打开网页。",
                action = "登录",
                onAction = onLogin
            )
        } else {
            TabRow(
                selectedTabIndex = segment,
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                Tab(selected = segment == 0, onClick = { segment = 0 }, text = { Text("通知") })
                Tab(selected = segment == 1, onClick = { segment = 1 }, text = { Text("私信") })
            }
            val (state, _) = rememberLoad(segment, reload, gate) {
                if (segment == 0) {
                    DataRepo.alerts().map { a ->
                        MessageRow(
                            key = a.id.ifBlank { a.url + "|" + a.title },
                            title = a.title,
                            url = a.url,
                            sub = listOfNotNull(a.who, a.snippet).joinToString(" · ").takeIf { it.isNotEmpty() },
                            date = a.date,
                            unread = a.unread,
                            avatar = a.avatar
                        )
                    }
                } else {
                    DataRepo.conversations().map { c ->
                        MessageRow(
                            key = c.id.ifBlank { c.url + "|" + c.title },
                            title = c.title,
                            url = c.url,
                            sub = listOfNotNull(
                                c.participants,
                                c.replies?.let { "$it 条回复" }
                            ).joinToString(" · ").takeIf { it.isNotEmpty() },
                            date = c.date,
                            unread = c.unread,
                            avatar = c.avatar
                        )
                    }
                }
            }
            StateHost(state, onRetry = { reload++ }) { list ->
                if (list.isEmpty()) {
                    val webUrl = if (segment == 0) "${MineBbs.BASE}/account/alerts" else "${MineBbs.BASE}/direct-messages/"
                    EmptyHint(
                        text = "暂时没有内容，或页面结构有变化。",
                        action = if (segment == 0) "在应用内打开通知页" else "在应用内打开消息中心",
                        onAction = { onOpenUrl(webUrl) }
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 16.dp)
                    ) {
                        itemsIndexed(list, key = { index, row -> row.key + "#" + index }) { _, row ->
                            MessageRowView(row) { onOpenUrl(row.url) }
                            RowDivider()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageRowView(row: MessageRow, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top
    ) {
        if (!row.avatar.isNullOrBlank()) {
            Box {
                AsyncImage(
                    model = row.avatar,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                )
                if (row.unread) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .size(9.dp)
                            .background(MaterialTheme.colorScheme.primary, CircleShape)
                    )
                }
            }
        } else {
            Box(
                Modifier
                    .padding(top = 8.dp)
                    .size(7.dp)
                    .background(
                        if (row.unread) MaterialTheme.colorScheme.primary else Color.Transparent,
                        CircleShape
                    )
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = row.title,
                fontSize = 14.5.sp,
                lineHeight = 20.sp,
                fontWeight = if (row.unread) FontWeight.SemiBold else FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            val meta = listOfNotNull(row.sub?.takeIf { it.isNotBlank() }, row.date).joinToString(" · ")
            if (meta.isNotEmpty()) {
                Text(
                    text = meta,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 3.dp)
                )
            }
        }
    }
}

@Composable
fun MeTabScreen(
    onOpenUrl: (String) -> Unit,
    onLogin: () -> Unit,
    onLoggedOut: () -> Unit,
    onAccounts: () -> Unit = {},
    onSettings: () -> Unit = {},
    onAbout: () -> Unit = {}
) {
    val gate = AuthGate.finished.value
    val loggedIn = remember(gate) { MineBbs.isLoggedIn() }
    val savedCount = remember(gate) { AccountStore.list().size }
    var reload by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    var confirmLogout by remember { mutableStateOf(false) }
    var loggingOut by remember { mutableStateOf(false) }

    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { if (!loggingOut) confirmLogout = false },
            shape = RoundedCornerShape(18.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    "退出登录",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Text(
                    "退出后需要重新登录才能发帖、查看消息，本机保存的这个账号也会一并移除。确定退出吗？",
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    enabled = !loggingOut,
                    shape = RoundedCornerShape(50),
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = Color.White
                    ),
                    onClick = {
                        loggingOut = true
                        scope.launch {
                            val cur = AccountStore.currentId()
                            DataRepo.logout()
                            cur?.let { AccountStore.remove(it) }
                            loggingOut = false
                            confirmLogout = false
                            onLoggedOut()
                        }
                    }
                ) { Text(if (loggingOut) "正在退出…" else "退出") }
            },
            dismissButton = {
                TextButton(enabled = !loggingOut, onClick = { confirmLogout = false }) {
                    Text("取消", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        TopBar(title = "我的", actions = {
            if (loggedIn) RefreshAction { reload++ }
            IconButton(onClick = onSettings) {
                Icon(Icons.Filled.Settings, contentDescription = "设置")
            }
        })
        if (!loggedIn) {
            LoginRequired(
                title = "尚未登录",
                message = "登录后可以发帖回帖、接收通知和私信、下载资源。\n账号密码只提交给 minebbs.com，不经过任何第三方服务器。",
                action = "登录 MineBBS",
                onAction = onLogin,
                footer = {
                    if (savedCount > 0) {
                        TextButton(onClick = onAccounts) {
                            Text("切换已保存的账号（$savedCount）", fontSize = 13.sp)
                        }
                    }
                    TextButton(onClick = onAbout) {
                        Text("关于", fontSize = 13.sp)
                    }
                }
            )
        } else {
            val (state, _) = rememberLoad("account", reload, gate) { DataRepo.account() }
            when (val s = state) {
                is LoadState.Error -> {
                    if (s.needLogin) {
                        LoginRequired(
                            title = "登录已过期",
                            message = "登录状态已经失效，需要重新登录。",
                            action = "重新登录",
                            onAction = onLogin
                        )
                    } else {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = s.message,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 13.5.sp
                                )
                                Spacer(Modifier.height(10.dp))
                                TextButton(onClick = { reload++ }) { Text("重试") }
                            }
                        }
                    }
                }
                is LoadState.Ok -> {
                    val info = s.value
                    Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val heroShape = RoundedCornerShape(16.dp)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(heroShape)
                                .background(MaterialTheme.colorScheme.surface, heroShape)
                                .border(0.6.dp, MaterialTheme.colorScheme.outlineVariant, heroShape)
                                .clickable(enabled = !info.profileUrl.isNullOrBlank()) {
                                    info.profileUrl?.let(onOpenUrl)
                                }
                                .padding(horizontal = 18.dp, vertical = 20.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val avatar = info.avatar
                                if (!avatar.isNullOrBlank()) {
                                    AsyncImage(
                                        model = avatar,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(66.dp)
                                            .clip(CircleShape)
                                            .border(2.5.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), CircleShape)
                                            .background(MaterialTheme.colorScheme.surfaceVariant)
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(66.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Filled.Person,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimary
                                        )
                                    }
                                }
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = info.username?.takeIf { it.isNotBlank() } ?: "MineBBS 用户",
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Black,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (info.isModerator) {
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = "版主",
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .background(MaterialTheme.colorScheme.secondaryContainer)
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = "个人主页与发帖记录 ›",
                                        fontSize = 12.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(top = 4.dp)
                                    )
                                }
                            }
                        }

                        if (info.isModerator) {
                            EntryGroupCard {
                                EntryRow(
                                    title = "版主面板",
                                    subtitle = "仪表盘、用户数据与版主日志"
                                ) {
                                    onOpenUrl(info.moderatorPanelUrl ?: "${MineBbs.BASE}/moderatorpanel/")
                                }
                                RowDivider(horizontalPadding = 16.dp)
                                val queueSub = if (info.approvalQueueCount > 0) {
                                    "当前有 ${info.approvalQueueCount} 项待审批"
                                } else {
                                    "审核待批准的主题、回复与资源"
                                }
                                EntryRow(
                                    title = if (info.approvalQueueCount > 0) "审批队列（${info.approvalQueueCount}）" else "审批队列",
                                    subtitle = queueSub
                                ) {
                                    onOpenUrl(info.approvalQueueUrl ?: "${MineBbs.BASE}/approval-queue/")
                                }
                            }
                        }

                        EntryGroupCard {
                            EntryRow("账户设置", "头像、邮箱、生日与个人资料") { onOpenUrl("${MineBbs.BASE}/account/account-details") }
                            RowDivider(horizontalPadding = 16.dp)
                            EntryRow("切换账号", "添加或切换本机保存的 MineBBS 账号") { onAccounts() }
                        }

                        EntryGroupCard {
                            EntryRow("关于", "版本、检查更新、致谢与开源信息") { onAbout() }
                            RowDivider(horizontalPadding = 16.dp)
                            EntryRow("退出登录", isDanger = true) { confirmLogout = true }
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                }
                else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        }
    }
}

@Composable
private fun MeTile(
    title: String,
    badge: String,
    accent: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface, shape)
            .border(0.6.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = badge,
            fontSize = 15.sp,
            fontWeight = FontWeight.Black,
            color = if (accent) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = title,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun EntryGroupCard(content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface, shape)
            .border(0.8.dp, MaterialTheme.colorScheme.outlineVariant, shape)
    ) {
        content()
    }
}

@Composable
private fun EntryRow(
    title: String,
    subtitle: String? = null,
    isDanger: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = if (isDanger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
        Text(
            text = "›",
            fontSize = 20.sp,
            color = if (isDanger) MaterialTheme.colorScheme.error.copy(alpha = 0.7f) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
        )
    }
}

@Composable
private fun LoginRequired(
    title: String,
    message: String,
    action: String,
    onAction: () -> Unit,
    footer: @Composable () -> Unit = {}
) {
    Box(
        Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = message,
                fontSize = 13.5.sp,
                lineHeight = 20.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(16.dp))
            Button(onClick = onAction) { Text(action) }
            footer()
        }
    }
}

@Composable
private fun EmptyHint(text: String, action: String, onAction: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = text,
                fontSize = 13.5.sp,
                lineHeight = 20.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onAction) { Text(action) }
        }
    }
}
