package net.cinmnya.minebbs.ui

import android.content.Intent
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import net.cinmnya.minebbs.data.AuthGate
import net.cinmnya.minebbs.data.ChallengeRequired
import net.cinmnya.minebbs.data.DataRepo
import net.cinmnya.minebbs.data.DownloadProgress
import net.cinmnya.minebbs.data.FeaturedResource
import net.cinmnya.minebbs.data.LoginRequired
import net.cinmnya.minebbs.data.MineBbs
import net.cinmnya.minebbs.data.ResourceCategory
import net.cinmnya.minebbs.data.ResourceData
import net.cinmnya.minebbs.data.ResourceDownloadOutcome
import net.cinmnya.minebbs.data.ResourceDownloader
import net.cinmnya.minebbs.data.ResourceListData
import net.cinmnya.minebbs.data.ResourceSummary
import java.util.Locale

/** 资源列表：推荐资源轮播、分类入口、资源条目和翻页。url 为空时使用资源首页。 */
@Composable
private fun ResourceListPage(
    url: String,
    onOpenUrl: (String) -> Unit,
    onOpenWeb: (String, String) -> Unit,
    showChrome: Boolean,
    reselectTick: Int = 0
) {
    val initialData = remember(url, showChrome) { if (showChrome) DataRepo.cachedResources() else null }
    var items by remember { mutableStateOf<List<ResourceSummary>>(initialData?.items.orEmpty()) }
    var data by remember { mutableStateOf<ResourceListData?>(initialData) }
    var nextUrl by remember { mutableStateOf<String?>(initialData?.nextPageUrl) }
    var loading by remember { mutableStateOf(initialData == null) }
    var refreshing by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var loadMoreError by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var showCategories by remember { mutableStateOf(false) }
    var reloadTick by remember { mutableIntStateOf(0) }
    val listState = rememberLazyListState()
    val gate = AuthGate.finished.value
    val scope = rememberCoroutineScope()

    LaunchedEffect(reselectTick) {
        if (reselectTick > 0) {
            listState.animateScrollToItem(0)
        }
    }

    LaunchedEffect(reloadTick, gate) {
        if (items.isEmpty()) {
            loading = true
        }
        error = null
        loadMoreError = null
        try {
            val d = DataRepo.resources(url)
            data = d
            items = d.items
            nextUrl = d.nextPageUrl
        } catch (e: ChallengeRequired) {
            AuthGate.open(e.url)
            if (items.isEmpty()) error = "需要完成安全验证"
        } catch (e: Exception) {
            if (items.isEmpty()) error = friendlyError(e)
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
                val d = DataRepo.resources(next)
                items = items + d.items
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

    when {
        loading -> ListCardSkeleton(6)
        error != null && items.isEmpty() -> EmptyStateView(
            title = "加载失败",
            subtitle = error,
            actionText = "重试",
            onAction = { reloadTick++ },
            secondaryActionText = "去验证",
            onSecondaryAction = { AuthGate.open() },
            isError = true
        )
        else -> {
            val d = data
            AppPullToRefreshBox(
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
                    if (showChrome && d != null && d.featured.isNotEmpty()) {
                        item(key = "featured-title") { SectionTitle("推荐资源") }
                        item(key = "featured-row") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                itemsIndexed(d.featured, key = { i, f -> "$i|${f.url}" }) { _, f ->
                                    FeaturedResourceCard(f, onOpenUrl)
                                }
                            }
                        }
                    }
                    if (showChrome && d != null && d.categories.isNotEmpty()) {
                        item(key = "toolbar") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = { showCategories = true },
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.List, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("分类", fontSize = 13.sp)
                                }
                                Spacer(Modifier.weight(1f))
                                Text(
                                    text = "已加载 ${items.size} 个资源",
                                    fontSize = 11.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    itemsIndexed(items, key = { i, r -> "$i|${r.url}|${r.title}" }) { _, r ->
                        ResourceRow(r, onOpenUrl)
                    }
                    item(key = "more") {
                        if (nextUrl != null) {
                            Box(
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
                        } else {
                            Text(
                                text = "已经到底啦",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 14.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                }
            }

            if (showCategories && d != null) {
                AppDialog(
                    onDismissRequest = { showCategories = false },
                    title = "资源分类",
                    actions = listOf(
                        DialogAction("关闭", DialogBtnStyle.Secondary) { showCategories = false }
                    )
                ) {
                    LazyColumn(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp)
                    ) {
                        itemsIndexed(d.categories, key = { i, c -> "$i|${c.url}" }) { _, c ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        showCategories = false
                                        onOpenUrl(c.url)
                                    }
                                    .padding(start = (c.depth * 14).dp + 4.dp, top = 9.dp, bottom = 9.dp, end = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (c.depth == 0) c.title else "· ${c.title}",
                                    fontSize = if (c.depth == 0) 14.sp else 13.sp,
                                    fontWeight = if (c.depth == 0) FontWeight.SemiBold else FontWeight.Normal,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                if (!c.count.isNullOrBlank()) {
                                    Text(
                                        text = c.count,
                                        fontSize = 11.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ResourcesTabScreen(
    onOpenUrl: (String) -> Unit,
    onOpenWeb: (String, String) -> Unit = { _, _ -> },
    reselectTick: Int = 0
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        TopBar(
            title = "资源",
            actions = {
                IconButton(onClick = { onOpenUrl("${MineBbs.BASE}/resources/add") }) {
                    Icon(Icons.Filled.Add, contentDescription = "发布资源")
                }
            }
        )
        ResourceListPage(
            url = "${MineBbs.BASE}/resources/",
            onOpenUrl = onOpenUrl,
            onOpenWeb = onOpenWeb,
            showChrome = true,
            reselectTick = reselectTick
        )
    }
}

/** 资源分类页：分类下的资源列表，原生显示，支持下拉刷新与触底自动翻页。 */
@Composable
fun ResourceCategoryScreen(
    url: String,
    fallbackTitle: String,
    onBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenWeb: (String, String) -> Unit
) {
    var refreshToken by remember { mutableIntStateOf(0) }
    var title by remember { mutableStateOf(fallbackTitle) }
    var items by remember { mutableStateOf<List<ResourceSummary>>(emptyList()) }
    var nextUrl by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var loadMoreError by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    val gate = AuthGate.finished.value
    val scope = rememberCoroutineScope()

    LaunchedEffect(url, refreshToken, gate) {
        if (items.isEmpty()) loading = true
        error = null
        loadMoreError = null
        try {
            val d = DataRepo.resources(url)
            title = d.title.takeIf { it.isNotBlank() && it != "资源" } ?: fallbackTitle
            items = d.items
            nextUrl = d.nextPageUrl
        } catch (e: ChallengeRequired) {
            AuthGate.open(e.url)
            if (items.isEmpty()) error = "需要完成安全验证"
        } catch (e: Exception) {
            if (items.isEmpty()) error = friendlyError(e)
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
                val d = DataRepo.resources(next)
                items = items + d.items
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
            .navigationBarsPadding()
    ) {
        TopBar(
            title = title.ifBlank { "资源" },
            onBack = onBack,
            actions = { RefreshAction { refreshToken++ } }
        )
        when {
            loading -> ListCardSkeleton(6)
            error != null && items.isEmpty() -> EmptyStateView(
                title = "加载失败",
                subtitle = error,
                actionText = "重试",
                onAction = { refreshToken++ },
                secondaryActionText = "用网页查看",
                onSecondaryAction = { onOpenWeb(url, title.ifBlank { "资源" }) },
                isError = true
            )
            else -> AppPullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = {
                    refreshing = true
                    refreshToken++
                },
                modifier = Modifier.fillMaxSize()
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    itemsIndexed(items, key = { i, r -> "$i|${r.url}|${r.title}" }) { _, r ->
                        ResourceRow(r, onOpenUrl)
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
                            items.isEmpty() -> EmptyStateView(
                                title = "暂无资源",
                                subtitle = "这个分类下目前还没有资源"
                            )
                            else -> Text(
                                text = "已经到底啦",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 14.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FeaturedResourceCard(f: FeaturedResource, onOpenUrl: (String) -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .width(266.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface, shape)
            .border(0.8.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .clickable { onOpenUrl(f.url) }
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = f.icon,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            )
            Spacer(Modifier.width(9.dp))
            Text(
                text = f.title,
                fontSize = 14.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
        if (!f.blurb.isNullOrBlank()) {
            Text(
                text = f.blurb,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 5.dp)
            )
        }
        val meta = listOfNotNull(
            f.author,
            f.date?.let { "更新于 $it" },
            f.rating?.let { "★ $it" }
        ).joinToString(" · ")
        if (meta.isNotEmpty()) {
            Text(
                text = meta,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 5.dp)
            )
        }
    }
}

@Composable
fun ResourceRow(r: ResourceSummary, onOpenUrl: (String) -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 5.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface, shape)
            .border(0.8.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .clickable { onOpenUrl(r.url) }
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top
    ) {
        AsyncImage(
            model = r.icon,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                r.labels.take(2).forEach { PrefixTag(it) }
                if (!r.price.isNullOrBlank()) PriceTag(r.price)
                if (!r.category.isNullOrBlank()) {
                    Text(
                        text = r.category,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.Top,
                modifier = Modifier.padding(top = 3.dp)
            ) {
                Text(
                    text = r.title,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (!r.version.isNullOrBlank()) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = r.version,
                        fontSize = 10.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
            if (!r.blurb.isNullOrBlank()) {
                Text(
                    text = r.blurb,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 4.dp)
            ) {
                val meta = listOfNotNull(
                    r.author,
                    r.downloads?.let { "下载 $it" },
                    r.updated
                ).joinToString(" · ")
                Text(
                    text = meta,
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (!r.rating.isNullOrBlank()) {
                    val count = r.ratingCount?.removeSuffix(" 次评分")?.trim()
                    val ratingText = if (useDarkTheme()) Color(0xFFFFB74D) else Color(0xFFD98A00)
                    Text(
                        text = "★ ${r.rating}" + if (!count.isNullOrBlank()) " ($count)" else "",
                        fontSize = 11.5.sp,
                        color = ratingText,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

private sealed interface ResourceDownloadUiState {
    data class Running(val progress: DownloadProgress) : ResourceDownloadUiState
    data class Done(val saved: ResourceDownloadOutcome.Saved) : ResourceDownloadUiState
    data class Failed(val message: String, val webUrl: String) : ResourceDownloadUiState
}

@Composable
fun ResourceScreen(
    url: String,
    onBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenWeb: (String, String) -> Unit
) {
    var refreshToken by remember { mutableIntStateOf(0) }
    val (state, _) = rememberLoad(url, refreshToken, initial = DataRepo.cachedResource(url)) {
        DataRepo.resource(url)
    }
    val dark = useDarkTheme()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var downloadState by remember { mutableStateOf<ResourceDownloadUiState?>(null) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }
    var activeDownloadUrl by remember { mutableStateOf<String?>(null) }
    var activeDownloadTitle by remember { mutableStateOf<String?>(null) }

    fun startInAppDownload(dlUrl: String, label: String, resourceTitle: String?) {
        downloadJob?.cancel()
        activeDownloadUrl = dlUrl
        activeDownloadTitle = resourceTitle
        downloadState = ResourceDownloadUiState.Running(DownloadProgress())
        downloadJob = scope.launch {
            try {
                val outcome = ResourceDownloader.download(
                    context = context,
                    url = dlUrl,
                    referer = url,
                    fallbackTitle = resourceTitle,
                    onProgress = { p ->
                        downloadState = ResourceDownloadUiState.Running(p)
                    }
                )
                when (outcome) {
                    is ResourceDownloadOutcome.Saved -> {
                        downloadState = ResourceDownloadUiState.Done(outcome)
                    }
                    is ResourceDownloadOutcome.OpenWeb -> {
                        if (outcome.reason.isNullOrBlank()) {
                            downloadState = null
                            onOpenWeb(outcome.url, label)
                        } else {
                            downloadState = ResourceDownloadUiState.Failed(outcome.reason, outcome.url)
                        }
                    }
                }
            } catch (_: CancellationException) {
                downloadState = null
            } catch (e: ChallengeRequired) {
                downloadState = null
                AuthGate.open(e.url ?: dlUrl)
            } catch (_: LoginRequired) {
                downloadState = null
                AuthGate.requestLogin()
            } catch (e: Exception) {
                downloadState = ResourceDownloadUiState.Failed(
                    message = e.message?.takeIf { it.isNotBlank() } ?: "下载失败",
                    webUrl = dlUrl
                )
            }
        }
    }

    downloadState?.let { ds ->
        ResourceDownloadDialog(
            state = ds,
            onCancel = {
                downloadJob?.cancel()
                downloadState = null
            },
            onRetry = {
                val dl = activeDownloadUrl
                if (!dl.isNullOrBlank()) {
                    startInAppDownload(dl, "下载", activeDownloadTitle)
                }
            },
            onOpenWeb = { webUrl ->
                downloadJob?.cancel()
                downloadState = null
                onOpenWeb(webUrl, "下载")
            },
            onOpenFile = { saved ->
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(saved.uri, saved.mimeType)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val ok = runCatching { context.startActivity(Intent.createChooser(intent, "打开文件")) }.isSuccess
                if (!ok) {
                    downloadState = ResourceDownloadUiState.Failed("没有找到可以打开此文件的应用，文件已保存到 ${saved.locationLabel}", activeDownloadUrl ?: url)
                }
            },
            onShareFile = { saved ->
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = saved.mimeType
                    putExtra(Intent.EXTRA_STREAM, saved.uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching { context.startActivity(Intent.createChooser(intent, "分享文件")) }
            },
            onDismiss = { downloadState = null }
        )
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
    ) {
        TopBar(title = "资源", onBack = onBack, actions = { RefreshAction { refreshToken++ } })
        StateHost(
            state = state,
            onRetry = { refreshToken++ },
            loadingContent = { ArticleDetailSkeleton() }
        ) { r ->
            Column(Modifier.fillMaxSize()) {
                HtmlPage(
                    html = buildResourcePage(r, dark),
                    dark = dark,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    onLink = onOpenUrl
                )
                val dl = r.downloadUrl
                val discuss = r.discussUrl
                if (!dl.isNullOrBlank() || !discuss.isNullOrBlank()) {
                    RowDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!dl.isNullOrBlank()) {
                            Button(
                                onClick = { startInAppDownload(dl, r.downloadLabel ?: "下载", r.title) },
                                modifier = Modifier.weight(1f)
                            ) { Text(r.downloadLabel ?: "下载") }
                        }
                        if (!discuss.isNullOrBlank()) {
                            OutlinedButton(
                                onClick = { onOpenUrl(discuss) },
                                modifier = Modifier.weight(1f)
                            ) { Text("参与讨论") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ResourceDownloadDialog(
    state: ResourceDownloadUiState,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onOpenWeb: (String) -> Unit,
    onOpenFile: (ResourceDownloadOutcome.Saved) -> Unit,
    onShareFile: (ResourceDownloadOutcome.Saved) -> Unit,
    onDismiss: () -> Unit
) {
    when (state) {
        is ResourceDownloadUiState.Running -> {
            val p = state.progress
            val fraction = if (p.total > 0) (p.downloaded.toFloat() / p.total).coerceIn(0f, 1f) else null
            AppDialog(
                onDismissRequest = {},
                title = "正在下载",
                dismissOnClickOutside = false,
                actions = listOf(
                    DialogAction("取消", DialogBtnStyle.Secondary, onClick = onCancel)
                )
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Text(
                        text = p.fileName?.takeIf { it.isNotBlank() } ?: "正在连接下载服务器…",
                        fontSize = 13.5.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(12.dp))
                    if (fraction != null) {
                        LinearProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "${formatBytes(p.downloaded)} / ${formatBytes(p.total)}（${(fraction * 100).toInt()}%）",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        if (p.downloaded > 0) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "已下载 ${formatBytes(p.downloaded)}",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
        is ResourceDownloadUiState.Done -> {
            val saved = state.saved
            AppDialog(
                onDismissRequest = onDismiss,
                title = "下载完成",
                actions = listOf(
                    DialogAction("打开文件", DialogBtnStyle.Primary) { onOpenFile(saved) },
                    DialogAction("分享", DialogBtnStyle.Secondary) { onShareFile(saved) },
                    DialogAction("关闭", DialogBtnStyle.Secondary, onClick = onDismiss)
                )
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Text(
                        text = saved.fileName,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "大小：${formatBytes(saved.sizeBytes)}\n位置：${saved.locationLabel}",
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        is ResourceDownloadUiState.Failed -> {
            AppDialog(
                onDismissRequest = onDismiss,
                title = "下载提示",
                actions = listOf(
                    DialogAction("重试", DialogBtnStyle.Primary, onClick = onRetry),
                    DialogAction("用网页", DialogBtnStyle.Secondary) { onOpenWeb(state.webUrl) },
                    DialogAction("关闭", DialogBtnStyle.Secondary, onClick = onDismiss)
                )
            ) {
                Text(
                    text = state.message,
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(Locale.US, "%.2f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}
