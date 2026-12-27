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
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import net.cinmnya.minebbs.data.DataRepo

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
    val (state, _) = rememberLoad(url, refreshToken) { DataRepo.thread(url) }
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val data = (state as? LoadState.Ok)?.value
    val topTitle = data?.prefix?.takeIf { it.isNotBlank() } ?: "帖子"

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
