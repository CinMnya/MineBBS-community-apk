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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.cinmnya.minebbs.data.AuthGate
import net.cinmnya.minebbs.data.ChallengeRequired
import net.cinmnya.minebbs.data.HttpError
import net.cinmnya.minebbs.data.LoginRequired
import net.cinmnya.minebbs.data.SessionExpired

// ---------------------------------------------------------------- 加载状态

sealed interface LoadState<out T> {
    data object Loading : LoadState<Nothing>
    data class Ok<T>(val value: T) : LoadState<T>
    data class Error(
        val message: String,
        val needChallenge: Boolean = false,
        val needLogin: Boolean = false
    ) : LoadState<Nothing>
}

@Composable
fun <T> rememberLoad(vararg keys: Any?, load: suspend () -> T): Pair<LoadState<T>, () -> Unit> {
    var state by remember { mutableStateOf<LoadState<T>>(LoadState.Loading) }
    var tick by remember { mutableIntStateOf(0) }
    val gate = AuthGate.finished.value
    LaunchedEffect(tick, gate, *keys) {
        state = LoadState.Loading
        state = try {
            LoadState.Ok(load())
        } catch (e: ChallengeRequired) {
            AuthGate.open(e.url)
            LoadState.Error("需要完成安全验证", needChallenge = true)
        } catch (e: SessionExpired) {
            AuthGate.sessionExpired()
            LoadState.Error(e.message ?: "登录已过期，请重新登录", needLogin = true)
        } catch (e: LoginRequired) {
            LoadState.Error("登录后才能查看这个页面", needLogin = true)
        } catch (e: HttpError) {
            LoadState.Error("服务器返回 HTTP ${e.code}")
        } catch (e: Exception) {
            LoadState.Error(friendlyError(e))
        }
    }
    return state to { tick += 1 }
}

/** 把异常转成用户能看懂的提示，不把系统英文或空消息直接丢到界面上。 */
fun friendlyError(e: Throwable): String = when (e) {
    is ChallengeRequired -> "需要完成安全验证"
    is SessionExpired -> "登录已过期，请重新登录"
    is LoginRequired -> "登录后才能查看这个页面"
    is HttpError -> "服务器返回错误（HTTP ${e.code}）"
    is java.net.UnknownHostException -> "无法连接到服务器，请检查网络"
    is java.net.SocketTimeoutException -> "连接超时，请稍后重试"
    is java.net.ConnectException -> "无法连接到服务器，请检查网络"
    is java.net.NoRouteToHostException -> "网络不可用，请检查网络设置"
    is javax.net.ssl.SSLException -> "安全连接失败，请检查网络或系统时间"
    else -> {
        val msg = e.message?.takeIf { it.isNotBlank() }
        val lower = msg?.lowercase().orEmpty()
        when {
            msg == null -> "操作失败，请重试"
            lower.contains("failed to connect") || lower.contains("unreachable") -> "无法连接到服务器，请检查网络"
            lower.contains("timeout") || lower.contains("timed out") -> "连接超时，请稍后重试"
            lower.contains("canceled") || lower.contains("cancelled") -> "请求已取消"
            lower.contains("unexpected end of stream") -> "连接中断，请重试"
            lower.contains("unable to resolve host") -> "无法连接到服务器，请检查网络"
            else -> msg
        }
    }
}

@Composable
fun <T> StateHost(
    state: LoadState<T>,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit
) {
    when (state) {
        is LoadState.Loading -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        is LoadState.Error -> Box(modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = state.message,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onRetry) { Text("重试") }
                    if (state.needLogin) {
                        TextButton(onClick = { AuthGate.requestLogin() }) { Text("去登录") }
                    }
                    if (state.needChallenge) {
                        TextButton(onClick = { AuthGate.open() }) { Text("去验证") }
                    }
                }
            }
        }
        is LoadState.Ok -> content(state.value)
    }
}

// ---------------------------------------------------------------- 通用小部件

@Composable
fun TopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable () -> Unit = {}
) {
    val bg = MaterialTheme.colorScheme.background
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(bg)
            .statusBarsPadding()
            .height(56.dp)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
            }
        } else {
            Spacer(Modifier.size(12.dp))
        }
        Text(
            text = title,
            style = if (onBack == null) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        actions()
        Spacer(Modifier.size(4.dp))
    }
}

@Composable
fun RefreshAction(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(Icons.Filled.Refresh, contentDescription = "刷新")
    }
}

private val OpenExternalIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "OpenExternal",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            // Rounded square box (top-right corner open)
            moveTo(14f, 4f)
            horizontalLineTo(19f)
            verticalLineTo(9f)
            moveTo(10f, 14f)
            lineTo(19f, 5f)
            moveTo(19f, 13f)
            verticalLineTo(18f)
            curveTo(19f, 19.1f, 18.1f, 20f, 17f, 20f)
            horizontalLineTo(6f)
            curveTo(4.9f, 20f, 4f, 19.1f, 4f, 18f)
            verticalLineTo(7f)
            curveTo(4f, 5.9f, 4.9f, 5f, 6f, 5f)
            horizontalLineTo(11f)
        }
    }.build()
}

/** 统一的外链/用网页打开图标按钮，替代顶栏生硬的文字按钮。 */
@Composable
fun OpenWebAction(
    contentDescription: String = "在网页中打开",
    onClick: () -> Unit
) {
    IconButton(onClick = onClick) {
        Icon(
            imageVector = OpenExternalIcon,
            contentDescription = contentDescription,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
fun PrefixTag(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
fun PriceTag(text: String, modifier: Modifier = Modifier) {
    val dark = useDarkTheme()
    val bg = if (dark) Color(0xFF3A2910) else Color(0xFFFFF1DA)
    val fg = if (dark) Color(0xFFFFC56B) else Color(0xFF9C5B00)
    Box(
        modifier = modifier
            .background(bg, RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            color = fg,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
fun RowDivider(horizontalPadding: Dp = 0.dp) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding)
            .height(0.6.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f))
    )
}

fun escapeHtml(s: String): String = s
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace("\"", "&quot;")
