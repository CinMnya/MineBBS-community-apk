package net.cinmnya.minebbs.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import net.cinmnya.minebbs.data.AuthGate
import net.cinmnya.minebbs.data.ChallengeRequired
import net.cinmnya.minebbs.data.DataRepo
import net.cinmnya.minebbs.data.ReplyForm

/** 原生私信会话：整页显示历史消息；有回复表单时可直接写回复，已关闭的会话给出提示。 */
@Composable
fun ConversationScreen(
    url: String,
    onBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onReply: () -> Unit,
    onOpenWeb: () -> Unit
) {
    var refreshToken by remember { mutableIntStateOf(0) }
    val (state, _) = rememberLoad(url, refreshToken) { DataRepo.conversation(url) }
    val dark = isSystemInDarkTheme()

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
    ) {
        TopBar(
            title = "私信",
            onBack = onBack,
            actions = {
                TextButton(onClick = onOpenWeb) { Text("用网页") }
                RefreshAction { refreshToken++ }
            }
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
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { refreshToken++ }) { Text("重试") }
                    OutlinedButton(onClick = onOpenWeb) { Text("在应用内网页打开") }
                }
            }
            is LoadState.Ok -> {
                val data = s.value
                Column(Modifier.fillMaxSize()) {
                    HtmlPage(
                        html = buildConversationPage(data, dark),
                        dark = dark,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        onLink = onOpenUrl
                    )
                    RowDivider()
                    val form = data.replyForm
                    when {
                        form != null -> Button(
                            onClick = onReply,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) { Text("回复私信") }
                        data.closed -> Text(
                            text = "此私信已对新回复关闭，只能查看历史消息",
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        )
                        else -> OutlinedButton(
                            onClick = onOpenWeb,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) { Text("用应用内网页回复") }
                    }
                }
            }
        }
    }
}

/** 私信回复页：加载会话并拿到回复表单后直接发送，支持 Markdown。 */
@Composable
fun ConversationReplyScreen(
    url: String,
    onBack: () -> Unit,
    onDone: () -> Unit,
    onOpenWeb: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val (state, _) = rememberLoad(url) { DataRepo.conversation(url) }
    var input by remember { mutableStateOf(TextFieldValue("")) }
    var markdown by remember { mutableStateOf(AppSettings.markdownDefault) }
    val text = input.text
    var submitting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var needWeb by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { focus.requestFocus() }
    }

    fun send(form: ReplyForm) {
        if (submitting || text.isBlank()) return
        submitting = true
        error = null
        needWeb = false
        scope.launch {
            try {
                val r = DataRepo.replyConversation(url, form, text, markdown)
                if (r.ok) {
                    onDone()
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
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
            .imePadding()
    ) {
        TopBar(
            title = "回复私信",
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
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onOpenWeb) { Text("用应用内网页回复") }
                }
            }
            is LoadState.Ok -> {
                val form = s.value.replyForm
                if (form == null) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = if (s.value.closed) "此私信已对新回复关闭，无法继续回复。" else "当前账号无法直接回复这条私信，可以用应用内网页回复。",
                            fontSize = 14.sp,
                            lineHeight = 21.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(onClick = onOpenWeb) { Text("用应用内网页打开") }
                    }
                } else {
                    Text(
                        text = "支持 Markdown（MineBBS 的 [MD] 模式），也可关闭开关按普通文本发送；需要图片或表情时点右上角「用网页」。",
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                    )
                    MarkdownSwitch(checked = markdown, onCheckedChange = { markdown = it })
                    MarkdownEditorField(
                        value = input,
                        onValueChange = { input = it },
                        markdownEnabled = markdown,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        placeholder = if (markdown) "写下你的回复，支持 Markdown…" else "写下你的回复…",
                        maxLength = 10000,
                        focusRequester = focus
                    )
                    if (error != null) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 4.dp)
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
                                ) { Text("用网页回复") }
                            }
                        }
                    }
                    Button(
                        onClick = { send(form) },
                        enabled = text.isNotBlank() && !submitting,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        if (submitting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Text("发送")
                        }
                    }
                }
            }
        }
    }
}
