package net.cinmnya.minebbs.ui

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.cinmnya.minebbs.data.AuthGate
import net.cinmnya.minebbs.data.ChallengeRequired
import net.cinmnya.minebbs.data.DataRepo
import net.cinmnya.minebbs.data.MemberData
import net.cinmnya.minebbs.data.MemberPost

/** 原生会员资料页：个人背景图、头像、全部身份徽章、统计、个人空间留言与标签入口。 */
@Composable
fun MemberScreen(
    url: String,
    onBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenWeb: () -> Unit,
    onMessage: (String, String) -> Unit
) {
    var busyAction by remember { mutableStateOf<String?>(null) }
    val load = rememberRefreshableLoad(url, initial = DataRepo.cachedMember(url)) {
        DataRepo.member(url)
    }
    val state = load.state
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    fun toggleSwitch(actionKey: String, actionUrl: String, token: String, fallbackDone: String) {
        if (busyAction != null) return
        busyAction = actionKey
        scope.launch {
            try {
                val r = DataRepo.performModSwitch(actionUrl, token, url)
                Toast.makeText(
                    context,
                    r.message?.takeIf { it.isNotBlank() && it != "操作已完成" } ?: if (r.ok) fallbackDone else "操作失败",
                    Toast.LENGTH_SHORT
                ).show()
                if (r.ok) load.refresh()
            } catch (e: ChallengeRequired) {
                AuthGate.open(e.url)
                Toast.makeText(context, "需要完成安全验证", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, friendlyError(e), Toast.LENGTH_SHORT).show()
            } finally {
                busyAction = null
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
    ) {
        val title = (state as? LoadState.Ok)?.value?.name?.takeIf { it.isNotBlank() } ?: "会员资料"
        TopBar(
            title = title,
            onBack = onBack,
            actions = {
                OpenWebAction(onClick = onOpenWeb)
                RefreshAction { load.refresh() }
            }
        )
        StateHost(
            state = state,
            onRetry = { load.refresh() },
            loadingContent = { MemberProfileSkeleton() }
        ) { m ->
            AppPullToRefreshBox(
                isRefreshing = load.isRefreshing,
                onRefresh = { load.refresh() },
                modifier = Modifier.fillMaxSize()
            ) {
                MemberContent(
                    m = m,
                    busyAction = busyAction,
                    onOpenUrl = onOpenUrl,
                    onMessage = onMessage,
                    onFollow = {
                        val fUrl = m.followUrl ?: return@MemberContent
                        toggleSwitch("follow", fUrl, m.xfToken, if (m.isFollowing) "已取消关注" else "已关注")
                    },
                    onIgnore = {
                        val iUrl = m.ignoreUrl ?: return@MemberContent
                        toggleSwitch("ignore", iUrl, m.xfToken, if (m.isIgnoring) "已取消屏蔽" else "已屏蔽")
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MemberContent(
    m: MemberData,
    busyAction: String?,
    onOpenUrl: (String) -> Unit,
    onMessage: (String, String) -> Unit,
    onFollow: () -> Unit,
    onIgnore: () -> Unit
) {
    val cardShape = RoundedCornerShape(16.dp)
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 顶部背景图 + 悬浮头像卡片
        Column(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (!m.bannerUrl.isNullOrBlank()) 168.dp else 72.dp)
            ) {
                if (!m.bannerUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = m.bannerUrl,
                        contentDescription = "个人背景图",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        Color.Black.copy(alpha = 0.45f)
                                    )
                                )
                            )
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    )
                }

                // 左下角叠加头像
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 16.dp)
                        .offset(y = 28.dp)
                        .size(76.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(3.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    if (!m.avatar.isNullOrBlank()) {
                        AsyncImage(
                            model = m.avatar,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            Icons.Filled.Person,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }

                if (!m.messageUrl.isNullOrBlank() || !m.followUrl.isNullOrBlank() || !m.ignoreUrl.isNullOrBlank()) {
                    val grayColors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 16.dp)
                            .offset(y = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!m.followUrl.isNullOrBlank()) {
                            val label = if (busyAction == "follow") "…" else if (m.isFollowing) "已关注" else "关注"
                            Button(
                                onClick = onFollow,
                                enabled = busyAction == null,
                                shape = RoundedCornerShape(50),
                                colors = if (m.isFollowing) grayColors else ButtonDefaults.buttonColors(),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                modifier = Modifier.height(34.dp)
                            ) { Text(label, fontSize = 12.5.sp) }
                        }
                        if (!m.ignoreUrl.isNullOrBlank()) {
                            val label = if (busyAction == "ignore") "…" else if (m.isIgnoring) "已屏蔽" else "屏蔽"
                            Button(
                                onClick = onIgnore,
                                enabled = busyAction == null,
                                shape = RoundedCornerShape(50),
                                colors = grayColors,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                modifier = Modifier.height(34.dp)
                            ) { Text(label, fontSize = 12.5.sp) }
                        }
                        if (!m.messageUrl.isNullOrBlank()) {
                            Button(
                                onClick = { onMessage(m.messageUrl, m.name) },
                                shape = RoundedCornerShape(50),
                                colors = grayColors,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                modifier = Modifier.height(34.dp)
                            ) { Text("私信", fontSize = 12.5.sp) }
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 36.dp, bottom = 16.dp)
            ) {
                Text(
                    text = m.name.ifBlank { "未知用户" },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (m.banners.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(top = 8.dp)
                    ) {
                        m.banners.forEach { PrefixTag(it) }
                    }
                }
                val sub = listOfNotNull(m.userTitle, m.blurb).filter { it.isNotBlank() }
                if (sub.isNotEmpty()) {
                    Text(
                        text = sub.joinToString(" · "),
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                val info = listOfNotNull(
                    m.registered?.let { "注册：$it" },
                    m.online?.let { "在线：$it" },
                    m.lastSeen?.let { "活跃：$it" }
                )
                if (info.isNotEmpty()) {
                    Text(
                        text = info.joinToString("  ·  "),
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        }

        // 主页背景音乐卡片
        if (!m.musicUrl.isNullOrBlank()) {
            ProfileMusicCard(
                url = m.musicUrl,
                title = m.musicTitle ?: "个人主页音乐"
            )
        }

        // 数据统计卡片
        if (m.stats.isNotEmpty()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .clip(cardShape)
                    .background(MaterialTheme.colorScheme.surface, cardShape)
                    .border(0.6.dp, MaterialTheme.colorScheme.outlineVariant, cardShape)
                    .padding(horizontal = 8.dp, vertical = 12.dp)
            ) {
                m.stats.chunked(4).forEachIndexed { idx, row ->
                    if (idx > 0) Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { st ->
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(enabled = !st.url.isNullOrBlank()) {
                                        st.url?.let(onOpenUrl)
                                    }
                                    .padding(vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = st.value,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Black,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = st.label,
                                    fontSize = 11.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                            }
                        }
                        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }

        // 子页面入口卡片（动态、发帖、勋章等）
        val tabs = m.tabs.filter { it.url.trimEnd('/') != m.url.trimEnd('/') }
        if (tabs.isNotEmpty()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .clip(cardShape)
                    .background(MaterialTheme.colorScheme.surface, cardShape)
                    .border(0.6.dp, MaterialTheme.colorScheme.outlineVariant, cardShape)
            ) {
                tabs.forEachIndexed { i, tab ->
                    if (i > 0) RowDivider(horizontalPadding = 16.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenUrl(tab.url) }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = tab.label,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "›",
                            fontSize = 20.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    }
                }
            }
        }

        // 个人空间留言
        if (m.profilePosts.isNotEmpty()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .clip(cardShape)
                    .background(MaterialTheme.colorScheme.surface, cardShape)
                    .border(0.6.dp, MaterialTheme.colorScheme.outlineVariant, cardShape)
            ) {
                Text(
                    text = "个人空间留言（${m.profilePosts.size}）",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
                RowDivider(horizontalPadding = 16.dp)
                m.profilePosts.forEachIndexed { i, post ->
                    if (i > 0) RowDivider(horizontalPadding = 16.dp)
                    MemberPostRow(post, onOpenUrl)
                }
            }
        }
    }
}

@Composable
private fun ProfileMusicCard(url: String, title: String) {
    val cardShape = RoundedCornerShape(16.dp)
    var player by remember(url) { mutableStateOf<MediaPlayer?>(null) }
    var preparing by remember(url) { mutableStateOf(false) }
    var playing by remember(url) { mutableStateOf(false) }
    var positionMs by remember(url) { mutableIntStateOf(0) }
    var durationMs by remember(url) { mutableIntStateOf(0) }
    var errorMsg by remember(url) { mutableStateOf<String?>(null) }

    DisposableEffect(url) {
        onDispose {
            runCatching {
                player?.stop()
                player?.release()
            }
            player = null
        }
    }

    LaunchedEffect(playing, player) {
        while (playing) {
            val mp = player ?: break
            positionMs = runCatching { mp.currentPosition }.getOrDefault(positionMs)
            durationMs = runCatching { mp.duration }.getOrDefault(durationMs).coerceAtLeast(0)
            delay(400)
        }
    }

    fun togglePlay() {
        val existing = player
        if (existing != null) {
            if (playing) {
                runCatching { existing.pause() }
                playing = false
            } else {
                runCatching { existing.start() }
                playing = true
            }
            return
        }
        if (preparing) return
        preparing = true
        errorMsg = null
        val mp = MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .build()
            )
            setOnPreparedListener {
                preparing = false
                durationMs = it.duration.coerceAtLeast(0)
                it.start()
                playing = true
            }
            setOnCompletionListener {
                playing = false
                positionMs = 0
            }
            setOnErrorListener { _, _, _ ->
                preparing = false
                playing = false
                errorMsg = "音频加载失败"
                runCatching { release() }
                player = null
                true
            }
        }
        player = mp
        runCatching {
            mp.setDataSource(url)
            mp.prepareAsync()
        }.onFailure {
            preparing = false
            errorMsg = "音频地址无法播放"
            runCatching { mp.release() }
            player = null
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .clip(cardShape)
            .background(MaterialTheme.colorScheme.surface, cardShape)
            .border(0.6.dp, MaterialTheme.colorScheme.outlineVariant, cardShape)
            .clickable { togglePlay() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            when {
                preparing -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                playing -> Row(
                    horizontalArrangement = Arrangement.spacedBy(3.5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .width(3.dp)
                            .height(13.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(MaterialTheme.colorScheme.onSurface)
                    )
                    Box(
                        Modifier
                            .width(3.dp)
                            .height(13.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(MaterialTheme.colorScheme.onSurface)
                    )
                }
                else -> Icon(
                    Icons.Filled.PlayArrow,
                    contentDescription = "播放",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                val timeText = when {
                    errorMsg != null -> errorMsg
                    durationMs > 0 -> "${formatMusicTime(positionMs)} / ${formatMusicTime(durationMs)}"
                    preparing -> "缓冲中…"
                    else -> "点击播放"
                }
                if (!timeText.isNullOrBlank()) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = timeText,
                        fontSize = 11.sp,
                        color = if (errorMsg != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (durationMs > 0) {
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(50))
                )
            }
        }
    }
}

private fun formatMusicTime(ms: Int): String {
    val sec = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(sec / 60, sec % 60)
}

@Composable
private fun MemberPostRow(post: MemberPost, onOpenUrl: (String) -> Unit) {
    val openProfile: () -> Unit = {
        val u = post.authorUrl
        if (!u.isNullOrBlank()) onOpenUrl(u)
    }
    val hasUrl = !post.authorUrl.isNullOrBlank()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top
    ) {
        if (!post.avatar.isNullOrBlank()) {
            AsyncImage(
                model = post.avatar,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable(enabled = hasUrl) { openProfile() }
            )
        } else {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable(enabled = hasUrl) { openProfile() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.Person,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = post.author,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.clickable(enabled = hasUrl) { openProfile() }
                )
                if (!post.date.isNullOrBlank()) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = post.date,
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (post.body.isNotBlank()) {
                Text(
                    text = post.body,
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}
