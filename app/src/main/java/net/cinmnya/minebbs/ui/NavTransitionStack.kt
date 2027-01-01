package net.cinmnya.minebbs.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 栈内单个页面的状态句柄。
 * offsetFraction: 0f = 完全显示在屏幕上；1f = 完全向右滑出屏幕。
 * 该值只在 graphicsLayer / drawWithContent 阶段读取，拖拽与动画全程 0 重组。
 */
@Stable
class StackEntry(
    val id: Long,
    val route: Route,
    initialOffsetFraction: Float
) {
    val offsetFraction = Animatable(initialOffsetFraction)
    var isExiting: Boolean = false
}

private val PUSH_POP_EASING = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
private val SWIPE_FINISH_EASING = CubicBezierEasing(0.18f, 0.90f, 0.25f, 1f)
private val SWIPE_CANCEL_EASING = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
private const val UNDER_PARALLAX_RATIO = 0.25f
private const val MAX_ALIVE_ENTRIES = 4

@Stable
class NavStackController(
    private val scope: CoroutineScope,
    internal val saveableStateHolder: SaveableStateHolder,
    private val onEntryPopped: (Route) -> Unit
) {
    private var nextId = 1L
    val entries = mutableStateListOf<StackEntry>()

    val isEmpty: Boolean get() = entries.isEmpty()

    fun lastRouteOrNull(): Route? = entries.lastOrNull { !it.isExiting }?.route

    fun push(route: Route) {
        flushExiting()
        val animated = AppSettings.predictiveBack
        val entry = StackEntry(
            id = nextId++,
            route = route,
            initialOffsetFraction = if (animated) 1f else 0f
        )
        entries.add(entry)
        if (animated) {
            scope.launch {
                try {
                    entry.offsetFraction.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = 300, easing = PUSH_POP_EASING)
                    )
                } catch (_: CancellationException) {
                    // 被返回手势或连续操作打断，属于正常情况
                }
            }
        }
    }

    /** 带平滑滑出动画的返回（顶栏返回键、普通关闭操作）。关闭预测性返回时直接退出。 */
    fun popAnimated() {
        flushExiting()
        val target = entries.lastOrNull() ?: return
        if (!AppSettings.predictiveBack) {
            removeEntry(target)
            return
        }
        finishExit(target, releaseVelocity = 0f, fromSwipe = false)
    }

    /** 立即弹出栈顶（用于发帖完成跳转到新帖、表单跳转等替换式导航）。 */
    fun popImmediate(notifyPopped: Boolean = false) {
        flushExiting()
        val target = entries.lastOrNull() ?: return
        removeEntry(target, notifyPopped = notifyPopped)
    }

    /** 连续弹出满足条件的栈顶页面（用于登录成功后关闭登录相关栈）。 */
    fun popWhile(predicate: (Route) -> Boolean) {
        flushExiting()
        while (entries.isNotEmpty() && predicate(entries.last().route)) {
            removeEntry(entries.last(), notifyPopped = false)
        }
    }

    internal fun flushExiting() {
        val exiting = entries.filter { it.isExiting }
        exiting.forEach { removeEntry(it) }
    }

    internal fun finishExit(target: StackEntry, releaseVelocity: Float, fromSwipe: Boolean) {
        if (target.isExiting || target !in entries) return
        target.isExiting = true
        scope.launch {
            try {
                val current = target.offsetFraction.value.coerceIn(0f, 1f)
                val remaining = (1f - current).coerceIn(0f, 1f)
                if (remaining > 0.002f) {
                    val isStandstill = !fromSwipe || current < 0.02f
                    val durationMs = if (isStandstill) {
                        280
                    } else {
                        val base = (260f * remaining).coerceIn(55f, 250f)
                        if (releaseVelocity > 1.2f) {
                            (remaining / releaseVelocity * 1000f * 1.35f).coerceIn(55f, base).roundToInt()
                        } else {
                            base.roundToInt()
                        }
                    }
                    val easing = if (isStandstill) PUSH_POP_EASING else SWIPE_FINISH_EASING
                    target.offsetFraction.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = durationMs, easing = easing)
                    )
                }
            } catch (_: CancellationException) {
                // 被后续快速返回或新 push 打断时，由 finally 兜底移除
            } finally {
                removeEntry(target)
            }
        }
    }

    internal fun cancelExit(target: StackEntry) {
        if (target.isExiting || target !in entries) return
        scope.launch {
            if (target.isExiting || target !in entries) return@launch
            val current = target.offsetFraction.value.coerceIn(0f, 1f)
            if (current <= 0.001f) {
                target.offsetFraction.snapTo(0f)
                return@launch
            }
            val durationMs = (240f * current).roundToInt().coerceIn(100, 240)
            try {
                target.offsetFraction.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = durationMs, easing = SWIPE_CANCEL_EASING)
                )
            } catch (_: CancellationException) {
                // 再次开始手势时自动接管
            }
        }
    }

    private fun removeEntry(target: StackEntry, notifyPopped: Boolean = true) {
        if (entries.remove(target)) {
            saveableStateHolder.removeState(target.id)
            if (notifyPopped) {
                onEntryPopped(target.route)
            }
        }
    }
}

@Composable
fun rememberNavStackController(
    onEntryPopped: (Route) -> Unit
): NavStackController {
    val scope = rememberCoroutineScope()
    val holder = rememberSaveableStateHolder()
    val latestOnEntryPopped by rememberUpdatedState(onEntryPopped)
    return remember(scope, holder) {
        NavStackController(scope, holder) { latestOnEntryPopped(it) }
    }
}

