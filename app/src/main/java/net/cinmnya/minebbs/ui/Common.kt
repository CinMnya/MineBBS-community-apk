package net.cinmnya.minebbs.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
fun <T> rememberLoad(
    vararg keys: Any?,
    initial: T? = null,
    load: suspend () -> T
): Pair<LoadState<T>, () -> Unit> {
    var state by remember { mutableStateOf<LoadState<T>>(if (initial != null) LoadState.Ok(initial) else LoadState.Loading) }
    var tick by remember { mutableIntStateOf(0) }
    val gate = AuthGate.finished.value
    LaunchedEffect(tick, gate, *keys) {
        if (state !is LoadState.Ok) {
            state = LoadState.Loading
        }
        val next = try {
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
        // 后台刷新失败时，如果当前已有缓存内容且不是鉴权/验证错误，保留旧内容避免整页闪成报错
        if (next is LoadState.Error && state is LoadState.Ok && !next.needChallenge && !next.needLogin) {
            return@LaunchedEffect
        }
        state = next
    }
    return state to { tick += 1 }
}

data class RefreshableLoad<T>(
    val state: LoadState<T>,
    val isRefreshing: Boolean,
    val refresh: () -> Unit
)

/** 支持下拉刷新状态的加载钩子：已有缓存数据时后台刷新只驱动下拉指示器，不遮挡页面内容。 */
@Composable
fun <T> rememberRefreshableLoad(
    vararg keys: Any?,
    initial: T? = null,
    load: suspend () -> T
): RefreshableLoad<T> {
    var state by remember { mutableStateOf<LoadState<T>>(if (initial != null) LoadState.Ok(initial) else LoadState.Loading) }
    var tick by remember { mutableIntStateOf(0) }
    var userRefreshing by remember { mutableStateOf(false) }
    val gate = AuthGate.finished.value
    LaunchedEffect(tick, gate, *keys) {
        if (state !is LoadState.Ok) {
            state = LoadState.Loading
        }
        val next = try {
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
        userRefreshing = false
        if (next is LoadState.Error && state is LoadState.Ok && !next.needChallenge && !next.needLogin) {
            return@LaunchedEffect
        }
        state = next
    }
    return RefreshableLoad(
        state = state,
        isRefreshing = userRefreshing,
        refresh = {
            userRefreshing = true
            tick += 1
        }
    )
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
    loadingContent: (@Composable () -> Unit)? = null,
    content: @Composable (T) -> Unit
) {
    when (state) {
        is LoadState.Loading -> Box(modifier.fillMaxSize()) {
            if (loadingContent != null) loadingContent() else ListCardSkeleton(5)
        }
        is LoadState.Error -> EmptyStateView(
            title = if (state.needLogin) "需要登录" else if (state.needChallenge) "需要安全验证" else "加载失败",
            subtitle = state.message,
            actionText = when {
                state.needLogin -> "去登录"
                state.needChallenge -> "去验证"
                else -> "重试"
            },
            onAction = when {
                state.needLogin -> { { AuthGate.requestLogin() } }
                state.needChallenge -> { { AuthGate.open() } }
                else -> onRetry
            },
            secondaryActionText = if (state.needLogin || state.needChallenge) "重试" else null,
            onSecondaryAction = if (state.needLogin || state.needChallenge) onRetry else null,
            isError = true,
            modifier = modifier
        )
        is LoadState.Ok -> content(state.value)
    }
}

/** 统一的空状态 / 错误状态卡片视图，替代裸文字提示。 */
@Composable
fun EmptyStateView(
    title: String,
    subtitle: String? = null,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
    secondaryActionText: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    isError: Boolean = false,
    modifier: Modifier = Modifier
) {
    Box(
        modifier
            .fillMaxSize()
            .padding(28.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(
                        if (isError) MaterialTheme.colorScheme.error.copy(alpha = 0.10f)
                        else MaterialTheme.colorScheme.surfaceVariant
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isError) Icons.Filled.Warning else Icons.Filled.Info,
                    contentDescription = null,
                    tint = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = title,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = subtitle,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
            if (actionText != null && onAction != null) {
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onAction,
                        shape = RoundedCornerShape(8.dp)
                    ) { Text(actionText, fontSize = 13.5.sp) }
                    if (secondaryActionText != null && onSecondaryAction != null) {
                        OutlinedButton(
                            onClick = onSecondaryAction,
                            shape = RoundedCornerShape(8.dp)
                        ) { Text(secondaryActionText, fontSize = 13.5.sp) }
                    }
                }
            }
        }
    }
}

