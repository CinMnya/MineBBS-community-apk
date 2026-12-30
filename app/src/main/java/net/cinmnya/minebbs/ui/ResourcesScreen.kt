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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import net.cinmnya.minebbs.data.ResourceData
import net.cinmnya.minebbs.data.ResourceSummary

@Composable
fun ResourcesTabScreen(onOpenUrl: (String) -> Unit) {
    var items by remember { mutableStateOf<List<ResourceSummary>>(emptyList()) }
    var nextUrl by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadTick by remember { mutableIntStateOf(0) }
    val gate = AuthGate.finished.value
    val scope = rememberCoroutineScope()

    LaunchedEffect(reloadTick, gate) {
        loading = true
        error = null
        items = emptyList()
        nextUrl = null
        try {
            val d = DataRepo.resources()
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
    ) {
        TopBar(title = "资源", actions = { RefreshAction { reloadTick++ } })
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            error != null -> Box(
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
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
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
        }
    }
}

@Composable
private fun ResourceRow(r: ResourceSummary, onOpenUrl: (String) -> Unit) {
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
