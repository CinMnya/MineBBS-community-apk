package net.cinmnya.minebbs.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import net.cinmnya.minebbs.data.DataRepo
import net.cinmnya.minebbs.data.SimpleItem
import net.cinmnya.minebbs.data.SimplePage

/**
 * 通用原生子页面：把会员的近期信息、资源、勋章、个人信息、背包等页面
 * 尽量解析成原生列表/资料展示，解析不到内容时再提供应用内网页入口。
 */
@Composable
fun SimplePageScreen(
    url: String,
    fallbackTitle: String,
    onBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenWeb: () -> Unit
) {
    var refreshToken by remember { mutableIntStateOf(0) }
    val (state, _) = rememberLoad(url, refreshToken) { DataRepo.simplePage(url, fallbackTitle) }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
    ) {
        val pageTitle = (state as? LoadState.Ok)?.value?.title?.takeIf { it.isNotBlank() }
            ?: fallbackTitle.ifBlank { "页面" }
        TopBar(
            title = pageTitle,
            onBack = onBack,
            actions = { RefreshAction { refreshToken++ } }
        )
        StateHost(state, onRetry = { refreshToken++ }) { page ->
            if (page.isEmpty) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "这个页面暂时无法提取内容",
                            fontSize = 13.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = onOpenWeb) { Text("在应用内网页中打开") }
                    }
                }
            } else {
                SimplePageContent(page, onOpenUrl)
            }
        }
    }
}

@Composable
private fun SimplePageContent(page: SimplePage, onOpenUrl: (String) -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 20.dp)
    ) {
        if (page.pairs.isNotEmpty()) {
            item(key = "pairs") {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .background(MaterialTheme.colorScheme.surface)
                ) {
                    page.pairs.forEachIndexed { index, (label, value) ->
                        if (index > 0) RowDivider()
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = label,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.width(84.dp)
                            )
                            Text(
                                text = value,
                                fontSize = 13.5.sp,
                                lineHeight = 19.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
        if (page.paragraphs.isNotEmpty()) {
            item(key = "paragraphs") {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    page.paragraphs.forEach { paragraph ->
                        Text(
                            text = paragraph,
                            fontSize = 14.sp,
                            lineHeight = 21.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
        if (page.items.isNotEmpty()) {
            itemsIndexed(
                page.items,
                key = { index, item -> "$index|${item.url ?: ""}|${item.title}" }
            ) { _, item ->
                SimpleItemRow(item, onOpenUrl)
                RowDivider()
            }
        }
    }
}

@Composable
private fun SimpleItemRow(item: SimpleItem, onOpenUrl: (String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .clickable(enabled = !item.url.isNullOrBlank()) {
                item.url?.let(onOpenUrl)
            }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top
    ) {
        if (!item.icon.isNullOrBlank()) {
            AsyncImage(
                model = item.icon,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            )
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!item.badge.isNullOrBlank()) {
                    PrefixTag(item.badge, Modifier.padding(end = 6.dp))
                }
                Text(
                    text = item.title,
                    fontSize = 14.5.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            if (!item.subtitle.isNullOrBlank()) {
                Text(
                    text = item.subtitle,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 3.dp)
                )
            }
            if (!item.snippet.isNullOrBlank()) {
                Text(
                    text = item.snippet,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            if (!item.meta.isNullOrBlank()) {
                Text(
                    text = item.meta,
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}