/** 统一高对比度开关：修复 Material 3 默认 Switch 关闭态滑块与底槽颜色过近的问题。 */
@Composable
fun AppSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val dark = useDarkTheme()
    val colors = SwitchDefaults.colors(
        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
        checkedTrackColor = MaterialTheme.colorScheme.primary,
        checkedBorderColor = Color.Transparent,
        uncheckedThumbColor = if (dark) Color(0xFFD8DCE4) else Color(0xFFFFFFFF),
        uncheckedTrackColor = if (dark) Color(0xFF323744) else Color(0xFFCFD4DC),
        uncheckedBorderColor = Color.Transparent,
        disabledCheckedThumbColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.6f),
        disabledCheckedTrackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
        disabledUncheckedThumbColor = if (dark) Color(0xFF6B7280) else Color(0xFFF3F4F6),
        disabledUncheckedTrackColor = if (dark) Color(0xFF23262E) else Color(0xFFE2E6EC),
        disabledUncheckedBorderColor = Color.Transparent
    )
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        colors = colors,
        modifier = modifier.scale(0.86f)
    )
}

/** 统一圆角分组卡片：用于「我的」「设置」「关于」「账号管理」「账户设置」等设置类页面。 */
@Composable
fun CardGroup(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface, shape)
            .border(0.8.dp, MaterialTheme.colorScheme.outlineVariant, shape),
        content = content
    )
}

/** 统一的分段切换控件，替代老旧默认 TabRow。 */
@Composable
fun SegmentedTabs(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val containerShape = RoundedCornerShape(10.dp)
    val itemShape = RoundedCornerShape(8.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(containerShape)
                .background(MaterialTheme.colorScheme.surfaceVariant, containerShape)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            tabs.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clip(itemShape)
                        .background(
                            if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
                            itemShape
                        )
                        .then(
                            if (selected) Modifier.border(0.6.dp, MaterialTheme.colorScheme.outlineVariant, itemShape)
                            else Modifier
                        )
                        .clickable { onSelect(index) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontSize = 13.5.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (selected) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/** 轻量呼吸骨架屏占位块，首次无缓存加载时替代裸转圈。 */
@Composable
fun rememberSkeletonAlpha(): Float {
    val transition = rememberInfiniteTransition(label = "skeleton")
    val alpha by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850),
            repeatMode = RepeatMode.Reverse
        ),
        label = "skeleton-alpha"
    )
    return alpha
}

@Composable
fun SkeletonBlock(
    modifier: Modifier,
    alpha: Float,
    radius: Dp = 8.dp
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(radius))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = alpha))
    )
}

@Composable
fun HomeSkeleton() {
    val alpha = rememberSkeletonAlpha()
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SkeletonBlock(Modifier.fillMaxWidth().height(178.dp), alpha, radius = 14.dp)
        SkeletonBlock(Modifier.width(96.dp).height(18.dp), alpha, radius = 6.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SkeletonBlock(Modifier.weight(1f).height(118.dp), alpha, radius = 14.dp)
            SkeletonBlock(Modifier.weight(1f).height(118.dp), alpha, radius = 14.dp)
        }
        SkeletonBlock(Modifier.width(72.dp).height(18.dp), alpha, radius = 6.dp)
        repeat(3) {
            SkeletonBlock(Modifier.fillMaxWidth().height(84.dp), alpha, radius = 14.dp)
        }
    }
}

