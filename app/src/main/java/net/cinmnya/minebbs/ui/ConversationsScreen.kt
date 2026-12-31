package net.cinmnya.minebbs.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import net.cinmnya.minebbs.data.AuthGate
import net.cinmnya.minebbs.data.ChallengeRequired
import net.cinmnya.minebbs.data.ConversationData
import net.cinmnya.minebbs.data.ConversationMessage
import net.cinmnya.minebbs.data.DataRepo
import net.cinmnya.minebbs.data.LoginRequired
import net.cinmnya.minebbs.data.SessionExpired
import org.jsoup.Jsoup

/**
 * 原生私信会话：像聊天软件一样左右气泡显示消息，底部直接输入发送。
 * 默认按普通文本发送，Markdown 和附件都收在输入框上面的工具条里，需要时再打开。
 */
@Composable
fun ConversationScreen(
    url: String,
    onBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenWeb: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val gate = AuthGate.finished.value
    var data by remember(url) { mutableStateOf<ConversationData?>(null) }
    var loadError by remember(url) { mutableStateOf<String?>(null) }
    var needLogin by remember(url) { mutableStateOf(false) }
    var loading by remember(url) { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }
    var reloadTick by remember(url) { mutableIntStateOf(0) }

    var input by remember(url) { mutableStateOf(TextFieldValue("")) }
    var markdown by remember(url) { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var sendError by remember { mutableStateOf<String?>(null) }
    var sendNeedWeb by remember { mutableStateOf(false) }

    val attachments = rememberAttachmentState()
    val slot = data?.replyForm?.upload
    val attachActions = rememberAttachmentPicker(attachments, slot, url)

    LaunchedEffect(url, reloadTick, gate) {
        if (data == null) loading = true
        refreshing = true
        try {
            val fresh = DataRepo.conversation(url)
            val oldForm = data?.replyForm
            // 已经选好附件但还没发送时，保留原来的回复表单，保证附件 hash 对得上
            data = if (!attachments.isEmpty && oldForm != null && fresh.replyForm != null) {
                fresh.copy(replyForm = oldForm)
            } else {
                fresh
            }
            loadError = null
            needLogin = false
        } catch (e: ChallengeRequired) {
            AuthGate.open(e.url)
            if (data == null) loadError = "需要完成安全验证"
        } catch (e: SessionExpired) {
            AuthGate.sessionExpired()
            if (data == null) {
                loadError = e.message ?: "登录已过期，请重新登录"
                needLogin = true
            }
        } catch (e: LoginRequired) {
            if (data == null) {
                loadError = "登录后才能查看这个页面"
                needLogin = true
            }
        } catch (e: Exception) {
            if (data == null) loadError = friendlyError(e)
        } finally {
            loading = false
            refreshing = false
        }
    }

    fun send() {
        val d = data ?: return
        val form = d.replyForm ?: return
        val text = input.text
        if (sending || text.isBlank()) return
        if (attachments.uploading) {
            sendError = "还有附件正在上传，请稍候"
            return
        }
        if (attachments.hasFailed) {
            sendError = "有附件上传失败，请重试或移除后再发送"
            return
        }
        sending = true
        sendError = null
        sendNeedWeb = false
        scope.launch {
            try {
                val r = DataRepo.replyConversation(url, form, text, markdown)
                if (r.ok) {
                    input = TextFieldValue("")
                    attachments.clear()
                    reloadTick++
                } else {
                    sendError = r.message ?: "发送失败"
                    sendNeedWeb = r.needWeb
                }
            } catch (e: ChallengeRequired) {
                AuthGate.open(e.url)
                sendError = "需要完成安全验证，完成后重试"
                sendNeedWeb = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                sendError = friendlyError(e)
                sendNeedWeb = true
            } finally {
                sending = false
            }
        }
    }

    val listState = rememberLazyListState()
    val messageCount = data?.messages?.size ?: 0
    var lastCount by remember(url) { mutableIntStateOf(-1) }
    LaunchedEffect(messageCount, url) {
        if (messageCount > 0 && messageCount != lastCount) {
            listState.scrollToItem(0)
            lastCount = messageCount
        }
    }

    val d = data
    val canSend = d?.replyForm != null && input.text.isNotBlank() && !sending &&
        !attachments.uploading && !attachments.hasFailed

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
            .imePadding()
    ) {
        TopBar(
            title = d?.title?.takeIf { it.isNotBlank() } ?: "私信",
            onBack = onBack,
            actions = {
                TextButton(onClick = onOpenWeb) { Text("用网页") }
                RefreshAction { reloadTick++ }
            }
        )
        when {
            loading && d == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            d == null -> ConversationError(
                message = loadError ?: "私信加载失败",
                needLogin = needLogin,
                onRetry = { reloadTick++ },
                onOpenWeb = onOpenWeb
            )
            else -> {
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    if (d.messages.isEmpty()) {
                        Text(
                            text = "还没有消息",
                            fontSize = 13.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    } else {
                        LazyColumn(
                            state = listState,
                            reverseLayout = true,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(vertical = 8.dp)
                        ) {
                            itemsIndexed(
                                items = d.messages.asReversed(),
                                key = { index, m -> (m.id.ifBlank { "m" }) + "#" + index }
                            ) { _, message ->
                                ChatMessageRow(message = message, onOpenUrl = onOpenUrl)
                            }
                        }
                    }
                    if (refreshing) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopCenter)
                        )
                    }
                }
                val form = d.replyForm
                if (form == null) {
                    ConversationNotice(
                        text = if (d.closed) "此私信已对新回复关闭，只能查看历史消息" else "当前账号无法直接回复这条私信",
                        actionLabel = if (d.closed) null else "用网页",
                        onAction = onOpenWeb
                    )
                } else {
                    ChatComposer(
                        input = input,
                        onInputChange = { input = it },
                        markdown = markdown,
                        onToggleMarkdown = { markdown = !markdown },
                        attachments = attachments,
                        attachActions = attachActions,
                        canAttach = form.upload != null,
                        sending = sending,
                        canSend = canSend,
                        error = sendError,
                        needWeb = sendNeedWeb,
                        onSend = { send() },
                        onOpenWeb = onOpenWeb
                    )
                }
            }
        }
    }
}

