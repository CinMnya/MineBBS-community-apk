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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import net.cinmnya.minebbs.data.DataRepo
import net.cinmnya.minebbs.data.FeaturedItem
import net.cinmnya.minebbs.data.HomeCategory
import net.cinmnya.minebbs.data.HomeData
import net.cinmnya.minebbs.data.HomeNode
import net.cinmnya.minebbs.data.LatestResource
import net.cinmnya.minebbs.data.LatestThread

@Composable
fun HomeScreen(onOpenUrl: (String) -> Unit) {
    var refreshToken by remember { mutableIntStateOf(0) }
    val (state, reload) = rememberLoad(refreshToken) { DataRepo.home(force = refreshToken > 0) }
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        TopBar(
            title = "MineBBS",
            actions = {
                IconButton(onClick = { onOpenUrl("https://www.minebbs.com/search/") }) {
                    Icon(Icons.Filled.Search, contentDescription = "搜索")
                }
                RefreshAction { refreshToken++ }
            }
        )
        StateHost(state, onRetry = { refreshToken++ }) { data ->
            HomeList(data, onOpenUrl)
        }
    }
}

@Composable
private fun HomeList(data: HomeData, onOpenUrl: (String) -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 16.dp)
    ) {
        if (data.carousel.isNotEmpty()) {
            item(key = "carousel") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 2.dp)
                ) {
                    itemsIndexed(data.carousel, key = { i, c -> "$i|${c.image}" }) { _, c ->
                        AsyncImage(
                            model = c.image,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .width(272.dp)
                                .height(136.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable(enabled = c.link.isNotBlank()) { onOpenUrl(c.link) }
                        )
                    }
                }
            }
        }

        if (data.featured.isNotEmpty()) {
            item(key = "featured-title") { SectionTitle("精选内容") }
            item(key = "featured-row") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(data.featured, key = { i, f -> "$i|${f.link}|${f.title}" }) { _, f ->
                        FeaturedCard(f, onOpenUrl)
                    }
                }
            }
        }

        item(key = "cats-title") { SectionTitle("版块") }
        data.categories.forEach { cat ->
            item(key = cat.id) { CategoryCard(cat, onOpenUrl) }
        }

        if (data.latestThreads.isNotEmpty()) {
            item(key = "latest") { LatestCard(data.latestThreads, onOpenUrl) }
        }

        if (data.latestResources.isNotEmpty()) {
            item(key = "latest-resources") { LatestResourceCard(data.latestResources, onOpenUrl) }
        }

        if (data.latestReplies.isNotEmpty()) {
            item(key = "latest-replies") { LatestCard(data.latestReplies, onOpenUrl, title = "最新回复") }
        }
    }
}

@Composable
fun ForumTabScreen(onOpenUrl: (String) -> Unit) {
    var refreshToken by remember { mutableIntStateOf(0) }
    val (state, reload) = rememberLoad(refreshToken) { DataRepo.home(force = refreshToken > 0) }
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        TopBar(title = "论坛", actions = { RefreshAction { refreshToken++ } })
        StateHost(state, onRetry = { refreshToken++ }) { data ->
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                data.categories.forEach { cat ->
                    item(key = cat.id) { CategoryCard(cat, onOpenUrl) }
                }
            }
        }
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 6.dp)
    )
}

@Composable
private fun FeaturedCard(item: FeaturedItem, onOpenUrl: (String) -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Column(
        modifier = Modifier
            .width(252.dp)
            .background(MaterialTheme.colorScheme.surface, shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .clickable { onOpenUrl(item.link) }
            .padding(10.dp)
    ) {
        Text(
            text = item.title,
            fontSize = 14.sp,
            lineHeight = 19.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (item.excerpt.isNotBlank()) {
            Text(
                text = item.excerpt,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        val meta = listOfNotNull(
            item.author,
            item.date,
            item.replies?.let { "回复 $it" }
        ).joinToString(" · ")
        if (meta.isNotEmpty()) {
            Text(
                text = meta,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
    }
}

@Composable
private fun CategoryCard(cat: HomeCategory, onOpenUrl: (String) -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .background(MaterialTheme.colorScheme.surface, shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = cat.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!cat.description.isNullOrBlank()) {
                Text(
                    text = cat.description,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
        RowDivider()
        cat.nodes.forEachIndexed { i, node ->
            if (i > 0) RowDivider()
            NodeRow(node, onOpenUrl)
        }
    }
}

@Composable
private fun NodeRow(node: HomeNode, onOpenUrl: (String) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = node.url.isNotBlank()) { onOpenUrl(node.url) }
            .padding(horizontal = 12.dp, vertical = 9.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = node.title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (!node.stats.isNullOrBlank()) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = node.stats,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
        if (!node.description.isNullOrBlank()) {
            Text(
                text = node.description,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
        if (!node.latestTitle.isNullOrBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 5.dp)
            ) {
                if (!node.avatar.isNullOrBlank()) {
                    AsyncImage(
                        model = node.avatar,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = node.latestTitle,
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            val meta = listOfNotNull(node.latestAuthor, node.latestDate).joinToString(" · ")
            if (meta.isNotEmpty()) {
                Text(
                    text = meta,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                    maxLines = 1,
                    modifier = Modifier.padding(start = if (node.avatar.isNullOrBlank()) 0.dp else 22.dp)
                )
            }
        }
    }
}

@Composable
private fun LatestCard(threads: List<LatestThread>, onOpenUrl: (String) -> Unit, title: String = "最新主题") {
    val shape = RoundedCornerShape(8.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .background(MaterialTheme.colorScheme.surface, shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        RowDivider()
        threads.forEachIndexed { i, t ->
            if (i > 0) RowDivider()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenUrl(t.url) }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!t.prefix.isNullOrBlank()) {
                        PrefixTag(t.prefix)
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        text = t.title,
                        fontSize = 14.sp,
                        lineHeight = 19.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
                val meta = listOfNotNull(t.author, t.forum, t.date, t.replies?.let { "回复 $it" })
                    .joinToString(" · ")
                if (meta.isNotEmpty()) {
                    Text(
                        text = meta,
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 3.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun LatestResourceCard(items: List<LatestResource>, onOpenUrl: (String) -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .background(MaterialTheme.colorScheme.surface, shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = "最新资源",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        RowDivider()
        items.forEachIndexed { i, r ->
            if (i > 0) RowDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenUrl(r.url) }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.Top
            ) {
                AsyncImage(
                    model = r.icon,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                )
                Spacer(Modifier.width(9.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        r.labels.take(2).forEach { label ->
                            PriceTag(label)
                            Spacer(Modifier.width(5.dp))
                        }
                    }
                    Text(
                        text = r.title,
                        fontSize = 14.sp,
                        lineHeight = 19.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = if (r.labels.isEmpty()) 0.dp else 4.dp)
                    )
                    if (!r.blurb.isNullOrBlank()) {
                        Text(
                            text = r.blurb,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                    val meta = listOfNotNull(r.author, r.date?.let { "更新于 $it" })
                        .filter { it.isNotBlank() }.joinToString(" · ")
                    if (meta.isNotEmpty()) {
                        Text(
                            text = meta,
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 3.dp)
                        )
                    }
                }
            }
        }
    }
}
