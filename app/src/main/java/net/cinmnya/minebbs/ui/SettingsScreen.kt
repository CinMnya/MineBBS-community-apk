package net.cinmnya.minebbs.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.SingletonImageLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.cinmnya.minebbs.data.UpdateChecker
import net.cinmnya.minebbs.data.UpdateResult
import java.io.File

private const val REPO_URL = "https://github.com/CinMnya/MineBBS-community-apk"

/** 设置页：外观、浏览与发帖、缓存、关于和检查更新。 */
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var cacheSize by remember { mutableStateOf<Long?>(null) }
    var cacheTip by remember { mutableStateOf<String?>(null) }
    var clearing by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var update by remember { mutableStateOf<UpdateResult?>(null) }
    var tip by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        cacheSize = withContext(Dispatchers.IO) { dirSize(context.cacheDir) }
    }

    fun openExternal(url: String) {
        val ok = runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.isSuccess
        if (!ok) tip = "没有找到可用的浏览器，可以手动打开：$url"
    }

    update?.let { r ->
        val hasNew = r.ok && r.newer
        AlertDialog(
            onDismissRequest = { update = null },
            title = {
                Text(
                    when {
                        hasNew -> "发现新版本 v${r.version.orEmpty()}"
                        r.ok -> "已是最新版本"
                        else -> "检查更新失败"
                    }
                )
            },
            text = {
                Column {
                    if (hasNew) {
                        Text(
                            text = r.notes?.take(1200)?.takeIf { it.isNotBlank() } ?: "没有填写更新说明。",
                            fontSize = 13.5.sp,
                            lineHeight = 20.sp
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "当前版本 v${AppSettings.appVersion}。点「打开下载页」会用浏览器下载新版 APK，下载后直接覆盖安装即可。",
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            text = if (r.ok) "当前版本 v${AppSettings.appVersion} 已经是最新的了。"
                            else (r.message ?: "检查更新失败，请稍后再试"),
                            fontSize = 13.5.sp,
                            lineHeight = 20.sp
                        )
                    }
                }
            },
            confirmButton = {
                if (hasNew) {
                    TextButton(onClick = {
                        val url = r.downloadUrl ?: r.pageUrl
                        update = null
                        if (!url.isNullOrBlank()) openExternal(url)
                    }) { Text("打开下载页") }
                } else {
                    TextButton(onClick = { update = null }) { Text("知道了") }
                }
            },
            dismissButton = {
                if (hasNew) {
                    TextButton(onClick = { update = null }) { Text("稍后") }
                }
            }
        )
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
    ) {
        TopBar(title = "设置", onBack = onBack)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp)
        ) {
            SectionLabel("外观")
            Surface(color = MaterialTheme.colorScheme.surface) {
                Column {
                    listOf(0 to "跟随系统", 1 to "浅色", 2 to "深色").forEachIndexed { index, (mode, label) ->
                        if (index > 0) RowDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { AppSettings.changeThemeMode(mode) }
                                .padding(horizontal = 10.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = AppSettings.themeMode == mode,
                                onClick = { AppSettings.changeThemeMode(mode) }
                            )
                            Text(
                                text = label,
                                fontSize = 15.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            SectionLabel("浏览与发帖")
            Surface(color = MaterialTheme.colorScheme.surface) {
                Column {
                    SwitchRow(
                        title = "发帖、回复默认使用 Markdown",
                        subtitle = "开启后进入编辑页自动套用 [MD] 标签，关闭后可在编辑页手动打开",
                        checked = AppSettings.markdownDefault,
                        onChange = { AppSettings.changeMarkdownDefault(it) }
                    )
                    RowDivider()
                    SwitchRow(
                        title = "仅在 Wi-Fi 下加载图片",
                        subtitle = "使用移动网络时图片显示为占位块，省流量；Wi-Fi 下不受影响",
                        checked = AppSettings.wifiOnlyImages,
                        onChange = { AppSettings.changeWifiOnlyImages(it) }
                    )
                }
            }

            SectionLabel("存储")
            Surface(color = MaterialTheme.colorScheme.surface) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !clearing) {
                            if (clearing) return@clickable
                            clearing = true
                            cacheTip = null
                            scope.launch {
                                val freed = withContext(Dispatchers.IO) {
                                    val before = dirSize(context.cacheDir)
                                    runCatching {
                                        val loader = SingletonImageLoader.get(context)
                                        loader.memoryCache?.clear()
                                        loader.diskCache?.clear()
                                    }
                                    context.cacheDir.listFiles()?.forEach { f ->
                                        runCatching { f.deleteRecursively() }
                                    }
                                    before - dirSize(context.cacheDir)
                                }
                                cacheSize = withContext(Dispatchers.IO) { dirSize(context.cacheDir) }
                                cacheTip = "已清理 ${formatSize(freed.coerceAtLeast(0))}"
                                clearing = false
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "清除图片与网页缓存",
                            fontSize = 15.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = cacheTip ?: when (val size = cacheSize) {
                                null -> "正在计算缓存大小…"
                                else -> "当前占用约 ${formatSize(size)}，登录状态和设置不会受影响"
                            },
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                    if (clearing) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text(
                            text = "清除",
                            fontSize = 13.5.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            SectionLabel("关于")
            Surface(color = MaterialTheme.colorScheme.surface) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !checking) {
                                if (checking) return@clickable
                                checking = true
                                scope.launch {
                                    val r = UpdateChecker.check(AppSettings.appVersion)
                                    checking = false
                                    update = r
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "检查更新",
                                fontSize = 15.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "当前版本 v${AppSettings.appVersion}，通过 GitHub Release 检查",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                        if (checking) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Text(
                                text = "检查",
                                fontSize = 13.5.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    RowDivider()
                    SettingsLinkRow(
                        title = "开源仓库",
                        subtitle = "github.com/CinMnya/MineBBS-community-apk",
                        onClick = { openExternal(REPO_URL) }
                    )
                    RowDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "开源协议",
                                fontSize = 15.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "MIT License",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                    }
                }
            }

            if (!tip.isNullOrBlank()) {
                Text(
                    text = tip.orEmpty(),
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
                )
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        fontSize = 12.5.sp,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 18.dp, top = 18.dp, bottom = 6.dp)
    )
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(start = 16.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 15.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            modifier = Modifier.scale(0.82f)
        )
    }
}

@Composable
private fun SettingsLinkRow(title: String, subtitle: String, onClick: () -> Unit) {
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
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
        Text(
            text = "›",
            fontSize = 22.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun dirSize(dir: File?): Long {
    if (dir == null || !dir.exists()) return 0L
    return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
}

private fun formatSize(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> String.format("%.1f MB", bytes / 1024f / 1024f)
    bytes >= 1024L -> String.format("%.0f KB", bytes / 1024f)
    else -> "$bytes B"
}