@Composable
private fun ConversationError(
    message: String,
    needLogin: Boolean,
    onRetry: () -> Unit,
    onOpenWeb: () -> Unit
) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = message,
            fontSize = 14.sp,
            lineHeight = 21.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = onRetry) { Text("重试") }
            OutlinedButton(onClick = onOpenWeb) { Text("用应用内网页打开") }
        }
        if (needLogin) {
            TextButton(onClick = { AuthGate.requestLogin() }) { Text("去登录") }
        }
    }
}

@Composable
private fun ConversationNotice(
    text: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
        Column(Modifier.fillMaxWidth()) {
            RowDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = text,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                if (actionLabel != null && onAction != null) {
                    TextButton(onClick = onAction) { Text(actionLabel, fontSize = 13.sp) }
                }
            }
        }
    }
}

@Composable
private fun ChatMessageRow(message: ConversationMessage, onOpenUrl: (String) -> Unit) {
    val mine = message.isMine
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 5.dp),
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top
    ) {
        if (!mine) {
            ChatAvatar(message, 36.dp)
            Spacer(Modifier.width(7.dp))
        }
        Column(
            modifier = Modifier.widthIn(max = 268.dp),
            horizontalAlignment = if (mine) Alignment.End else Alignment.Start
        ) {
            if (!mine) {
                val name = listOfNotNull(
                    message.author.takeIf { it.isNotBlank() },
                    message.userTitle?.takeIf { it.isNotBlank() }
                ).joinToString(" · ")
                if (name.isNotEmpty()) {
                    Text(
                        text = name,
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 4.dp, bottom = 3.dp)
                    )
                }
            }
            Surface(
                color = if (mine) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(
                    topStart = if (mine) 14.dp else 4.dp,
                    topEnd = if (mine) 4.dp else 14.dp,
                    bottomStart = 14.dp,
                    bottomEnd = 14.dp
                )
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    RichMessageBody(html = message.bodyHtml, mine = mine, onOpenUrl = onOpenUrl)
                }
            }
            if (!message.date.isNullOrBlank()) {
                Text(
                    text = message.date,
                    fontSize = 10.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, top = 3.dp)
                )
            }
        }
        if (mine) {
            Spacer(Modifier.width(7.dp))
            ChatAvatar(message, 36.dp)
        }
    }
}

