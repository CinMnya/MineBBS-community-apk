package net.cinmnya.minebbs.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import net.cinmnya.minebbs.data.AuthGate
import net.cinmnya.minebbs.data.ChallengeRequired
import net.cinmnya.minebbs.data.DataRepo
import net.cinmnya.minebbs.data.LoginOutcome

/**
 * 原生登录页：账号密码只提交给 minebbs.com。
 * 若站点登录页启用了人机验证或两步验证，会引导到应用内网页完成，成功后自动返回。
 */
@Composable
fun LoginScreen(
    onBack: () -> Unit,
    onDone: () -> Unit,
    onOpenWeb: () -> Unit
) {
    var refreshToken by remember { mutableIntStateOf(0) }
    val (state, _) = rememberLoad("login", refreshToken) { DataRepo.loginForm() }
    val scope = rememberCoroutineScope()

    var account by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var keepLogin by remember { mutableStateOf(true) }
    var submitting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var needWebReason by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
    ) {
        TopBar(title = "登录 MineBBS", onBack = onBack)
        StateHost(state, onRetry = { refreshToken++ }) { form ->
            if (form.hasCaptcha) {
                LoginNotice(
                    title = "站点登录需要人机验证",
                    message = "MineBBS 的登录页带有人机验证，需要在应用内网页里完成。登录成功后会自动关闭网页并返回原生界面。",
                    primary = "去应用内登录",
                    onPrimary = onOpenWeb
                )
            } else {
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
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(4.dp))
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
                            onClick = onOpenWeb,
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
                                    }
                                } catch (e: ChallengeRequired) {
                                    AuthGate.open(e.url)
                                } catch (e: Exception) {
                                    error = e.message?.takeIf { it.isNotBlank() } ?: "登录失败"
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
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        TextButton(onClick = onOpenWeb) { Text("改用应用内网页登录") }
                    }
                    Spacer(Modifier.height(10.dp))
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
