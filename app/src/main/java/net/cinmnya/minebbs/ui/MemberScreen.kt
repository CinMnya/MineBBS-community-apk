package net.cinmnya.minebbs.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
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
    var refreshToken by remember { mutableIntStateOf(0) }
    val (state, _) = rememberLoad(url, refreshToken) { DataRepo.member(url) }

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
                RefreshAction { refreshToken++ }
            }
        )
        StateHost(state, onRetry = { refreshToken++ }) { m ->
            MemberContent(m, onOpenUrl, onMessage)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MemberContent(
    m: MemberData,
    onOpenUrl: (String) -> Unit,
    onMessage: (String, String) -> Unit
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

                if (!m.messageUrl.isNullOrBlank()) {
                    Button(
                        onClick = { onMessage(m.messageUrl, m.name) },
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 16.dp)
                            .offset(y = 20.dp)
                            .height(36.dp)
                    ) { Text("私信", fontSize = 13.sp) }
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
                    MemberPostRow(post)
                }
            }
        }
    }
}

@Composable
private fun MemberPostRow(post: MemberPost) {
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
            )
        } else {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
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
                    color = MaterialTheme.colorScheme.onSurface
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
