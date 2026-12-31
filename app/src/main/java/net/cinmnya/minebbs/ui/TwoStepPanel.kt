package net.cinmnya.minebbs.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import net.cinmnya.minebbs.data.AuthGate
import net.cinmnya.minebbs.data.ChallengeRequired
import net.cinmnya.minebbs.data.DataRepo
import net.cinmnya.minebbs.data.LoginOutcome
import net.cinmnya.minebbs.data.MineBbs
import net.cinmnya.minebbs.data.TwoStepChallenge
import net.cinmnya.minebbs.data.TwoStepField
import net.cinmnya.minebbs.data.TwoStepProvider

private fun twoStepHint(c: TwoStepChallenge): String = when (c.providerId.lowercase()) {
    "totp" -> "打开手机上的验证器应用（Google Authenticator、Microsoft Authenticator 等），输入当前显示的 6 位验证码。"
    "email" -> "验证码已发送到${c.email?.let { " $it " } ?: "你的邮箱"}，15 分钟内有效。请查收邮件并输入邮件里的数字验证码。"
    "backup" -> "输入一个还没有用过的备份代码。每个备份代码只能使用一次。"
    "authy" -> "打开 Authy 应用，输入当前显示的一次性验证码。"
    else -> c.instruction?.takeIf { it.isNotBlank() } ?: "请输入验证码完成验证。"
}

private fun twoStepFieldLabel(c: TwoStepChallenge, f: TwoStepField): String = when (c.providerId.lowercase()) {
    "totp" -> "6 位验证码"
    "email" -> "邮件验证码"
    "backup" -> "备份代码"
    "authy" -> "验证码"
    else -> f.label?.takeIf { it.isNotBlank() } ?: "验证码"
}

/**
 * 原生两步验证面板：支持 XenForo 的验证器（totp）、邮箱验证码、备份代码和第三方验证器，
 * 可以切换验证方式、勾选信任设备、重发邮件验证码。通行密钥这类必须网页完成的会给出网页入口。
 */
