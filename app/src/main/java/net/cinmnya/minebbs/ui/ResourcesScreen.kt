package net.cinmnya.minebbs.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Color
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
import net.cinmnya.minebbs.data.FeaturedResource
import net.cinmnya.minebbs.data.MineBbs
import net.cinmnya.minebbs.data.ResourceCategory
import net.cinmnya.minebbs.data.ResourceData
import net.cinmnya.minebbs.data.ResourceListData
import net.cinmnya.minebbs.data.ResourceSummary

/** 资源列表：推荐资源轮播、分类入口、资源条目和翻页。url 为空时使用资源首页。 */
@Composable
private fun ResourceListPage(
    url: String,
    onOpenUrl: (String) -> Unit,
    onOpenWeb: (String, String) -> Unit,
    showChrome: Boolean
) {
    var items by remember { mutableStateOf<List<ResourceSummary>>(emptyList()) }
    var data by remember { mutableStateOf<ResourceListData?>(null) }
    var nextUrl by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showCategories by remember { mutableStateOf(false) }
    var reloadTick by remember { mutableIntStateOf(0) }
    val gate = AuthGate.finished.value
    val scope = rememberCoroutineScope()

    LaunchedEffect(reloadTick, gate) {
        loading = true
        error = null
        items = emptyList()
        nextUrl = null
        try {
            val d = DataRepo.resources(url)
            data = d
            items = d.items
            nextUrl = d.nextPageUrl
        } catch (e: ChallengeRequired) {
            AuthGate.open(e.url)
            error = "需要完成安全验证"
        } catch (e: Exception) {
            error = e.message?.takeIf { it.isNotBlank() } ?: "加载失败"
        }
        loading = false
    }

    fun loadMore() {
        val next = nextUrl ?: return
        if (loadingMore) return
        loadingMore = true
        scope.launch {
            try {
                val d = DataRepo.resources(next)
                items = items + d.items
                nextUrl = d.nextPageUrl
            } catch (e: ChallengeRequired) {
                AuthGate.open(e.url)
            } catch (e: Exception) {
                error = e.message ?: "加载下一页失败"
            }
            loadingMore = false
        }
    }

    when {
        loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        error != null && items.isEmpty() -> Box(
            Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(error ?: "", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.size(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { reloadTick++ }) { Text("重试") }
                    TextButton(onClick = { AuthGate.open() }) { Text("去验证") }
                }
            }
        }
        else -> {
            val d = data
            LazyColumn(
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
                                text = "共 ${d.items.size} 个资源",
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                itemsIndexed(items, key = { i, r -> "$i|${r.url}|${r.title}" }) { _, r ->
                    ResourceRow(r, onOpenUrl)
                    RowDivider()
                }
                item(key = "more") {
                    if (nextUrl != null) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (loadingMore) {
                                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                            } else {
                                TextButton(onClick = { loadMore() }) { Text("加载下一页") }
                            }
                        }
                    } else {
                        Text(
                            text = "没有更多了",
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

            if (showCategories && d != null) {
                AlertDialog(
                    onDismissRequest = { showCategories = false },
                    title = { Text("资源分类") },
                    text = {
                        LazyColumn(Modifier.heightIn(max = 460.dp)) {
                            itemsIndexed(d.categories, key = { i, c -> "$i|${c.url}" }) { _, c ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            showCategories = false
                                            onOpenUrl(c.url)
                                        }
                                        .padding(start = (c.depth * 14).dp, top = 9.dp, bottom = 9.dp, end = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (c.depth == 0) c.title else "· ${c.title}",
                                        fontSize = if (c.depth == 0) 14.sp else 13.sp,
                                        fontWeight = if (c.depth == 0) FontWeight.SemiBold else FontWeight.Normal,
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
                    },
                    confirmButton = {
                        TextButton(onClick = { showCategories = false }) { Text("关闭") }
                    }
                )
            }
        }
    }
}

@Composable
fun ResourcesTabScreen(
    onOpenUrl: (String) -> Unit,
    onOpenWeb: (String, String) -> Unit = { _, _ -> }
) {
    var refreshToken by remember { mutableIntStateOf(0) }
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
                RefreshAction { refreshToken++ }
            }
        )
        androidx.compose.runtime.key(refreshToken) {
            ResourceListPage(
                url = "${MineBbs.BASE}/resources/",
                onOpenUrl = onOpenUrl,
                onOpenWeb = onOpenWeb,
                showChrome = true
            )
        }
    }
}

/** 资源分类页：分类下的资源列表，原生显示，支持原生翻页。 */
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
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val gate = AuthGate.finished.value
    val scope = rememberCoroutineScope()

    LaunchedEffect(url, refreshToken, gate) {
        loading = true
        error = null
        items = emptyList()
        nextUrl = null
        try {
            val d = DataRepo.resources(url)
            title = d.title.takeIf { it.isNotBlank() && it != "资源" } ?: fallbackTitle
            items = d.items
            nextUrl = d.nextPageUrl
        } catch (e: ChallengeRequired) {
            AuthGate.open(e.url)
            error = "需要完成安全验证"
        } catch (e: Exception) {
            error = e.message?.takeIf { it.isNotBlank() } ?: "加载失败"
        }
        loading = false
    }

    fun loadMore() {
        val next = nextUrl ?: return
        if (loadingMore) return
        loadingMore = true
        scope.launch {
            try {
                val d = DataRepo.resources(next)
                items = items + d.items
                nextUrl = d.nextPageUrl
            } catch (e: ChallengeRequired) {
                AuthGate.open(e.url)
            } catch (e: Exception) {
                error = e.message ?: "加载下一页失败"
            }
            loadingMore = false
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
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            error != null && items.isEmpty() -> Box(
                Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(error ?: "", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.size(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { refreshToken++ }) { Text("重试") }
                        TextButton(onClick = { onOpenWeb(url, title.ifBlank { "资源" }) }) { Text("用网页") }
                    }
                }
            }
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                itemsIndexed(items, key = { i, r -> "$i|${r.url}|${r.title}" }) { _, r ->
                    ResourceRow(r, onOpenUrl)
                    RowDivider()
                }
                item(key = "more") {
                    when {
                        nextUrl != null -> Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (loadingMore) {
                                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                            } else {
                                TextButton(onClick = { loadMore() }) { Text("加载下一页") }
                            }
                        }
                        items.isEmpty() -> Text(
                            text = "这个分类下暂时没有资源",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 30.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FeaturedResourceCard(f: FeaturedResource, onOpenUrl: (String) -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Column(
        modifier = Modifier
            .width(258.dp)
            .background(MaterialTheme.colorScheme.surface, shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .clickable { onOpenUrl(f.url) }
            .padding(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = f.icon,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(7.dp))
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
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpenUrl(r.url) }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top
    ) {
        AsyncImage(
            model = r.icon,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(6.dp))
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
                    val ratingText = if (isSystemInDarkTheme()) Color(0xFFFFB74D) else Color(0xFFD98A00)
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

@Composable
fun ResourceScreen(
    url: String,
    onBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenWeb: (String, String) -> Unit
) {
    var refreshToken by remember { mutableIntStateOf(0) }
    val (state, _) = rememberLoad(url, refreshToken) { DataRepo.resource(url) }
    val dark = isSystemInDarkTheme()
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
    ) {
        TopBar(title = "资源", onBack = onBack, actions = { RefreshAction { refreshToken++ } })
        StateHost(state, onRetry = { refreshToken++ }) { r ->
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
                                onClick = { onOpenWeb(dl, r.downloadLabel ?: "下载") },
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
