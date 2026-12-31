package net.cinmnya.minebbs.ui

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.cinmnya.minebbs.data.AuthGate
import net.cinmnya.minebbs.data.ChallengeRequired
import net.cinmnya.minebbs.data.DataRepo
import net.cinmnya.minebbs.data.MineBbs

private data class AvatarPageInfo(
    val token: String,
    val avatarUrl: String?
)

@Composable
fun AvatarEditScreen(
    onBack: () -> Unit,
    onDone: () -> Unit,
    onOpenWeb: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var refreshToken by remember { mutableIntStateOf(0) }
    val (state, _) = rememberLoad("avatar-page", refreshToken) {
        val html = withContext(Dispatchers.IO) { MineBbs.get("${MineBbs.BASE}/account/avatar") }
        val doc = org.jsoup.Jsoup.parse(html, MineBbs.BASE)
        val token = doc.selectFirst("form[action*='/account/avatar'] input[name=_xfToken]")?.attr("value")
            ?: doc.selectFirst("input[name=_xfToken]")?.attr("value").orEmpty()
        val imgSrc = doc.selectFirst(".avatarCropper img, .js-croppedAvatar")?.attr("src")?.takeIf { it.isNotBlank() }
        val fullAvatar = imgSrc?.let { MineBbs.normalizeUrl(it) }
        AvatarPageInfo(token = token, avatarUrl = fullAvatar)
    }

    var pickedUri by remember { mutableStateOf<Uri?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            pickedUri = uri
            error = null
            notice = null
        }
    }

    fun readUriFile(uri: Uri): Triple<ByteArray, String, String>? {
        val resolver = context.contentResolver
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        val mime = resolver.getType(uri) ?: "image/jpeg"
        var name = "avatar.jpg"
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                c.getString(0)?.takeIf { it.isNotBlank() }?.let { name = it }
            }
        }
        return Triple(bytes, name, mime)
    }

    if (confirmDelete) {
        val token = (state as? LoadState.Ok)?.value?.token.orEmpty()
        AlertDialog(
            onDismissRequest = { if (!busy) confirmDelete = false },
            shape = RoundedCornerShape(18.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("删除头像", fontWeight = FontWeight.Bold) },
            text = { Text("确定要删除当前的自定义头像吗？", color = MaterialTheme.colorScheme.onSurfaceVariant) },
            confirmButton = {
                Button(
                    enabled = !busy,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = Color.White
                    ),
                    onClick = {
                        busy = true
                        error = null
                        scope.launch {
                            try {
                                val r = DataRepo.deleteAvatar(token)
                                confirmDelete = false
                                if (r.ok) {
                                    DataRepo.clear()
                                    AuthGate.finished.value += 1
                                    onDone()
                                } else {
                                    error = r.message ?: "删除失败"
                                }
                            } catch (e: ChallengeRequired) {
                                confirmDelete = false
                                AuthGate.open(e.url)
                            } catch (e: Exception) {
                                confirmDelete = false
                                error = e.message?.takeIf { it.isNotBlank() } ?: "删除失败"
                            } finally {
                                busy = false
                            }
                        }
                    }
                ) { Text(if (busy) "删除中…" else "删除") }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { confirmDelete = false }) { Text("取消") }
            }
        )
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
    ) {
        TopBar(
            title = "修改头像",
            onBack = onBack,
            actions = { OpenWebAction(onClick = onOpenWeb) }
        )
        StateHost(state, onRetry = { refreshToken++ }) { info ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val previewModel: Any? = pickedUri ?: info.avatarUrl
                Box(
                    modifier = Modifier
                        .size(132.dp)
                        .clip(CircleShape)
                        .border(2.5.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { picker.launch("image/*") },
                    contentAlignment = Alignment.Center
                ) {
                    if (previewModel != null) {
                        AsyncImage(
                            model = previewModel,
                            contentDescription = "头像预览",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            Icons.Filled.Person,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(56.dp)
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = if (pickedUri != null) "已选择新图片，点击下方保存" else "推荐使用不低于 400×400 像素的方图",
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(28.dp))

                OutlinedButton(
                    onClick = { picker.launch("image/*") },
                    enabled = !busy,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) { Text("从相册选择图片") }

                Spacer(Modifier.height(12.dp))

                Button(
                    enabled = !busy && pickedUri != null,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    onClick = {
                        val uri = pickedUri ?: return@Button
                        busy = true
                        error = null
                        notice = null
                        scope.launch {
                            try {
                                val fileData = withContext(Dispatchers.IO) { readUriFile(uri) }
                                if (fileData == null) {
                                    error = "无法读取所选图片"
                                } else {
                                    val r = DataRepo.uploadAvatar(
                                        token = info.token,
                                        bytes = fileData.first,
                                        fileName = fileData.second,
                                        mimeType = fileData.third
                                    )
                                    if (r.ok) {
                                        DataRepo.clear()
                                        AuthGate.finished.value += 1
                                        onDone()
                                    } else {
                                        error = r.message ?: "上传失败"
                                    }
                                }
                            } catch (e: ChallengeRequired) {
                                AuthGate.open(e.url)
                                error = "需要完成安全验证"
                            } catch (e: Exception) {
                                error = e.message?.takeIf { it.isNotBlank() } ?: "上传失败"
                            } finally {
                                busy = false
                            }
                        }
                    }
                ) {
                    if (busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Text("上传并保存")
                    }
                }

                Spacer(Modifier.height(12.dp))

                TextButton(
                    enabled = !busy,
                    onClick = { confirmDelete = true }
                ) {
                    Text("删除当前头像", color = MaterialTheme.colorScheme.error)
                }

                if (!error.isNullOrBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = error.orEmpty(),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                if (!notice.isNullOrBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = notice.orEmpty(),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        }
    }
}