@Composable
fun TwoStepPanel(
    initial: TwoStepChallenge,
    onDone: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
    onUsePassword: () -> Unit
) {
    var challenge by remember(initial) { mutableStateOf(initial) }
    val inputs = remember { mutableStateMapOf<String, String>() }
    var trust by remember { mutableStateOf(initial.trustChecked) }
    var submitting by remember { mutableStateOf(false) }
    var switching by remember { mutableStateOf(false) }
    var resending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(initial.error) }
    var notice by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    val fieldKey = challenge.providerId + "|" + challenge.fields.joinToString(",") { it.name }
    LaunchedEffect(fieldKey) {
        inputs.clear()
        challenge.fields.forEach { inputs[it.name] = "" }
        trust = challenge.trustChecked
    }

    val current = challenge.providers.firstOrNull { it.id == challenge.providerId }
    val webOnlyCurrent = challenge.requiresWeb || current?.webOnly == true

    fun applyChallenge(next: TwoStepChallenge) {
        challenge = next
        error = next.error
        notice = null
    }

    fun submit() {
        if (submitting || switching || resending) return
        if (webOnlyCurrent || challenge.fields.isEmpty()) return
        val missing = challenge.fields.firstOrNull { inputs[it.name].orEmpty().isBlank() }
        if (missing != null) {
            error = "请输入" + twoStepFieldLabel(challenge, missing)
            return
        }
        val values = challenge.fields.associate { it.name to inputs[it.name].orEmpty().trim() }
        submitting = true
        error = null
        notice = null
        scope.launch {
            try {
                when (val r = DataRepo.twoStepVerify(challenge, values, trust)) {
                    is LoginOutcome.Ok -> onDone()
                    is LoginOutcome.Failed -> error = r.message
                    is LoginOutcome.NeedWeb -> error = r.message
                    is LoginOutcome.TwoStep -> {
                        applyChallenge(r.challenge)
                        if (r.challenge.error == null) {
                            challenge.fields.forEach { inputs[it.name] = "" }
                        }
                    }
                }
            } catch (e: ChallengeRequired) {
                error = "需要先完成安全验证，完成后回来再点一次验证"
                AuthGate.open(e.url)
            } catch (e: Exception) {
                error = friendlyError(e)
            } finally {
                submitting = false
            }
        }
    }

    fun selectProvider(p: TwoStepProvider) {
        if (submitting || switching || resending) return
        if (p.id == challenge.providerId) return
        if (p.webOnly) {
            onOpenWeb(MineBbs.LOGIN, "登录")
            return
        }
        switching = true
        error = null
        notice = null
        scope.launch {
            try {
                when (val r = DataRepo.twoStepOpen(challenge, p.id)) {
                    is LoginOutcome.Ok -> onDone()
                    is LoginOutcome.Failed -> error = r.message
                    is LoginOutcome.NeedWeb -> error = r.message
                    is LoginOutcome.TwoStep -> applyChallenge(r.challenge)
                }
            } catch (e: ChallengeRequired) {
                error = "需要先完成安全验证，完成后回来再试"
                AuthGate.open(e.url)
            } catch (e: Exception) {
                error = friendlyError(e)
            } finally {
                switching = false
            }
        }
    }

    fun resend() {
        if (submitting || switching || resending) return
        resending = true
        error = null
        notice = null
        scope.launch {
            try {
                when (val r = DataRepo.twoStepOpen(challenge, challenge.providerId)) {
                    is LoginOutcome.Ok -> onDone()
                    is LoginOutcome.Failed -> error = r.message
                    is LoginOutcome.NeedWeb -> error = r.message
                    is LoginOutcome.TwoStep -> {
                        applyChallenge(r.challenge)
                        challenge.fields.forEach { inputs[it.name] = "" }
                        notice = "验证码已重新发送，请查收邮件"
                    }
                }
            } catch (e: ChallengeRequired) {
                error = "需要先完成安全验证，完成后回来再试"
                AuthGate.open(e.url)
            } catch (e: Exception) {
                error = friendlyError(e)
            } finally {
                resending = false
            }
        }
    }

    fun pasteInto(field: TwoStepField) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val raw = runCatching {
            cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
        }.getOrNull().orEmpty().trim()
        if (raw.isEmpty()) {
            error = "剪贴板里没有内容"
            return
        }
        val cleaned = if (field.numeric) raw.filter { it.isDigit() } else raw.replace(Regex("\\s+"), "")
        if (cleaned.isEmpty()) {
            error = "剪贴板里没有可用的验证码"
            return
        }
        inputs[field.name] = cleaned
        error = null
        notice = null
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        Text(
            text = "两步验证",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "账号已开启两步验证，完成下面的验证即可登录。",
            fontSize = 13.sp,
            lineHeight = 19.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(14.dp))

        if (challenge.providers.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                challenge.providers.forEach { p ->
                    FilterChip(
                        selected = p.id == challenge.providerId,
                        onClick = { selectProvider(p) },
                        enabled = !submitting && !switching && !resending,
                        label = {
                            Text(
                                text = if (p.webOnly) "${p.label}（网页）" else p.label,
                                fontSize = 13.sp
                            )
                        }
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        } else if (current != null) {
            Text(
                text = "验证方式：${current.label}",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
        }

        if (switching) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )
            Spacer(Modifier.height(10.dp))
        }

        if (webOnlyCurrent) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        RoundedCornerShape(10.dp)
                    )
                    .padding(12.dp)
            ) {
                Text(
                    text = challenge.webReason ?: "当前验证方式需要在应用内网页中完成。",
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = { onOpenWeb(MineBbs.LOGIN, "登录") },
                enabled = !submitting && !switching,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) { Text("去应用内网页完成验证") }
        } else {
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        RoundedCornerShape(10.dp)
                    )
                    .padding(12.dp)
            ) {
                Text(
                    text = twoStepHint(challenge),
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(Modifier.height(14.dp))

            challenge.fields.forEachIndexed { index, field ->
                OutlinedTextField(
                    value = inputs[field.name].orEmpty(),
                    onValueChange = { raw ->
                        inputs[field.name] = if (field.numeric) raw.filter { it.isDigit() } else raw
                        error = null
                    },
                    label = { Text(twoStepFieldLabel(challenge, field)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (field.numeric) KeyboardType.Number else KeyboardType.Ascii,
                        imeAction = if (index == challenge.fields.lastIndex) ImeAction.Done else ImeAction.Next
                    ),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    trailingIcon = {
                        TextButton(onClick = { pasteInto(field) }) {
                            Text("粘贴", fontSize = 12.5.sp)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
            }

            if (challenge.trustSupported) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = trust,
                        onCheckedChange = { trust = it },
                        enabled = !submitting
                    )
                    Column {
                        Text(
                            text = "信任这台设备 30 天",
                            fontSize = 13.5.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "30 天内在这台设备上登录不用再次验证",
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
        }

        notice?.let {
            Spacer(Modifier.height(6.dp))
            Text(
                text = it,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = MaterialTheme.colorScheme.primary
            )
        }
        error?.let {
            Spacer(Modifier.height(6.dp))
            Text(
                text = it,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = MaterialTheme.colorScheme.error
            )
        }

        if (!webOnlyCurrent) {
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { submit() },
                enabled = !submitting && !switching && !resending && challenge.fields.isNotEmpty(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                if (submitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Text("验证并登录")
                }
            }
        }

        if (!webOnlyCurrent && challenge.providerId.equals("email", ignoreCase = true)) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                TextButton(
                    onClick = { resend() },
                    enabled = !submitting && !resending && !switching
                ) {
                    Text(
                        text = if (resending) "正在重新发送…" else "重新发送验证码",
                        fontSize = 13.sp
                    )
                }
            }
        }

        challenge.lostUrl?.let { lost ->
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                TextButton(
                    onClick = { onOpenWeb(lost, "找回验证方式") },
                    enabled = !submitting && !switching
                ) {
                    Text("无法使用验证方式？", fontSize = 13.sp)
                }
            }
        }

        Spacer(Modifier.height(2.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = onUsePassword,
                enabled = !submitting && !switching && !resending
            ) {
                Text("返回输入账号密码", fontSize = 12.5.sp)
            }
            Text(
                text = "·",
                fontSize = 12.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(
                onClick = { onOpenWeb(MineBbs.LOGIN, "登录") },
                enabled = !submitting && !switching && !resending
            ) {
                Text("用应用内网页验证", fontSize = 12.5.sp)
            }
        }
        Text(
            text = "验证码同样只提交给 minebbs.com。",
            fontSize = 11.5.sp,
            lineHeight = 17.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
        )
    }
}