/** 极简三点呼吸加载指示器，替代默认 Material 转圈。 */
@Composable
fun LoadingDots(
    modifier: Modifier = Modifier,
    dotSize: Dp = 5.dp,
    color: Color = MaterialTheme.colorScheme.onSurface
) {
    val transition = rememberInfiniteTransition(label = "dots")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900),
            repeatMode = RepeatMode.Restart
        ),
        label = "dots-phase"
    )
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0..2) {
            val dist = kotlin.math.abs(phase - i).coerceAtMost(3f - kotlin.math.abs(phase - i))
            val active = (1f - dist).coerceIn(0f, 1f)
            val dotAlpha = 0.28f + 0.72f * active
            val dotScale = 0.78f + 0.28f * active
            Box(
                modifier = Modifier
                    .size(dotSize)
                    .graphicsLayer {
                        alpha = dotAlpha
                        scaleX = dotScale
                        scaleY = dotScale
                    }
                    .clip(CircleShape)
                    .background(color)
            )
        }
    }
}

/** 统一极简胶囊风格下拉刷新容器，替代 Material 3 默认的圆形转圈球。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppPullToRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val state = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        state = state,
        modifier = modifier,
        indicator = {
            val fraction = state.distanceFraction
            if (isRefreshing || fraction > 0.02f) {
                val clamped = fraction.coerceIn(0f, 1.35f)
                val pillShape = RoundedCornerShape(50)
                val displayAlpha = if (isRefreshing) 1f else (clamped / 0.35f).coerceIn(0f, 1f)
                val ready = clamped >= 1f
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .graphicsLayer {
                            val startY = -36.dp.toPx()
                            val restY = 12.dp.toPx()
                            val progress = if (isRefreshing) 1f else clamped.coerceAtMost(1.2f)
                            translationY = startY + (restY - startY) * progress
                            alpha = displayAlpha
                        }
                        .height(32.dp)
                        .clip(pillShape)
                        .background(MaterialTheme.colorScheme.surface, pillShape)
                        .border(0.8.dp, MaterialTheme.colorScheme.outlineVariant, pillShape)
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isRefreshing) {
                        LoadingDots(dotSize = 4.5.dp, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            text = "正在刷新",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    } else {
                        Text(
                            text = if (ready) "↑ 松开刷新" else "↓ 下拉刷新",
                            fontSize = 12.sp,
                            fontWeight = if (ready) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (ready) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        content = content
    )
}

@Composable
fun ListCardSkeleton(count: Int = 6) {
    val alpha = rememberSkeletonAlpha()
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        repeat(count) {
            val shape = RoundedCornerShape(14.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(MaterialTheme.colorScheme.surface, shape)
                    .border(0.6.dp, MaterialTheme.colorScheme.outlineVariant, shape)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SkeletonBlock(Modifier.fillMaxWidth(0.82f).height(16.dp), alpha, radius = 6.dp)
                SkeletonBlock(Modifier.fillMaxWidth(0.55f).height(13.dp), alpha, radius = 6.dp)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SkeletonBlock(Modifier.size(20.dp), alpha, radius = 50.dp)
                    SkeletonBlock(Modifier.width(120.dp).height(12.dp), alpha, radius = 6.dp)
                }
            }
        }
    }
}

/** 个人主页骨架屏：封面 + 悬浮头像 + 操作按钮 + 统计卡片 + 空间动态。 */
@Composable
fun MemberProfileSkeleton() {
    val alpha = rememberSkeletonAlpha()
    val cardShape = RoundedCornerShape(16.dp)
    Column(
        Modifier
            .fillMaxSize()
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp)
                .clip(cardShape)
                .background(MaterialTheme.colorScheme.surface, cardShape)
                .border(0.6.dp, MaterialTheme.colorScheme.outlineVariant, cardShape)
        ) {
            SkeletonBlock(Modifier.fillMaxWidth().height(136.dp), alpha, radius = 0.dp)
            Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SkeletonBlock(
                        Modifier
                            .offset(y = (-24).dp)
                            .size(72.dp),
                        alpha,
                        radius = 50.dp
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SkeletonBlock(Modifier.width(124.dp).height(18.dp), alpha, radius = 6.dp)
                        SkeletonBlock(Modifier.width(86.dp).height(13.dp), alpha, radius = 6.dp)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SkeletonBlock(Modifier.weight(1f).height(34.dp), alpha, radius = 50.dp)
                    SkeletonBlock(Modifier.weight(1f).height(34.dp), alpha, radius = 50.dp)
                    SkeletonBlock(Modifier.weight(1f).height(34.dp), alpha, radius = 50.dp)
                }
            }
        }
        CardGroup {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 16.dp, horizontal = 14.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                repeat(3) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SkeletonBlock(Modifier.width(42.dp).height(18.dp), alpha, radius = 6.dp)
                        SkeletonBlock(Modifier.width(34.dp).height(12.dp), alpha, radius = 6.dp)
                    }
                }
            }
        }
        repeat(2) {
            CardGroup {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SkeletonBlock(Modifier.size(30.dp), alpha, radius = 50.dp)
                        SkeletonBlock(Modifier.width(100.dp).height(13.dp), alpha, radius = 6.dp)
                    }
                    SkeletonBlock(Modifier.fillMaxWidth(0.9f).height(14.dp), alpha, radius = 6.dp)
                    SkeletonBlock(Modifier.fillMaxWidth(0.62f).height(14.dp), alpha, radius = 6.dp)
                }
            }
        }
    }
}

