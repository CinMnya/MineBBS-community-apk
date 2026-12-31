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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import net.cinmnya.minebbs.data.AuthGate
import net.cinmnya.minebbs.data.ChallengeRequired
import net.cinmnya.minebbs.data.DataRepo
import net.cinmnya.minebbs.data.HttpError
import net.cinmnya.minebbs.data.MineBbs
import net.cinmnya.minebbs.data.PostThreadForm
import net.cinmnya.minebbs.data.ReplyForm
import net.cinmnya.minebbs.data.SelectOption

/** 原生回帖页：支持 Markdown（MineBBS 的 [MD] 模式）、普通文本和附件；富文本仍可点右上角进入应用内网页。 */
@Composable
fun ReplyScreen(
    threadUrl: String,
    threadId: String,
    onBack: () -> Unit,
    onDone: () -> Unit,
    onOpenWeb: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val pageUrl = if (threadId.isNotBlank()) "${MineBbs.BASE}/threads/$threadId/reply" else threadUrl
    val (state, reload) = rememberLoad(threadId, threadUrl) { DataRepo.replyForm(threadId, threadUrl) }
    val loadedForm = (state as? LoadState.Ok)?.value
    var input by remember { mutableStateOf(TextFieldValue("")) }
    var markdown by remember { mutableStateOf(AppSettings.markdownDefault) }
    val text = input.text
    var submitting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var needWeb by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val attachments = rememberAttachmentState()
    val attachActions = rememberAttachmentPicker(attachments, loadedForm?.upload, pageUrl)

    LaunchedEffect(loadedForm != null) {
        if (loadedForm != null) runCatching { focus.requestFocus() }
    }

    fun send(form: ReplyForm) {
        if (submitting || text.isBlank()) return
        if (attachments.uploading) {
            error = "还有附件正在上传，请稍候"
            return
        }
        if (attachments.hasFailed) {
            error = "有附件上传失败，请重试或移除后再回复"
            return
        }
        submitting = true
        error = null
        needWeb = false
        scope.launch {
            try {
                val r = DataRepo.replyThread(threadId, text, markdown, form)
                if (r.ok) {
                    onDone()
                } else {
                    error = r.message ?: "回复失败"
                    needWeb = r.needWeb
                }
            } catch (e: ChallengeRequired) {
                AuthGate.open(e.url)
                error = "需要完成安全验证"
                needWeb = true
            } catch (e: Exception) {
                error = e.message?.takeIf { it.isNotBlank() } ?: "回复失败"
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
            title = "回复主题",
            onBack = onBack,
            actions = {
                TextButton(onClick = onOpenWeb) { Text("用网页") }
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
                    lineHeight = 21.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = reload) { Text("重试") }
                    OutlinedButton(onClick = onOpenWeb) { Text("用应用内网页回复") }
                }
                if (s.needLogin) {
                    TextButton(onClick = { AuthGate.requestLogin() }) { Text("去登录") }
                }
            }
            is LoadState.Ok -> {
                val form = s.value
                Text(
                    text = "支持 Markdown（MineBBS 的 [MD] 模式）和附件，也可以关闭 Markdown 按普通文本发送。需要表情、表格等富文本时点右上角「用网页」。",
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
                    maxLength = 20000,
                    focusRequester = focus
                )
                if (form.upload != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AttachmentPickButton(onClick = attachActions.pick)
                        if (markdown) {
                            Text(
                                text = "按 [MD] 发送",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                AttachmentList(
                    state = attachments,
                    onRemove = { attachments.remove(it.key) },
                    onRetry = { attachActions.retry(it) }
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
                    enabled = text.isNotBlank() && !submitting && !attachments.uploading && !attachments.hasFailed,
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
                        Text("发表回复")
                    }
                }
            }
        }
    }
}

/** 原生发帖页：标题、正文（支持 Markdown）、前缀、主题类型、投票等；富文本与图片可走应用内网页。 */
@Composable
fun NewThreadScreen(
    forumUrl: String,
    forumTitle: String,
    onBack: () -> Unit,
    onDone: (String) -> Unit,
    onOpenWeb: () -> Unit,
    onOpenUrl: (String) -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val (state, reload) = rememberLoad(forumUrl) { DataRepo.threadForm(forumUrl) }
    val loadedForm = (state as? LoadState.Ok)?.value
    val formPageUrl = forumUrl.trimEnd('/') + "/post-thread"
    val attachments = rememberAttachmentState()
    val attachActions = rememberAttachmentPicker(attachments, loadedForm?.upload, formPageUrl)
    var title by remember { mutableStateOf("") }
    var bodyInput by remember { mutableStateOf(TextFieldValue("")) }
    var markdown by remember { mutableStateOf(AppSettings.markdownDefault) }
    val body = bodyInput.text
    var prefixId by remember { mutableStateOf<String?>(null) }
    var license by remember { mutableStateOf<String?>(null) }
    var sourceUrl by remember { mutableStateOf("") }
    var chosenType by remember { mutableStateOf<String?>(null) }
    var pollQuestion by remember { mutableStateOf("") }
    var pollOptions by remember { mutableStateOf("") }
    var redPacketAmount by remember { mutableStateOf("0") }
    var redPacketCount by remember { mutableStateOf("0") }
    var redPacketMessage by remember { mutableStateOf("") }
    var currencyId by remember { mutableStateOf<String?>(null) }
    var rewardAmount by remember { mutableStateOf("0") }
    var rewardCurrencyId by remember { mutableStateOf<String?>(null) }
    var watchThread by remember { mutableStateOf(true) }
    var submitting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var needWeb by remember { mutableStateOf(false) }

    fun submit(form: PostThreadForm) {
        if (submitting) return
        if (title.isBlank() || body.isBlank()) {
            error = "标题和正文都不能为空"
            needWeb = false
            return
        }
        if (attachments.uploading) {
            error = "还有附件正在上传，请稍候"
            needWeb = false
            return
        }
        if (attachments.hasFailed) {
            error = "有附件上传失败，请重试或移除后再发帖"
            needWeb = false
            return
        }
        val type = chosenType ?: form.defaultType.ifBlank { "discussion" }
        val options = pollOptions.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (type == "poll" && (pollQuestion.isBlank() || options.size < 2)) {
            error = "投票需要填写投票问题，并至少列出两个选项（每行一个）"
            needWeb = false
            return
        }
        val rpAmount = redPacketAmount.trim().toIntOrNull() ?: 0
        val rpCount = redPacketCount.trim().toIntOrNull() ?: 0
        val rwAmount = rewardAmount.trim().toIntOrNull() ?: 0
        if (form.hasRedPacket) {
            if (rpAmount < 0 || rpCount < 0) {
                error = "红包金额和个数不能为负数"
                needWeb = false
                return
            }
            if (rpAmount > 0 && rpCount <= 0) {
                error = "发红包需要填写红包个数"
                needWeb = false
                return
            }
            if (rpCount > 0 && rpAmount <= 0) {
                error = "填写了红包个数，红包金额需要大于 0"
                needWeb = false
                return
            }
        }
        if (form.hasReward && type == "question" && rwAmount < 0) {
            error = "悬赏金额不能为负数"
            needWeb = false
            return
        }
        submitting = true
        error = null
        needWeb = false
        scope.launch {
            try {
                val r = DataRepo.createThread(
                    forumUrl = forumUrl,
                    title = title,
                    text = body,
                    prefixId = prefixId,
                    license = license,
                    sourceUrl = sourceUrl.trim().ifBlank { null },
                    discussionType = type,
                    pollQuestion = if (type == "poll") pollQuestion.trim() else null,
                    pollOptions = if (type == "poll") options else emptyList(),
                    watchThread = watchThread,
                    markdown = markdown,
                    redPacketAmount = rpAmount,
                    redPacketCount = rpCount,
                    redPacketMessage = redPacketMessage.trim(),
                    currencyId = currencyId,
                    rewardAmount = if (type == "question") rwAmount else 0,
                    rewardCurrencyId = rewardCurrencyId,
                    form = form
                )
                if (r.ok && !r.nextUrl.isNullOrBlank()) {
                    onDone(r.nextUrl)
                } else {
                    error = r.message ?: "发帖失败"
                    needWeb = r.needWeb
                }
            } catch (e: ChallengeRequired) {
                AuthGate.open(e.url)
                error = "需要完成安全验证"
                needWeb = true
            } catch (e: Exception) {
                error = e.message?.takeIf { it.isNotBlank() } ?: "发帖失败"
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
            title = if (forumTitle.isBlank()) "发帖" else "发帖 · $forumTitle",
            onBack = onBack,
            actions = {
                TextButton(onClick = onOpenWeb) { Text("用网页") }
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
                    Button(onClick = reload) { Text("重试") }
                    OutlinedButton(onClick = onOpenWeb) { Text("用网页发帖") }
                }
            }
            is LoadState.Ok -> {
                val form = s.value
                val prefixLabel = form.prefixes.firstOrNull { it.value == prefixId }?.label ?: "选择前缀（可选）"
                val licenseLabel = form.licenses.firstOrNull { it.value == license }?.label ?: "内容版权许可（可选）"
                val currentType = chosenType ?: form.defaultType.ifBlank { "discussion" }
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp)
                ) {
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = title,
                        onValueChange = { if (it.length <= 150) title = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("标题", fontSize = 14.sp) },
                        singleLine = true,
                        textStyle = TextStyle(fontSize = 15.5.sp),
                        shape = RoundedCornerShape(10.dp)
                    )
                    if (form.types.size > 1) {
                        val selectedType = chosenType ?: form.defaultType
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            form.types.forEach { t ->
                                val active = t.value == selectedType
                                if (active) {
                                    Button(onClick = { chosenType = t.value }) { Text(t.label) }
                                } else {
                                    OutlinedButton(onClick = { chosenType = t.value }) { Text(t.label) }
                                }
                            }
                        }
                        if (selectedType == "question") {
                            Text(
                                text = "悬赏提问需要在网页中设置悬赏金额，建议点右上角「用网页」发布。",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        if (selectedType == "poll") {
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = pollQuestion,
                                onValueChange = { if (it.length <= 100) pollQuestion = it },
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text("投票问题", fontSize = 14.sp) },
                                singleLine = true,
                                textStyle = TextStyle(fontSize = 14.5.sp),
                                shape = RoundedCornerShape(10.dp)
                            )
                            Spacer(Modifier.height(6.dp))
                            OutlinedTextField(
                                value = pollOptions,
                                onValueChange = { if (it.length <= 1000) pollOptions = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(110.dp),
                                placeholder = { Text("投票选项，每行一个（至少两个）", fontSize = 13.5.sp) },
                                textStyle = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
                                shape = RoundedCornerShape(10.dp)
                            )
                        }
                    }
                    if (form.prefixes.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        SelectField(
                            current = prefixLabel,
                            options = form.prefixes,
                            noneLabel = "不设置前缀",
                            onSelect = { prefixId = it }
                        )
                    }
                    if (form.licenses.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        SelectField(
                            current = licenseLabel,
                            options = form.licenses,
                            noneLabel = "暂不指定（以站内内容规范为准）",
                            onSelect = { license = it }
                        )
                    }
                    if (form.hasSourceUrl) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = sourceUrl,
                            onValueChange = { sourceUrl = it },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("原帖地址（可选，http 开头）", fontSize = 14.sp) },
                            singleLine = true,
                            textStyle = TextStyle(fontSize = 14.sp),
                            shape = RoundedCornerShape(10.dp)
                        )
                    }
                    if (form.hasRedPacket) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "红包",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(6.dp))
                        if (form.currencies.size > 1) {
                            val curValue = currencyId ?: form.currencies.first().value
                            val curLabel = form.currencies.firstOrNull { it.value == curValue }?.label ?: "选择货币"
                            SelectField(
                                current = curLabel,
                                options = form.currencies,
                                noneLabel = curLabel,
                                onSelect = { currencyId = it }
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = redPacketAmount,
                                onValueChange = { v -> redPacketAmount = v.filter { it.isDigit() }.take(7) },
                                modifier = Modifier.weight(1f),
                                label = { Text("红包金额", fontSize = 12.5.sp) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                textStyle = TextStyle(fontSize = 14.5.sp),
                                shape = RoundedCornerShape(10.dp)
                            )
                            OutlinedTextField(
                                value = redPacketCount,
                                onValueChange = { v -> redPacketCount = v.filter { it.isDigit() }.take(5) },
                                modifier = Modifier.weight(1f),
                                label = { Text("红包个数", fontSize = 12.5.sp) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                textStyle = TextStyle(fontSize = 14.5.sp),
                                shape = RoundedCornerShape(10.dp)
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = redPacketMessage,
                            onValueChange = { if (it.length <= 10) redPacketMessage = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("红包留言", fontSize = 12.5.sp) },
                            supportingText = {
                                Text("还可以输入 ${10 - redPacketMessage.length} 字", fontSize = 11.5.sp)
                            },
                            singleLine = true,
                            textStyle = TextStyle(fontSize = 14.5.sp),
                            shape = RoundedCornerShape(10.dp)
                        )
                        if (!form.paymentPasswordSet) {
                            Text(
                                text = "尚未设置支付密码，进行转账、打赏或发红包前需要先设置。",
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                            TextButton(
                                onClick = {
                                    onOpenUrl(form.paymentPasswordUrl ?: "${MineBbs.BASE}/credits/payment-password")
                                },
                                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp)
                            ) { Text("立即设置支付密码", fontSize = 13.sp) }
                        }
                    }
                    if (form.hasReward && currentType == "question") {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "悬赏",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(6.dp))
                        if (form.rewardCurrencies.size > 1) {
                            val rv = rewardCurrencyId ?: form.rewardCurrencies.first().value
                            val rl = form.rewardCurrencies.firstOrNull { it.value == rv }?.label ?: "选择货币"
                            SelectField(
                                current = rl,
                                options = form.rewardCurrencies,
                                noneLabel = rl,
                                onSelect = { rewardCurrencyId = it }
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                        OutlinedTextField(
                            value = rewardAmount,
                            onValueChange = { v -> rewardAmount = v.filter { it.isDigit() }.take(6) },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("悬赏金额", fontSize = 12.5.sp) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            textStyle = TextStyle(fontSize = 14.5.sp),
                            shape = RoundedCornerShape(10.dp)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    MarkdownSwitch(checked = markdown, onCheckedChange = { markdown = it })
                    MarkdownEditorField(
                        value = bodyInput,
                        onValueChange = { bodyInput = it },
                        markdownEnabled = markdown,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(300.dp),
                        placeholder = if (markdown) {
                            "正文，支持 Markdown：\n# 标题  **粗体**  - 列表  `代码`  ```代码块```  > 引用"
                        } else {
                            "正文…"
                        },
                        maxLength = 40000
                    )
                    if (form.upload != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AttachmentPickButton(onClick = attachActions.pick)
                            if (markdown) {
                                Text(
                                    text = "按 [MD] 发送",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    AttachmentList(
                        state = attachments,
                        onRemove = { attachments.remove(it.key) },
                        onRetry = { attachActions.retry(it) },
                        modifier = Modifier.padding(top = 2.dp)
                    )
                    if (error != null) {
                        Text(
                            text = error.orEmpty(),
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                        if (needWeb) {
                            TextButton(
                                onClick = onOpenWeb,
                                contentPadding = PaddingValues(0.dp)
                            ) { Text("用网页发帖") }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { watchThread = !watchThread },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = watchThread, onCheckedChange = { watchThread = it })
                        Text(
                            text = "关注此主题，接收回复提醒",
                            fontSize = 13.5.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Button(
                        onClick = { submit(form) },
                        enabled = !submitting && title.isNotBlank() && body.isNotBlank() &&
                            !attachments.uploading && !attachments.hasFailed,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (submitting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Text("发布主题")
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                }
            }
        }
    }
}

@Composable
private fun SelectField(
    current: String,
    options: List<SelectOption>,
    noneLabel: String,
    onSelect: (String?) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp)
        ) {
            Text(
                text = current,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Start,
                modifier = Modifier.weight(1f)
            )
            Text("▾", fontSize = 14.sp)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(noneLabel) },
                onClick = {
                    onSelect(null)
                    expanded = false
                }
            )
            options.forEach { opt ->
                DropdownMenuItem(
                    text = { Text(opt.label) },
                    onClick = {
                        onSelect(opt.value)
                        expanded = false
                    }
                )
            }
        }
    }
}
