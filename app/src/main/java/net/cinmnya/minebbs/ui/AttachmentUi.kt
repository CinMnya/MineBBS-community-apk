package net.cinmnya.minebbs.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import net.cinmnya.minebbs.data.AttachmentSlot
import net.cinmnya.minebbs.data.AuthGate
import net.cinmnya.minebbs.data.ChallengeRequired
import net.cinmnya.minebbs.data.DataRepo
import java.util.Locale

/** 选好还没发送（或正在上传）的附件。 */
data class PendingAttachment(
    val key: Long,
    val uri: Uri,
    val name: String,
    val size: Long,
    val uploading: Boolean = false,
    val uploaded: Boolean = false,
    val error: String? = null
)

@Stable
class AttachmentState {
    val items = mutableStateListOf<PendingAttachment>()
    var notice by mutableStateOf<String?>(null)
    private var seq = 0L

    val uploading: Boolean get() = items.any { it.uploading }
    val hasFailed: Boolean get() = items.any { it.error != null }
    val isEmpty: Boolean get() = items.isEmpty()

    fun nextKey(): Long = seq++
    fun clear() {
        items.clear()
        notice = null
    }
    fun remove(key: Long) {
        items.removeAll { it.key == key }
        if (items.isEmpty()) notice = null
    }
    fun update(key: Long, change: (PendingAttachment) -> PendingAttachment) {
        val i = items.indexOfFirst { it.key == key }
        if (i >= 0) items[i] = change(items[i])
    }
}

@Composable
fun rememberAttachmentState(): AttachmentState = remember { AttachmentState() }

class AttachmentActions(
    val pick: () -> Unit,
    val retry: (PendingAttachment) -> Unit
)

/**
 * 附件选择与上传。slot 来自当前页面表单；表单换了（比如刷新后 hash 变了）会清掉之前的附件，避免传上去却关联不到。
 */
@Composable
fun rememberAttachmentPicker(
    state: AttachmentState,
    slot: AttachmentSlot?,
    referer: String
): AttachmentActions {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var boundUrl by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(slot?.uploadUrl) {
        val url = slot?.uploadUrl ?: return@LaunchedEffect
        val old = boundUrl
        if (old != null && old != url && state.items.isNotEmpty()) {
            state.clear()
            state.notice = "页面已刷新，附件需要重新选择"
        }
        boundUrl = url
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty() || slot == null) return@rememberLauncherForActivityResult
        val rejected = mutableListOf<String>()
        uris.forEach { uri ->
            val meta = readFileMeta(context, uri)
            if (!acceptedBy(slot, meta.name)) {
                rejected += meta.name
                return@forEach
            }
            val item = PendingAttachment(
                key = state.nextKey(),
                uri = uri,
                name = meta.name,
                size = meta.size,
                uploading = true
            )
            state.items.add(item)
            uploadAttachment(context, scope, state, slot, referer, item)
        }
        state.notice = if (rejected.isNotEmpty()) "不支持的文件类型：${rejected.joinToString("、")}" else null
    }

    val pick: () -> Unit = pick@{
        if (slot == null) return@pick
        state.notice = null
        runCatching { launcher.launch(arrayOf("*/*")) }
            .onFailure { state.notice = "没有找到可用的文件选择器" }
    }
    return AttachmentActions(
        pick = pick,
        retry = { item ->
            val currentSlot = slot
            if (currentSlot != null) {
                state.update(item.key) { it.copy(uploading = true, uploaded = false, error = null) }
                uploadAttachment(context, scope, state, currentSlot, referer, item)
            }
        }
    )
}

private fun uploadAttachment(
    context: Context,
    scope: CoroutineScope,
    state: AttachmentState,
    slot: AttachmentSlot,
    referer: String,
    item: PendingAttachment
) {
    scope.launch {
        try {
            DataRepo.uploadAttachment(context, slot, item.uri, item.name, item.size, referer)
            state.update(item.key) { it.copy(uploading = false, uploaded = true, error = null) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ChallengeRequired) {
            AuthGate.open(e.url)
            state.update(item.key) {
                it.copy(uploading = false, uploaded = false, error = "需要完成安全验证后重试")
            }
        } catch (e: Exception) {
            state.update(item.key) {
                it.copy(uploading = false, uploaded = false, error = friendlyError(e))
            }
        }
    }
}

private fun acceptedBy(slot: AttachmentSlot, name: String): Boolean {
    if (slot.accept.isEmpty()) return true
    val lower = name.lowercase(Locale.ROOT)
    return slot.accept.any { ext ->
        val e = ext.trim().lowercase(Locale.ROOT)
        e.isNotEmpty() && (lower.endsWith(if (e.startsWith(".")) e else ".$e"))
    }
}

private data class FileMeta(val name: String, val size: Long)

private fun readFileMeta(context: Context, uri: Uri): FileMeta {
    var name = ""
    var size = -1L
    runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null, null, null
        )?.use { c ->
            if (c.moveToFirst()) {
                val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (ni >= 0 && !c.isNull(ni)) name = c.getString(ni).orEmpty()
                val si = c.getColumnIndex(OpenableColumns.SIZE)
                if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
            }
        }
    }
    if (name.isBlank()) {
        name = uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "附件"
    }
    if (size < 0) {
        size = runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        }.getOrDefault(-1L)
    }
    return FileMeta(name, size)
}

fun formatAttachmentSize(bytes: Long): String = when {
    bytes < 0 -> ""
    bytes >= 1024L * 1024L -> String.format(Locale.ROOT, "%.1f MB", bytes / 1024f / 1024f)
    bytes >= 1024L -> String.format(Locale.ROOT, "%.0f KB", bytes / 1024f)
    else -> "$bytes B"
}

/** 选好和已上传的附件列表，带移除/重试。 */
@Composable
fun AttachmentList(
    state: AttachmentState,
    onRemove: (PendingAttachment) -> Unit,
    onRetry: (PendingAttachment) -> Unit,
    modifier: Modifier = Modifier
) {
    if (state.items.isEmpty() && state.notice.isNullOrBlank()) return
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        state.items.forEach { item ->
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(start = 10.dp, end = 2.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = item.name,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val size = formatAttachmentSize(item.size)
                        val status = when {
                            item.uploading -> "上传中…"
                            item.error != null -> item.error
                            item.uploaded -> "已上传"
                            else -> "等待上传"
                        }
                        Text(
                            text = if (size.isNotEmpty()) "$size · $status" else status,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            color = if (item.error != null) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (item.uploading) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(6.dp))
                    } else if (item.error != null) {
                        TextButton(
                            onClick = { onRetry(item) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                        ) { Text("重试", fontSize = 12.5.sp) }
                    }
                    TextButton(
                        onClick = { onRemove(item) },
                        enabled = !item.uploading,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) { Text("移除", fontSize = 12.5.sp) }
                }
            }
        }
        state.notice?.takeIf { it.isNotBlank() }?.let { text ->
            Text(
                text = text,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 2.dp)
            )
        }
    }
}

/** 工具栏里的「添加附件」按钮，和 Markdown 之类的功能放在一排。 */
@Composable
fun AttachmentPickButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
        modifier = modifier.height(32.dp),
        shape = RoundedCornerShape(8.dp)
    ) {
        Text("添加附件", fontSize = 12.sp)
    }
}