/** 「我的」页骨架屏：用户头卡 + 分组菜单。 */
@Composable
fun MeProfileSkeleton() {
    val alpha = rememberSkeletonAlpha()
    Column(
        Modifier
            .fillMaxSize()
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CardGroup {
            Row(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SkeletonBlock(Modifier.size(66.dp), alpha, radius = 50.dp)
                Spacer(Modifier.width(14.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SkeletonBlock(Modifier.width(130.dp).height(20.dp), alpha, radius = 6.dp)
                    SkeletonBlock(Modifier.width(105.dp).height(13.dp), alpha, radius = 6.dp)
                }
            }
        }
        repeat(2) {
            CardGroup {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    SkeletonBlock(Modifier.fillMaxWidth(0.45f).height(15.dp), alpha, radius = 6.dp)
                    RowDivider()
                    SkeletonBlock(Modifier.fillMaxWidth(0.55f).height(15.dp), alpha, radius = 6.dp)
                }
            }
        }
    }
}

/** 帖子 / 资源 / 私信详情页骨架屏：标题头卡 + 正文段落 + 回复占位。 */
@Composable
fun ArticleDetailSkeleton() {
    val alpha = rememberSkeletonAlpha()
    Column(
        Modifier
            .fillMaxSize()
            .padding(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        CardGroup {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SkeletonBlock(Modifier.width(46.dp).height(18.dp), alpha, radius = 4.dp)
                    SkeletonBlock(Modifier.width(84.dp).height(16.dp), alpha, radius = 4.dp)
                }
                SkeletonBlock(Modifier.fillMaxWidth(0.92f).height(20.dp), alpha, radius = 6.dp)
                SkeletonBlock(Modifier.fillMaxWidth(0.65f).height(20.dp), alpha, radius = 6.dp)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SkeletonBlock(Modifier.size(22.dp), alpha, radius = 50.dp)
                    SkeletonBlock(Modifier.width(110.dp).height(13.dp), alpha, radius = 6.dp)
                }
            }
        }
        CardGroup {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SkeletonBlock(Modifier.fillMaxWidth().height(14.dp), alpha, radius = 6.dp)
                SkeletonBlock(Modifier.fillMaxWidth(0.94f).height(14.dp), alpha, radius = 6.dp)
                SkeletonBlock(Modifier.fillMaxWidth(0.78f).height(14.dp), alpha, radius = 6.dp)
                SkeletonBlock(Modifier.fillMaxWidth().height(146.dp), alpha, radius = 10.dp)
                SkeletonBlock(Modifier.fillMaxWidth(0.86f).height(14.dp), alpha, radius = 6.dp)
            }
        }
        CardGroup {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SkeletonBlock(Modifier.size(24.dp), alpha, radius = 50.dp)
                    SkeletonBlock(Modifier.width(90.dp).height(13.dp), alpha, radius = 6.dp)
                }
                SkeletonBlock(Modifier.fillMaxWidth(0.84f).height(14.dp), alpha, radius = 6.dp)
                SkeletonBlock(Modifier.fillMaxWidth(0.52f).height(14.dp), alpha, radius = 6.dp)
            }
        }
    }
}

