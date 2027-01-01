package net.cinmnya.minebbs.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import net.cinmnya.minebbs.data.AuthGate
import net.cinmnya.minebbs.data.ChallengeRequired
import net.cinmnya.minebbs.data.DataRepo
import net.cinmnya.minebbs.data.HomeNode
import net.cinmnya.minebbs.data.ThreadSummary

@Composable
fun ForumScreen(
    url: String,
    onBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onComposeThread: (String) -> Unit
) {
    val initial = remember(url) { DataRepo.cachedForum(url) }
    var threads by remember(url) { mutableStateOf<List<ThreadSummary>>(initial?.threads.orEmpty()) }
    var nodes by remember(url) { mutableStateOf<List<HomeNode>>(initial?.nodes.orEmpty()) }
    var isCategory by remember(url) { mutableStateOf(initial?.isCategory ?: false) }
    var nextUrl by remember(url) { mutableStateOf<String?>(initial?.nextPageUrl) }
    var title by remember(url) { mutableStateOf(initial?.title?.ifEmpty { "版块" } ?: "版块") }
    var description by remember(url) { mutableStateOf<String?>(initial?.description) }
    var error by remember(url) { mutableStateOf<String?>(null) }
    var loading by remember(url) { mutableStateOf(initial == null) }
    var refreshing by remember(url) { mutableStateOf(false) }
    var loadingMore by remember(url) { mutableStateOf(false) }
    var loadMoreError by remember(url) { mutableStateOf<String?>(null) }
    var reloadTick by remember(url) { mutableIntStateOf(0) }
    val listState = rememberLazyListState()
    val gate = AuthGate.finished.value
    val scope = rememberCoroutineScope()

    LaunchedEffect(url, reloadTick, gate) {
        if (threads.isEmpty() && nodes.isEmpty()) {
            loading = true
        }
        error = null
        loadMoreError = null
        try {
            val d = DataRepo.forum(url)
            title = d.title.ifEmpty { "版块" }
            description = d.description
            threads = d.threads
            nodes = d.nodes
            isCategory = d.isCategory
            nextUrl = d.nextPageUrl
        } catch (e: ChallengeRequired) {
            AuthGate.open(e.url)
            if (threads.isEmpty() && nodes.isEmpty()) error = "需要完成安全验证"
        } catch (e: Exception) {
            if (threads.isEmpty() && nodes.isEmpty()) error = friendlyError(e)
        }
        loading = false
        refreshing = false
    }

    fun loadMore() {
        val next = nextUrl ?: return
        if (loadingMore) return
        loadingMore = true
        loadMoreError = null
        scope.launch {
            try {
                val d = DataRepo.forum(next)
                threads = threads + d.threads
                nextUrl = d.nextPageUrl
            } catch (e: ChallengeRequired) {
                AuthGate.open(e.url)
                loadMoreError = "需要完成安全验证"
            } catch (e: Exception) {
                loadMoreError = friendlyError(e)
            }
            loadingMore = false
        }
    }

    val shouldLoadMore by remember {
        derivedStateOf {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            val total = listState.layoutInfo.totalItemsCount
            total > 0 && lastVisible >= total - 4
        }
    }
    LaunchedEffect(shouldLoadMore, nextUrl, loadingMore, loadMoreError) {
        if (shouldLoadMore && nextUrl != null && !loadingMore && loadMoreError == null) {
            loadMore()
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        TopBar(title = title, onBack = onBack, actions = {
            if (!isCategory) {
                TextButton(onClick = { onComposeThread(title) }) { Text("发帖") }
            }
            RefreshAction { reloadTick++ }
        })
        when {
            loading -> ListCardSkeleton(6)
            error != null -> EmptyStateView(
                title = "加载失败",
                subtitle = error,
                actionText = "重试",
                onAction = { reloadTick++ },
                secondaryActionText = "去验证",
                onSecondaryAction = { AuthGate.open() },
                isError = true
            )
            else -> AppPullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = {
                    refreshing = true
                    reloadTick++
                },
                modifier = Modifier.fillMaxSize()
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    if (!description.isNullOrBlank()) {
                        item(key = "desc") {
                            Text(
                                text = description ?: "",
                                fontSize = 12.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    }
                    if (nodes.isNotEmpty()) {
                        item(key = "nodes") {
                            val shape = RoundedCornerShape(16.dp)
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 6.dp)
                                    .clip(shape)
                                    .background(MaterialTheme.colorScheme.surface, shape)
                                    .border(0.8.dp, MaterialTheme.colorScheme.outlineVariant, shape)
                            ) {
                                nodes.forEachIndexed { i, node ->
                                    if (i > 0) RowDivider(horizontalPadding = 14.dp)
                                    NodeRow(node, onOpenUrl)
                                }
                            }
                        }
                    }
                    itemsIndexed(threads, key = { i, t -> "$i|${t.url}|${t.title}" }) { _, t ->
                        ThreadRow(t, onOpenUrl)
                    }
                    item(key = "more") {
                        when {
                            nextUrl != null -> Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (loadingMore) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        LoadingDots(dotSize = 4.5.dp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(
                                            "正在加载更多…",
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                } else if (loadMoreError != null) {
                                    TextButton(onClick = { loadMore() }) { Text("加载失败，点击重试") }
                                } else {
                                    TextButton(onClick = { loadMore() }) { Text("加载下一页") }
                                }
                            }
                            threads.isNotEmpty() -> Text(
                                text = "已经到底啦",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 14.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                            nodes.isEmpty() -> EmptyStateView(
                                title = "暂无主题",
                                subtitle = "这个版块目前还没有发布内容"
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThreadRow(t: ThreadSummary, onOpenUrl: (String) -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 5.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface, shape)
            .border(0.8.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .clickable { onOpenUrl(t.url) }
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            if (t.deleted) {
                Box(
                    modifier = Modifier
                        .padding(top = 2.dp, end = 6.dp)
                        .background(MaterialTheme.colorScheme.error.copy(alpha = 0.14f), RoundedCornerShape(50))
                        .padding(horizontal = 7.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = "已删除",
                        fontSize = 10.5.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
            if (t.sticky) {
                Box(
                    modifier = Modifier
                        .padding(top = 2.dp, end = 6.dp)
                        .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(50))
                        .padding(horizontal = 7.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = "置顶",
                        fontSize = 10.5.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
            if (!t.prefix.isNullOrBlank()) {
                PrefixTag(t.prefix, Modifier.padding(top = 2.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = t.title,
                fontSize = 15.sp,
                lineHeight = 21.sp,
                fontWeight = FontWeight.Medium,
                color = if (t.deleted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(top = 8.dp)
        ) {
            if (!t.avatar.isNullOrBlank()) {
                AsyncImage(
                    model = t.avatar,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.Person,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = listOfNotNull(t.author, t.date).joinToString(" · "),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            val stat = listOfNotNull(
                t.replies?.let { "回复 $it" },
                t.views?.let { "查看 $it" }
            ).joinToString(" · ")
            if (stat.isNotEmpty()) {
                Text(
                    text = stat,
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