@Composable
fun NavTransitionStack(
    controller: NavStackController,
    rootContent: @Composable () -> Unit,
    routeContent: @Composable (Route) -> Unit
) {
    val entries = controller.entries
    val predictiveEnabled = AppSettings.predictiveBack
    val dark = useDarkTheme()
    val maxScrimAlpha = if (dark) 0.28f else 0.12f
    val bgColor = MaterialTheme.colorScheme.background

    // 预测性返回：开启时实时跟随手指进度，松手顺滑完成或回弹；三大金刚返回键也会走 280ms 平滑滑出
    PredictiveBackHandler(enabled = entries.isNotEmpty() && predictiveEnabled) { progressFlow ->
        controller.flushExiting()
        val target = entries.lastOrNull() ?: return@PredictiveBackHandler
        var sawProgress = false
        var lastProgress = target.offsetFraction.value
        var lastTimeNanos = System.nanoTime()
        var velocity = 0f
        try {
            progressFlow.collect { backEvent ->
                sawProgress = true
                val now = System.nanoTime()
                val p = backEvent.progress.coerceIn(0f, 1f)
                val dt = (now - lastTimeNanos) / 1_000_000_000f
                if (dt > 0.001f) {
                    val instantVel = (p - lastProgress) / dt
                    velocity = if (velocity == 0f) instantVel else velocity * 0.4f + instantVel * 0.6f
                }
                lastProgress = p
                lastTimeNanos = now
                target.offsetFraction.snapTo(p)
            }
            controller.finishExit(target, releaseVelocity = velocity.coerceAtLeast(0f), fromSwipe = sawProgress)
        } catch (e: CancellationException) {
            controller.cancelExit(target)
            throw e
        }
    }

    // 关闭预测性返回时，直接退出栈顶
    BackHandler(enabled = entries.isNotEmpty() && !predictiveEnabled) {
        controller.popImmediate(notifyPopped = true)
    }

    val topIndex = entries.lastIndex
    val topEntry = entries.lastOrNull()
    val aliveStart = (entries.size - MAX_ALIVE_ENTRIES).coerceAtLeast(0)

    Box(
        Modifier
            .fillMaxSize()
            .background(bgColor)
    ) {
        // 底层主 Tab 页始终常驻，返回首页/论坛/资源/消息/我的时零重建、零滚动丢失
        key(0L) {
            val rootRole = when {
                entries.isEmpty() -> LayerRole.TOP
                entries.size == 1 -> LayerRole.UNDER
                else -> LayerRole.BURIED
            }
            StackLayerBox(
                role = rootRole,
                topEntry = topEntry,
                maxScrimAlpha = maxScrimAlpha,
                bgColor = bgColor,
                z = 0f,
                content = rootContent
            )
        }

        // 栈内活跃页面（保留最近 4 层在组合树中，更深层通过 SaveableStateHolder 保留状态）
        for (i in aliveStart until entries.size) {
            val entry = entries[i]
            key(entry.id) {
                val role = when (i) {
                    topIndex -> LayerRole.TOP
                    topIndex - 1 -> LayerRole.UNDER
                    else -> LayerRole.BURIED
                }
                StackLayerBox(
                    role = role,
                    topEntry = topEntry,
                    maxScrimAlpha = maxScrimAlpha,
                    bgColor = bgColor,
                    z = (i + 1).toFloat()
                ) {
                    controller.saveableStateHolder.SaveableStateProvider(entry.id) {
                        routeContent(entry.route)
                    }
                }
            }
        }
    }
}

private enum class LayerRole { TOP, UNDER, BURIED }

@Composable
private fun StackLayerBox(
    role: LayerRole,
    topEntry: StackEntry?,
    maxScrimAlpha: Float,
    bgColor: Color,
    z: Float,
    content: @Composable () -> Unit
) {
    val isTop = role == LayerRole.TOP

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(z)
            .graphicsLayer {
                when (role) {
                    LayerRole.TOP -> {
                        val p = topEntry?.offsetFraction?.value?.coerceIn(0f, 1f) ?: 0f
                        translationX = size.width * p
                        alpha = 1f
                    }
                    LayerRole.UNDER -> {
                        val p = topEntry?.offsetFraction?.value?.coerceIn(0f, 1f) ?: 0f
                        translationX = -size.width * UNDER_PARALLAX_RATIO * (1f - p)
                        alpha = 1f
                    }
                    LayerRole.BURIED -> {
                        translationX = -size.width * 2f
                        alpha = 0f
                    }
                }
            }
            .drawWithContent {
                when (role) {
                    LayerRole.TOP -> {
                        val p = topEntry?.offsetFraction?.value?.coerceIn(0f, 1f) ?: 0f
                        if (p > 0.001f && p < 0.999f) {
                            val shadowW = 16.dp.toPx()
                            val shadowAlpha = (0.14f * (1f - p)).coerceIn(0f, 0.14f)
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(Color.Transparent, Color.Black.copy(alpha = shadowAlpha)),
                                    startX = -shadowW,
                                    endX = 0f
                                ),
                                topLeft = Offset(-shadowW, 0f),
                                size = Size(shadowW, size.height)
                            )
                        }
                        drawContent()
                    }
                    LayerRole.UNDER -> {
                        drawContent()
                        val p = topEntry?.offsetFraction?.value?.coerceIn(0f, 1f) ?: 0f
                        val scrimAlpha = maxScrimAlpha * (1f - p)
                        if (scrimAlpha > 0.001f) {
                            drawRect(Color.Black.copy(alpha = scrimAlpha))
                        }
                    }
                    LayerRole.BURIED -> {
                        drawContent()
                    }
                }
            }
            .background(bgColor)
            // 顶层作为兄弟图层命中屏障（不消费子控件事件）；非顶层在 Initial 阶段拦截所有触摸
            .pointerInput(isTop) {
                if (!isTop) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                        }
                    }
                }
            }
    ) {
        content()
    }
}