/** 表单 / 编辑类页面骨架屏：卡片内字段与底部按钮占位。 */
@Composable
fun FormSkeleton() {
    val alpha = rememberSkeletonAlpha()
    Column(
        Modifier
            .fillMaxSize()
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        CardGroup {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                repeat(3) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SkeletonBlock(Modifier.width(72.dp).height(13.dp), alpha, radius = 5.dp)
                        SkeletonBlock(Modifier.fillMaxWidth().height(44.dp), alpha, radius = 10.dp)
                    }
                }
            }
        }
        SkeletonBlock(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp)
                .height(46.dp),
            alpha,
            radius = 10.dp
        )
    }
}

/** 版主面板骨架屏：指标卡 + 日志列表。 */
@Composable
fun ModeratorPanelSkeleton() {
    val alpha = rememberSkeletonAlpha()
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SkeletonBlock(Modifier.fillMaxWidth().height(40.dp), alpha, radius = 10.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(3) {
                SkeletonBlock(Modifier.weight(1f).height(76.dp), alpha, radius = 14.dp)
            }
        }
        repeat(3) {
            SkeletonBlock(Modifier.fillMaxWidth().height(84.dp), alpha, radius = 14.dp)
        }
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

// ---------------------------------------------------------------- 统一克制风格弹窗

enum class DialogBtnStyle { Primary, Secondary, Destructive }

data class DialogAction(
    val text: String,
    val style: DialogBtnStyle = DialogBtnStyle.Secondary,
    val enabled: Boolean = true,
    val onClick: () -> Unit
)

@Composable
fun AppDialog(
    onDismissRequest: () -> Unit,
    title: String,
    dismissOnClickOutside: Boolean = true,
    actions: List<DialogAction> = emptyList(),
    content: @Composable () -> Unit
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = dismissOnClickOutside
        )
    ) {
        val shape = RoundedCornerShape(12.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 32.dp)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surface, shape)
                .border(0.6.dp, MaterialTheme.colorScheme.outlineVariant, shape)
                .padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = title,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(14.dp))
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                content()
            }
            if (actions.isNotEmpty()) {
                Spacer(Modifier.height(20.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    actions.forEach { act ->
                        val bg = when (act.style) {
                            DialogBtnStyle.Primary -> MaterialTheme.colorScheme.primary
                            DialogBtnStyle.Secondary -> MaterialTheme.colorScheme.surfaceVariant
                            DialogBtnStyle.Destructive -> MaterialTheme.colorScheme.surfaceVariant
                        }
                        val fg = when (act.style) {
                            DialogBtnStyle.Primary -> MaterialTheme.colorScheme.onPrimary
                            DialogBtnStyle.Secondary -> MaterialTheme.colorScheme.onSurface
                            DialogBtnStyle.Destructive -> MaterialTheme.colorScheme.error
                        }
                        val btnShape = RoundedCornerShape(8.dp)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(btnShape)
                                .background(if (act.enabled) bg else bg.copy(alpha = 0.5f), btnShape)
                                .clickable(enabled = act.enabled, onClick = act.onClick),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = act.text,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (act.enabled) fg else fg.copy(alpha = 0.5f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AppConfirmDialog(
    onDismissRequest: () -> Unit,
    title: String,
    message: String,
    confirmText: String,
    cancelText: String = "取消",
    destructive: Boolean = false,
    busy: Boolean = false,
    onConfirm: () -> Unit
) {
    AppDialog(
        onDismissRequest = onDismissRequest,
        title = title,
        dismissOnClickOutside = !busy,
        actions = listOf(
            DialogAction(
                text = confirmText,
                style = if (destructive) DialogBtnStyle.Destructive else DialogBtnStyle.Primary,
                enabled = !busy,
                onClick = onConfirm
            ),
            DialogAction(
                text = cancelText,
                style = DialogBtnStyle.Secondary,
                enabled = !busy,
                onClick = onDismissRequest
            )
        )
    ) {
        Text(
            text = message,
            fontSize = 13.5.sp,
            lineHeight = 20.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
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