@Composable
private fun ChatAvatar(message: ConversationMessage, size: Dp) {
    val avatar = message.avatar
    if (!avatar.isNullOrBlank()) {
        AsyncImage(
            model = avatar,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = message.author.trim().take(1).ifBlank { "?" },
                fontSize = (size.value * 0.42f).sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

private data class MessageHtml(val html: String, val images: List<String>)

/** 把消息 HTML 里的图片单独抽出来用图片组件显示，其余文字和链接交给 AnnotatedString.fromHtml。 */
private fun parseMessageHtml(html: String): MessageHtml {
    val raw = html.trim()
    if (raw.isEmpty()) return MessageHtml("", emptyList())
    val images = mutableListOf<String>()
    val cleaned = runCatching {
        val doc = Jsoup.parseBodyFragment(raw)
        doc.select("script, style").remove()
        doc.select("img").forEach { img ->
            val src = img.attr("src").trim()
            if (src.isNotBlank() && !src.startsWith("data:")) images += src
            val parent = img.parent()
            val onlyChild = parent != null && parent.tagName() == "a" &&
                parent.children().size == 1 && parent.ownText().isBlank()
            if (onlyChild) parent.remove() else img.remove()
        }
        doc.body().html()
    }.getOrElse { escapeHtml(raw) }
    val hasText = runCatching { Jsoup.parseBodyFragment(cleaned).body().text().isNotBlank() }
        .getOrDefault(cleaned.isNotBlank())
    return MessageHtml(if (hasText) cleaned else "", images)
}

@Composable
private fun RichMessageBody(html: String, mine: Boolean, onOpenUrl: (String) -> Unit) {
    val parsed = remember(html) { parseMessageHtml(html) }
    val linkColor = if (mine) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary
    val textColor = if (mine) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    val currentOnOpenUrl by rememberUpdatedState(onOpenUrl)
    val annotated = remember(parsed.html, linkColor) {
        if (parsed.html.isBlank()) {
            null
        } else {
            runCatching {
                AnnotatedString.fromHtml(
                    htmlString = parsed.html,
                    linkStyles = TextLinkStyles(style = SpanStyle(color = linkColor)),
                    linkInteractionListener = LinkInteractionListener { link ->
                        (link as? LinkAnnotation.Url)?.url?.let { currentOnOpenUrl(it) }
                    }
                )
            }.getOrNull() ?: AnnotatedString(Jsoup.parseBodyFragment(parsed.html).body().text())
        }
    }
    if (annotated != null && annotated.isNotBlank()) {
        Text(
            text = annotated,
            fontSize = 14.5.sp,
            lineHeight = 21.sp,
            color = textColor
        )
    }
    parsed.images.forEach { src ->
        AsyncImage(
            model = src,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .widthIn(max = 220.dp)
                .clip(RoundedCornerShape(6.dp))
                .clickable { onOpenUrl(src) }
        )
    }
}

@Composable
private fun ChatComposer(
    input: TextFieldValue,
    onInputChange: (TextFieldValue) -> Unit,
    markdown: Boolean,
    onToggleMarkdown: () -> Unit,
    attachments: AttachmentState,
    attachActions: AttachmentActions,
    canAttach: Boolean,
    sending: Boolean,
    canSend: Boolean,
    error: String?,
    needWeb: Boolean,
    onSend: () -> Unit,
    onOpenWeb: () -> Unit
) {
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
        Column(Modifier.fillMaxWidth()) {
            RowDivider()
            if (error != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 6.dp, top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = error,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f)
                    )
                    if (needWeb) {
                        TextButton(
                            onClick = onOpenWeb,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                        ) { Text("用网页回复", fontSize = 12.5.sp) }
                    }
                }
            }
            AttachmentList(
                state = attachments,
                onRemove = { attachments.remove(it.key) },
                onRetry = { attachActions.retry(it) }
            )
            if (markdown) {
                MarkdownToolbar(
                    value = input,
                    onValueChange = onInputChange,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MarkdownToggleChip(checked = markdown, onCheckedChange = { onToggleMarkdown() })
                if (canAttach) {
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 10.dp, bottom = 8.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = onInputChange,
                    modifier = Modifier.weight(1f),
                    placeholder = {
                        Text(
                            text = if (markdown) "输入消息，支持 Markdown…" else "输入消息…",
                            fontSize = 13.5.sp
                        )
                    },
                    textStyle = TextStyle(fontSize = 15.sp, lineHeight = 21.sp),
                    maxLines = 4,
                    shape = RoundedCornerShape(20.dp)
                )
                Button(
                    onClick = onSend,
                    enabled = canSend,
                    shape = RoundedCornerShape(20.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                    modifier = Modifier.height(48.dp)
                ) {
                    if (sending) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Text("发送", fontSize = 14.sp)
                    }
                }
            }
        }
    }
}
