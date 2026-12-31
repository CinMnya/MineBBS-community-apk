package net.cinmnya.minebbs.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import net.cinmnya.minebbs.data.AuthGate
import net.cinmnya.minebbs.data.ChallengeRequired
import net.cinmnya.minebbs.data.DataRepo

/**
 * 原生新建私信页：收件人、标题、正文（支持 Markdown），直接向 minebbs.com 提交。
 * url 是会员页「发送私信」的地址（/direct-messages/add?to=xxx）；toName 是预填的收件人。
 */
@Composable
fun NewConversationScreen(
    url: String,
    toName: String,
    onBack: () -> Unit,
    onOpenWeb: () -> Unit,
    onDone: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val (state, reload) = rememberLoad(url) { DataRepo.conversationForm(url) }
    val initialTo = remember(url, toName) {
        toName.takeIf { it.isNotBlank() }
            ?: runCatching { Uri.parse(url).getQueryParameter("to") }.getOrNull().orEmpty()
    }
    var recipients by remember(initialTo) { mutableStateOf(initialTo) }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf(TextFieldValue("")) }
    // 私信默认按普通文本发送，需要时再点工具条里的 Markdown
    var markdown by remember { mutableStateOf(false) }
    val attachments = rememberAttachmentState()
    val loadedForm = (state as? LoadState.Ok)?.value
    val attachActions = rememberAttachmentPicker(attachments, loadedForm?.upload, url)
    var submitting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var needWeb by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
            .imePadding()
    ) {
        TopBar(
            title = "发送私信",
            onBack = onBack,
            actions = { TextButton(onClick = onOpenWeb) { Text("用网页") } }
        )
        when (val s = state) {
            is LoadState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            is LoadState.Error -> Column(
                Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = s.message,
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { reload() }) { Text("重试") }
                    OutlinedButton(onClick = onOpenWeb) { Text("用应用内网页写私信") }
                }
            }
            is LoadState.Ok -> {
                val form = s.value
                if (!form.hasMessageField) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "这个私信页面结构比较特殊，可以用应用内网页写私信。",
                            fontSize = 14.sp,
                            lineHeight = 21.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(onClick = onOpenWeb) { Text("用应用内网页写私信") }
                    }
                } else {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp)
                    ) {
                        OutlinedTextField(
                            value = recipients,
                            onValueChange = {
                                recipients = it
                                error = null
                            },
                            label = { Text("收件人") },
                            placeholder = { Text("用户名，多个用英文逗号分隔", fontSize = 13.sp) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                        )
                        OutlinedTextField(
                            value = title,
                            onValueChange = {
                                title = it
                                error = null
                            },
                            label = { Text("标题") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            MarkdownToggleChip(checked = markdown, onCheckedChange = { markdown = it })
                            if (form.upload != null) {
                                AttachmentPickButton(onClick = attachActions.pick)
                            }
                            Spacer(Modifier.weight(1f))
                            if (markdown) {
                                Text(
                                    text = "按 [MD] 发送",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        AttachmentList(
                            state = attachments,
                            onRemove = { attachments.remove(it.key) },
                            onRetry = { attachActions.retry(it) }
                        )
                        MarkdownEditorField(
                            value = body,
                            onValueChange = { body = it },
                            markdownEnabled = markdown,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            placeholder = if (markdown) "写下私信内容，支持 Markdown…" else "写下私信内容…"
                        )
                        if (error != null) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp)
                            ) {
                                Text(
                                    text = error.orEmpty(),
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    color = MaterialTheme.colorScheme.error
                                )
                                if (needWeb) {
                                    TextButton(
                                        onClick = onOpenWeb,
                                        contentPadding = PaddingValues(0.dp)
                                    ) { Text("用应用内网页写私信") }
                                }
                            }
                        }
                        Button(
                            onClick = {
                                if (submitting) return@Button
                                if (attachments.uploading) {
                                    error = "还有附件正在上传，请稍候"
                                    return@Button
                                }
                                if (attachments.hasFailed) {
                                    error = "有附件上传失败，请重试或移除后再发送"
                                    return@Button
                                }
                                submitting = true
                                error = null
                                needWeb = false
                                scope.launch {
                                    try {
                                        val r = DataRepo.startConversation(
                                            form = form,
                                            recipients = recipients,
                                            title = title,
                                            text = body.text,
                                            markdown = markdown
                                        )
                                        if (r.ok) {
                                            onDone(r.nextUrl.orEmpty())
                                        } else {
                                            error = r.message ?: "发送失败"
                                            needWeb = r.needWeb
                                        }
                                    } catch (e: ChallengeRequired) {
                                        AuthGate.open(e.url)
                                        error = "需要完成安全验证"
                                        needWeb = true
                                    } catch (e: Exception) {
                                        error = e.message?.takeIf { it.isNotBlank() } ?: "发送失败"
                                        needWeb = true
                                    } finally {
                                        submitting = false
                                    }
                                }
                            },
                            enabled = recipients.isNotBlank() && title.isNotBlank() && body.text.isNotBlank() &&
                                !submitting && !attachments.uploading && !attachments.hasFailed,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp)
                        ) {
                            if (submitting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Text("发送私信", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }
}
