package net.cinmnya.minebbs.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import net.cinmnya.minebbs.data.UpdateDownloader
import net.cinmnya.minebbs.data.UpdateResult
import java.io.File
import java.util.Locale

private sealed interface UpdatePhase {
    data object Info : UpdatePhase
    data class Downloading(val progress: Float?) : UpdatePhase
    data class Ready(val file: File) : UpdatePhase
    data class Failed(val message: String, val fileReady: Boolean = false) : UpdatePhase
}

/** 检查更新弹窗：展示更新说明，支持应用内下载 APK 并调起系统安装。 */
@Composable
fun UpdateDialog(
    result: UpdateResult,
    onDismiss: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    var phase by remember(result) { mutableStateOf<UpdatePhase>(UpdatePhase.Info) }
    var job by remember(result) { mutableStateOf<Job?>(null) }
    var waitingPermission by remember(result) { mutableStateOf(false) }

    val hasNew = result.ok && result.newer
    val urls = remember(result) {
        result.urls.ifEmpty { listOfNotNull(result.downloadUrl, result.pageUrl) }
    }
    val pageLink = result.pageUrl ?: urls.firstOrNull()

    fun openPage() {
        if (!pageLink.isNullOrBlank()) onOpenUrl(pageLink)
    }

    DisposableEffect(lifecycleOwner, waitingPermission, phase) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && waitingPermission) {
                val ready = phase as? UpdatePhase.Ready
                if (ready != null && canInstallUnknownApps(context)) {
                    waitingPermission = false
                    if (!launchInstaller(context, ready.file)) {
                        phase = UpdatePhase.Failed(
                            "安装包已下载，但没能打开系统安装器。可以到下载页手动下载安装。",
                            fileReady = true
                        )
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun startDownload() {
        if (urls.isEmpty()) {
            phase = UpdatePhase.Failed("这个版本没有提供下载地址，请到下载页查看。", fileReady = true)
            return
        }
        job?.cancel()
        phase = UpdatePhase.Downloading(null)
        job = scope.launch {
            try {
                val file = UpdateDownloader.download(
                    context = context,
                    urls = urls,
                    expectedSize = result.size,
                    sha256 = result.sha256,
                    onProgress = { p -> phase = UpdatePhase.Downloading(p) }
                )
                phase = UpdatePhase.Ready(file)
                if (canInstallUnknownApps(context)) {
                    if (!launchInstaller(context, file)) {
                        phase = UpdatePhase.Failed(
                            "安装包已下载，但没能打开系统安装器。可以到下载页手动下载安装。",
                            fileReady = true
                        )
                    }
                } else {
                    waitingPermission = true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                phase = UpdatePhase.Failed(e.message ?: "下载失败，请检查网络后重试")
            }
        }
    }

    val dialogTitle = when {
        hasNew -> "发现新版本 v${result.version.orEmpty()}"
        result.ok -> "已是最新版本"
        else -> "检查更新失败"
    }
    val dialogActions = when {
        !result.ok || !hasNew -> listOf(
            DialogAction("知道了", DialogBtnStyle.Primary, onClick = onDismiss)
        )
        phase is UpdatePhase.Info -> buildList {
            add(DialogAction("更新", DialogBtnStyle.Primary) { startDownload() })
            if (!pageLink.isNullOrBlank()) {
                add(DialogAction("下载页", DialogBtnStyle.Secondary) {
                    onDismiss()
                    openPage()
                })
            }
            add(DialogAction("取消", DialogBtnStyle.Secondary, onClick = onDismiss))
        }
        phase is UpdatePhase.Downloading -> listOf(
            DialogAction("取消下载", DialogBtnStyle.Secondary) {
                job?.cancel()
                job = null
                phase = UpdatePhase.Info
            }
        )
        phase is UpdatePhase.Ready -> listOf(
            DialogAction(
                text = if (canInstallUnknownApps(context)) "安装" else "去允许",
                style = DialogBtnStyle.Primary
            ) {
                val ready = phase as UpdatePhase.Ready
                if (canInstallUnknownApps(context)) {
                    waitingPermission = false
                    if (!launchInstaller(context, ready.file)) {
                        phase = UpdatePhase.Failed(
                            "安装包已下载，但没能打开系统安装器。可以到下载页手动下载安装。",
                            fileReady = true
                        )
                    }
                } else {
                    waitingPermission = true
                    openUnknownSourcesSettings(context)
                }
            },
            DialogAction("稍后", DialogBtnStyle.Secondary) {
                job?.cancel()
                onDismiss()
            }
        )
        phase is UpdatePhase.Failed -> {
            val failed = phase as UpdatePhase.Failed
            if (failed.fileReady) {
                listOf(
                    DialogAction("打开下载页", DialogBtnStyle.Primary, enabled = !pageLink.isNullOrBlank()) {
                        job?.cancel()
                        onDismiss()
                        openPage()
                    },
                    DialogAction("关闭", DialogBtnStyle.Secondary, onClick = onDismiss)
                )
            } else {
                listOf(
                    DialogAction("重试", DialogBtnStyle.Primary) { startDownload() },
                    DialogAction("稍后", DialogBtnStyle.Secondary, onClick = onDismiss)
                )
            }
        }
        else -> listOf(DialogAction("关闭", DialogBtnStyle.Secondary, onClick = onDismiss))
    }

    AppDialog(
        onDismissRequest = {
            if (phase is UpdatePhase.Downloading) return@AppDialog
            job?.cancel()
            onDismiss()
        },
        title = dialogTitle,
        dismissOnClickOutside = phase !is UpdatePhase.Downloading,
        actions = dialogActions
    ) {
        Column(Modifier.fillMaxWidth()) {
            when {
                !result.ok -> Text(
                    text = result.message ?: "检查更新失败，请稍后再试",
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                )
                !hasNew -> Text(
                    text = "当前版本 v${AppSettings.appVersion} 已经是最新的了。",
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                )
                else -> {
                    val notes = result.notes?.take(2000)?.takeIf { it.isNotBlank() }
                    if (notes != null) {
                        Text(
                            text = notes,
                            fontSize = 13.5.sp,
                            lineHeight = 20.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 220.dp)
                                .verticalScroll(rememberScrollState())
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                    when (val p = phase) {
                        is UpdatePhase.Info -> {
                            Text(
                                text = buildString {
                                    append("当前版本 v${AppSettings.appVersion}")
                                    result.size?.let { append("，安装包 ${formatUpdateSize(it)}") }
                                    append("。点击「更新」会在应用内下载并覆盖安装，登录和设置不会丢失。")
                                },
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        is UpdatePhase.Downloading -> {
                            val progress = p.progress
                            if (progress != null) {
                                LinearProgressIndicator(
                                    progress = { progress },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = when {
                                    progress == null -> "正在连接下载服务器…"
                                    result.size != null -> {
                                        val done = (result.size * progress).toLong()
                                        val pct = (progress * 100).toInt().coerceIn(0, 100)
                                        "正在下载 $pct%（${formatUpdateSize(done)} / ${formatUpdateSize(result.size)}）"
                                    }
                                    else -> "正在下载 ${(progress * 100).toInt().coerceIn(0, 100)}%"
                                },
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        is UpdatePhase.Ready -> {
                            val allowed = canInstallUnknownApps(context)
                            Text(
                                text = if (allowed) {
                                    "安装包已下载完成，点「安装」打开系统安装界面。"
                                } else {
                                    "安装包已下载完成。请允许「MineBBS 社区」安装应用，返回后会自动弹出安装界面。"
                                },
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        is UpdatePhase.Failed -> {
                            Text(
                                text = p.message,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun canInstallUnknownApps(context: Context): Boolean =
    context.packageManager.canRequestPackageInstalls()

private fun openUnknownSourcesSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
        Uri.parse("package:${context.packageName}")
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

private fun launchInstaller(context: Context, file: File): Boolean = runCatching {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
}.isSuccess

private fun formatUpdateSize(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / 1024f / 1024f)
    bytes >= 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024f)
    else -> "$bytes B"
}
