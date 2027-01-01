package net.cinmnya.minebbs.ui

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import net.cinmnya.minebbs.data.AuthGate
import net.cinmnya.minebbs.data.ChallengeRequired
import net.cinmnya.minebbs.data.DataRepo
import net.cinmnya.minebbs.data.LoginLink
import net.cinmnya.minebbs.data.LoginOutcome
import net.cinmnya.minebbs.data.MineBbs

private val DEFAULT_PROVIDERS = listOf(
    "通行密钥", "GitHub", "Microsoft", "Gitee", "微博", "BiliBili", "Modrinth"
)

/**
 * 原生登录页：账号密码只提交给 minebbs.com。
 * 若站点登录页启用了人机验证或两步验证，会引导到应用内网页完成，成功后自动返回。
 */
@Composable
fun LoginScreen(
    onBack: () -> Unit,
    onDone: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
    onOpenForm: (String, String) -> Unit = { url, title -> onOpenWeb(url, title) }
) {
    var refreshToken by remember { mutableIntStateOf(0) }
    val (state, _) = rememberLoad("login", refreshToken) { DataRepo.loginForm() }
    val scope = rememberCoroutineScope()

    var account by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var keepLogin by remember { mutableStateOf(true) }
    var submitting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var needWebReason by remember { mutableStateOf<String?>(null) }
    var twoStep by remember { mutableStateOf<net.cinmnya.minebbs.data.TwoStepChallenge?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
    ) {
        TopBar(title = "登录 MineBBS", onBack = onBack)
        StateHost(
            state = state,
            onRetry = { refreshToken++ },
            loadingContent = { FormSkeleton() }
        ) { form ->
            val pendingTwoStep = twoStep
            if (pendingTwoStep != null) {
                TwoStepPanel(
                    initial = pendingTwoStep,
                    onDone = {
                        password = ""
                        onDone()
                    },
                    onOpenWeb = onOpenWeb,
                    onUsePassword = {
                        twoStep = null
                        error = null
                        needWebReason = null
                    }
                )
            } else if (form.hasCaptcha) {
                LoginNotice(
                    title = "站点登录需要人机验证",
                    message = "MineBBS 的登录页带有人机验证，需要在应用内网页里完成。登录成功后会自动关闭网页并返回原生界面。",
                    primary = "去应用内登录",
                    onPrimary = { onOpenWeb(MineBbs.LOGIN, "登录") }
                )
            } else {
                val resetLinks = form.resetLinks.ifEmpty {
                    listOf(LoginLink("忘记密码", "${MineBbs.BASE}/lost-password/"))
                }
                val registerUrl = form.registerUrl?.takeIf { it.isNotBlank() }
                    ?: "${MineBbs.BASE}/register/"
                val providers = if (form.providers.isEmpty()) {
                    DEFAULT_PROVIDERS.map { LoginLink(it, MineBbs.LOGIN) }
                } else {
                    val missing = DEFAULT_PROVIDERS
                        .filter { name -> form.providers.none { it.label.equals(name, ignoreCase = true) } }
                        .map { LoginLink(it, MineBbs.LOGIN) }
                    form.providers + missing
                }
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 16.dp)
                ) {
                    Text(
                        text = "登录后可以发帖回帖、接收通知和私信、下载资源。",
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(16.dp))
                    OutlinedTextField(
                        value = account,
                        onValueChange = {
                            account = it
                            error = null
                        },
                        label = { Text("用户名或邮箱") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = password,
                        onValueChange = {
                            password = it
                            error = null
                        },
                        label = { Text("密码") },
                        singleLine = true,
                        visualTransformation = if (showPassword) VisualTransformation.None
                        else PasswordVisualTransformation(),
                        trailingIcon = {
                            TextButton(onClick = { showPassword = !showPassword }) {
                                Text(
                                    text = if (showPassword) "隐藏" else "显示",
                                    fontSize = 12.5.sp
                                )
                            }
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        resetLinks.forEach { link ->
                            TextButton(
                                onClick = { onOpenForm(link.url, link.label) },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(link.label, fontSize = 12.5.sp)
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = keepLogin, onCheckedChange = { keepLogin = it })
                        Text(
                            text = "保持登录状态",
                            fontSize = 13.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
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
                    needWebReason?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = it,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = { onOpenWeb(MineBbs.LOGIN, "登录") },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("去应用内网页登录") }
                    }
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = {
                            if (submitting) return@Button
                            submitting = true
                            error = null
                            needWebReason = null
                            scope.launch {
                                try {
                                    val result = DataRepo.login(
                                        login = account.trim(),
                                        password = password,
                                        remember = keepLogin,
                                        token = form.token
                                    )
                                    when (result) {
                                        is LoginOutcome.Ok -> {
                                            password = ""
                                            onDone()
                                        }
                                        is LoginOutcome.Failed -> error = result.message
                                        is LoginOutcome.NeedWeb -> needWebReason = result.message
                                        is LoginOutcome.TwoStep -> {
                                            twoStep = result.challenge
                                            error = null
                                            needWebReason = null
                                        }
                                    }
                                } catch (e: ChallengeRequired) {
                                    AuthGate.open(e.url)
                                } catch (e: Exception) {
                                    error = friendlyError(e)
                                } finally {
                                    submitting = false
                                }
                            }
                        },
                        enabled = account.isNotBlank() && password.isNotBlank() && !submitting,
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
                            Text("登录")
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "没有账号？",
                            fontSize = 13.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(onClick = { onOpenForm(registerUrl, "注册") }) {
                            Text("立即注册", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HorizontalDivider(Modifier.weight(1f))
                        Text(
                            text = "或者",
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp)
                        )
                        HorizontalDivider(Modifier.weight(1f))
                    }
                    Text(
                        text = "用下列方式登录：",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    providers.chunked(3).forEach { row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            row.forEach { provider ->
                                OutlinedButton(
                                    onClick = { onOpenWeb(provider.url, provider.label) },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = provider.label,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    Text(
                        text = "第三方登录会打开对应平台的授权网页，授权完成后自动返回。",
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        TextButton(onClick = { onOpenWeb(MineBbs.LOGIN, "登录") }) {
                            Text("改用应用内网页登录", fontSize = 12.5.sp)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "账号密码只提交给 minebbs.com，不经过任何第三方服务器；本客户端也不会保存你的密码。",
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                    )
                }
            }
        }
    }
}

@Composable
fun LoginNotice(
    title: String,
    message: String,
    primary: String,
    onPrimary: () -> Unit
) {
    Box(
        Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = message,
                fontSize = 13.5.sp,
                lineHeight = 20.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))
            Button(onClick = onPrimary) { Text(primary) }
        }
    }
}
