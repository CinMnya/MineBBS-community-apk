package net.cinmnya.minebbs.ui

import android.widget.Toast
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.cinmnya.minebbs.data.AuthGate
import net.cinmnya.minebbs.data.CarouselItem
import net.cinmnya.minebbs.data.ChallengeRequired
import net.cinmnya.minebbs.data.DailySign
import net.cinmnya.minebbs.data.DataRepo
import net.cinmnya.minebbs.data.FeaturedItem
import net.cinmnya.minebbs.data.HomeCategory
import net.cinmnya.minebbs.data.HomeData
import net.cinmnya.minebbs.data.HomeNode
import net.cinmnya.minebbs.data.LatestResource
import net.cinmnya.minebbs.data.LatestThread
import net.cinmnya.minebbs.data.MineBbs

@Composable
fun HomeScreen(
    onOpenUrl: (String) -> Unit,
    onLogin: () -> Unit = {},
    onCompose: (String, String) -> Unit = { _, _ -> },
    onOpenMe: () -> Unit = {},
    reselectTick: Int = 0
) {
    var signing by remember { mutableStateOf(false) }
    var signError by remember { mutableStateOf<String?>(null) }
    var showPicker by remember { mutableStateOf(false) }
    val load = rememberRefreshableLoad(initial = DataRepo.cachedHome()) {
        DataRepo.home(force = true)
    }
    val state = load.state
    val listState = rememberLazyListState()
    LaunchedEffect(reselectTick) {
        if (reselectTick > 0) {
            listState.animateScrollToItem(0)
        }
    }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val gate = AuthGate.finished.value
    val loggedIn = remember(gate) { MineBbs.isLoggedIn() }
    val cachedAvatar = remember(gate) { if (loggedIn) DataRepo.cachedAccount()?.avatar else null }
    val accountState = if (loggedIn) {
        rememberLoad("home-avatar", gate, initial = DataRepo.cachedAccount()) { DataRepo.account(force = true) }.first
    } else null
    val avatarUrl = (accountState as? LoadState.Ok)?.value?.avatar ?: cachedAvatar
    val homeData = (state as? LoadState.Ok)?.value

    fun doSign(sign: DailySign) {
        if (signing || sign.signed) return
        val form = sign.form
        if (form == null) {
            if (!loggedIn) onLogin() else signError = "当前页面没有可用的签到表单，可以稍后刷新再试"
            return
        }
        signing = true
        signError = null
        scope.launch {
            try {
                val r = DataRepo.sign(form)
                if (r.ok) {
                    Toast.makeText(context, r.message ?: "签到成功", Toast.LENGTH_SHORT).show()
                    load.refresh()
                } else {
                    signError = r.message ?: "签到失败"
                }
            } catch (e: ChallengeRequired) {
                AuthGate.open(e.url)
                signError = "需要完成安全验证"
            } catch (e: Exception) {
                signError = e.message?.takeIf { it.isNotBlank() } ?: "签到失败"
            } finally {
                signing = false
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // 小黑盒风格顶部栏：品牌标识 + 胶囊搜索框 + 圆形发帖按钮
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!avatarUrl.isNullOrBlank()) {
                AsyncImage(
                    model = avatarUrl,
                    contentDescription = "个人中心",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .border(1.5.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { onOpenMe() }
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { onOpenMe() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.Person,
                        contentDescription = "个人中心",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { onOpenUrl("https://www.minebbs.com/search/") }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Filled.Search,
                    contentDescription = "搜索",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "搜索帖子、插件、模组…",
                    fontSize = 13.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .clickable { if (!loggedIn) onLogin() else showPicker = true },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.Add,
                    contentDescription = "发帖",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        RowDivider()
        StateHost(
            state = state,
            onRetry = { load.refresh() },
            loadingContent = { HomeSkeleton() }
        ) { data ->
            AppPullToRefreshBox(
                isRefreshing = load.isRefreshing,
                onRefresh = { load.refresh() },
                modifier = Modifier.fillMaxSize()
            ) {
                HomeList(
                    data = data,
                    listState = listState,
                    onOpenUrl = onOpenUrl,
                    loggedIn = loggedIn,
                    signing = signing,
                    signError = signError,
                    onSign = { doSign(it) },
                    onLogin = onLogin,
                    onRetrySign = { load.refresh() }
                )
            }
        }
    }

    if (showPicker && homeData != null) {
        val nodes = homeData.categories.flatMap { c ->
            c.nodes.filter { !it.isCategory && it.url.contains("/forums/") }.map { c.title to it }
        }.distinctBy { it.second.url }
        AppDialog(
            onDismissRequest = { showPicker = false },
            title = "选择版块发帖",
            actions = listOf(
                DialogAction("取消", DialogBtnStyle.Secondary) { showPicker = false }
            )
        ) {
            LazyColumn(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 400.dp)
            ) {
                var lastCat: String? = null
                nodes.forEach { (cat, node) ->
                    if (cat != lastCat) {
                        lastCat = cat
                        item(key = "h-$cat") {
                            Text(
                                text = cat,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                            )
                        }
                    }
                    item(key = "n-${node.url}") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    showPicker = false
                                    onCompose(node.url, node.title)
                                }
                                .padding(horizontal = 4.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            NodeIcon(node.title, 30)
                            Spacer(Modifier.width(10.dp))
                            Text(node.title, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeList(
    data: HomeData,
    listState: LazyListState,
    onOpenUrl: (String) -> Unit,
    loggedIn: Boolean,
    signing: Boolean,
    signError: String?,
    onSign: (DailySign) -> Unit,
    onLogin: () -> Unit,
    onRetrySign: () -> Unit
) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 16.dp)
    ) {
        data.sign?.takeIf { !it.signed }?.let { sign ->
            item(key = "sign") {
                SignCard(
                    sign = sign,
                    loggedIn = loggedIn,
                    signing = signing,
                    error = signError,
                    onSign = { onSign(sign) },
                    onLogin = onLogin,
                    onRetry = onRetrySign
                )
            }
        }

        if (data.carousel.isNotEmpty()) {
            item(key = "carousel") {
                HomeCarousel(data.carousel, data.carouselApplyUrl, onOpenUrl)
            }
        }

        if (data.featured.isNotEmpty()) {
            item(key = "featured-title") {
                SectionTitle(
                    text = "精选内容",
                    actionText = if (data.featuredUrl != null) "查看全部" else null,
                    onAction = data.featuredUrl?.let { url -> { onOpenUrl(url) } }
                )
            }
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

/** 首页「每日签到」卡片：显示今日状态、签到次数、本月奖励，并可直接签到。 */
@Composable
private fun SignCard(
    sign: DailySign,
    loggedIn: Boolean,
    signing: Boolean,
    error: String?,
    onSign: () -> Unit,
    onLogin: () -> Unit,
    onRetry: () -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    val bg = if (sign.signed) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .clip(shape)
            .background(bg, shape)
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.14f), shape)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "每日签到",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val status = when {
                    sign.signed -> sign.message?.takeIf { it.contains("签到") } ?: "今日已签到"
                    !loggedIn -> "登录后即可签到领取金粒"
                    sign.form == null -> sign.message?.takeIf { it.isNotBlank() } ?: "当前没有可用的签到表单"
                    else -> "签到可领取金粒奖励"
                }
                Text(
                    text = status,
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            when {
                sign.signed -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "✓ 已签到",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                !loggedIn -> Button(onClick = onLogin) { Text("去登录") }
                sign.form != null -> Button(onClick = onSign, enabled = !signing) {
                    if (signing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Text("立即签到")
                    }
                }
                else -> OutlinedButton(onClick = onRetry) { Text("刷新") }
            }
        }
        val meta = buildList {
            sign.todayCount?.let { add("今日已有 $it 人签到") }
            sign.signDays?.let { add("已签到 $it 次") }
            sign.monthReward?.let { add("本月奖励 $it") }
        }
        if (meta.isNotEmpty()) {
            Text(
                text = meta.joinToString(" · "),
                fontSize = 11.5.sp,
                lineHeight = 17.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
        if (error != null) {
            Text(
                text = error,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

/** 首页轮播图：支持左右滑动和自动播放，底部显示页码圆点，右上角是站点的「申请轮播图」入口。 */
@Composable
private fun HomeCarousel(items: List<CarouselItem>, applyUrl: String?, onOpenUrl: (String) -> Unit) {
    val state = rememberPagerState(pageCount = { items.size })
    if (items.size > 1) {
        LaunchedEffect(items.size) {
            while (true) {
                delay(4500)
                val next = (state.currentPage + 1) % items.size
                runCatching { state.animateScrollToPage(next) }
            }
        }
    }
    Column(Modifier.padding(top = 12.dp, bottom = 4.dp)) {
        Box(Modifier.fillMaxWidth()) {
            HorizontalPager(
                state = state,
                contentPadding = PaddingValues(horizontal = 14.dp),
                pageSpacing = 10.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(178.dp)
            ) { page ->
                val item = items[page]
                AsyncImage(
                    model = item.image,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable(enabled = item.link.isNotBlank()) { onOpenUrl(item.link) }
                )
            }
            if (!applyUrl.isNullOrBlank()) {
                Text(
                    text = "申请轮播图",
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 8.dp, end = 20.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.88f))
                        .clickable { onOpenUrl(applyUrl) }
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                )
            }
        }
        if (items.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.indices.forEach { i ->
                    val active = i == state.currentPage
                    Box(
                        Modifier
                            .padding(horizontal = 3.dp)
                            .height(3.5.dp)
                            .width(if (active) 20.dp else 8.dp)
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (active) MaterialTheme.colorScheme.onBackground
                                else MaterialTheme.colorScheme.outline
                            )
                    )
                }
            }
        }
    }
}

@Composable
fun ForumTabScreen(
    onOpenUrl: (String) -> Unit,
    reselectTick: Int = 0
) {
    val load = rememberRefreshableLoad(initial = DataRepo.cachedHome()) {
        DataRepo.home(force = true)
    }
    val listState = rememberLazyListState()
    LaunchedEffect(reselectTick) {
        if (reselectTick > 0) {
            listState.animateScrollToItem(0)
        }
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        TopBar(title = "论坛")
        StateHost(
            state = load.state,
            onRetry = { load.refresh() },
            loadingContent = { ListCardSkeleton(5) }
        ) { data ->
            AppPullToRefreshBox(
                isRefreshing = load.isRefreshing,
                onRefresh = { load.refresh() },
                modifier = Modifier.fillMaxSize()
            ) {
                LazyColumn(
                    state = listState,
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
}

@Composable
fun SectionTitle(
    text: String,
    actionText: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 8.dp, top = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .width(3.5.dp)
                .height(15.dp)
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.primary)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f)
        )
        if (actionText != null && onAction != null) {
            TextButton(onClick = onAction, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                Text(actionText, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun FeaturedCard(item: FeaturedItem, onOpenUrl: (String) -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .width(264.dp)
            .height(128.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface, shape)
            .border(0.8.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .clickable { onOpenUrl(item.link) }
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            if (!item.icon.isNullOrBlank()) {
                AsyncImage(
                    model = item.icon,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = item.title,
                fontSize = 14.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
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
        Spacer(Modifier.weight(1f))
        val meta = listOfNotNull(
            item.author,
            item.date,
            item.rating?.let { "★ $it" },
            item.replies?.let { "回复 $it" }
        ).joinToString(" · ")
        if (meta.isNotEmpty()) {
            Text(
                text = meta,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CategoryCard(cat: HomeCategory, onOpenUrl: (String) -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface, shape)
            .border(0.8.dp, MaterialTheme.colorScheme.outlineVariant, shape)
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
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
        RowDivider(horizontalPadding = 14.dp)
        cat.nodes.forEachIndexed { i, node ->
            if (i > 0) RowDivider(horizontalPadding = 14.dp)
            NodeRow(node, onOpenUrl)
        }
    }
}

/** 版块图标：用版块名第一个字做成方形图标，不再用 emoji。 */
@Composable
internal fun NodeIcon(title: String, size: Int) {
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = title.trim().take(1).ifEmpty { "版" },
            fontSize = (size * 0.44f).sp,
            lineHeight = (size * 0.56f).sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
    }
}

@Composable
fun NodeRow(node: HomeNode, onOpenUrl: (String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = node.url.isNotBlank()) { onOpenUrl(node.url) }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top
    ) {
        NodeIcon(node.title, 38)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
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
                                .clip(RoundedCornerShape(4.dp))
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
}

@Composable
private fun LatestCard(threads: List<LatestThread>, onOpenUrl: (String) -> Unit, title: String = "最新主题") {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface, shape)
            .border(0.8.dp, MaterialTheme.colorScheme.outlineVariant, shape)
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        RowDivider(horizontalPadding = 14.dp)
        threads.forEachIndexed { i, t ->
            if (i > 0) RowDivider(horizontalPadding = 14.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenUrl(t.url) }
                    .padding(horizontal = 14.dp, vertical = 10.dp)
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
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface, shape)
            .border(0.8.dp, MaterialTheme.colorScheme.outlineVariant, shape)
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(
                text = "最新资源",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        RowDivider(horizontalPadding = 14.dp)
        items.forEachIndexed { i, r ->
            if (i > 0) RowDivider(horizontalPadding = 14.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenUrl(r.url) }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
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
