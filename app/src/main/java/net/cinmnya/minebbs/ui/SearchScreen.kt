package net.cinmnya.minebbs.ui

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import net.cinmnya.minebbs.data.AuthGate
import net.cinmnya.minebbs.data.ChallengeRequired
import net.cinmnya.minebbs.data.DataRepo
import net.cinmnya.minebbs.data.HttpError
import net.cinmnya.minebbs.data.MineBbs
import net.cinmnya.minebbs.data.SearchItem
import net.cinmnya.minebbs.data.SearchOutcome

private val SEARCH_TYPES = listOf("" to "全部", "post" to "主题", "resource" to "资源")

sealed interface SearchState {
    data object Idle : SearchState
    data object Loading : SearchState
    data class Done(val outcome: SearchOutcome) : SearchState
    data class Failed(val message: String, val webUrl: String) : SearchState
}

/** 保存在导航栈里的搜索会话，点进结果再返回时保留关键词、结果列表和滚动位置。 */
class SearchSession {
    var input by mutableStateOf("")
    var query by mutableStateOf("")
    var segment by mutableIntStateOf(0)
    var tick by mutableIntStateOf(0)
    var state by mutableStateOf<SearchState>(SearchState.Idle)
    var scrollIndex by mutableIntStateOf(0)
    var scrollOffset by mutableIntStateOf(0)
    var lastLoadedKey: Triple<String, Int, Int>? = null
    var lastGate: Int = -1
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    session: SearchSession = remember { SearchSession() },
    onBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenWeb: (String, String) -> Unit
) {
    val gate = AuthGate.finished.value
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    fun submit(explicitQuery: String? = null) {
        val q = (explicitQuery ?: session.input).trim()
        if (q.isEmpty()) return
        session.input = q
        AppSettings.addSearchHistory(q)
        keyboard?.hide()
        session.scrollIndex = 0
        session.scrollOffset = 0
        if (q == session.query) session.tick++ else session.query = q
    }

    LaunchedEffect(session.query, session.segment, session.tick, gate) {
        if (session.query.isBlank()) {
            session.state = SearchState.Idle
            session.lastLoadedKey = null
            return@LaunchedEffect
        }
        val key = Triple(session.query, session.segment, session.tick)
        if (session.state is SearchState.Done && session.lastLoadedKey == key && session.lastGate == gate) {
            return@LaunchedEffect
        }
        session.state = SearchState.Loading
        session.state = try {
            val r = DataRepo.search(session.query, SEARCH_TYPES[session.segment].first)
            if (r.ok) {
                session.lastLoadedKey = key
                session.lastGate = gate
                SearchState.Done(r)
            } else {
                SearchState.Failed(r.message ?: "搜索失败", r.resultUrl ?: "${MineBbs.BASE}/search/")
            }
        } catch (e: ChallengeRequired) {
            AuthGate.open(e.url)
            SearchState.Failed("需要完成安全验证", "${MineBbs.BASE}/search/")
        } catch (e: HttpError) {
            SearchState.Failed("服务器返回 HTTP ${e.code}", "${MineBbs.BASE}/search/")
        } catch (e: Exception) {
            SearchState.Failed(friendlyError(e), "${MineBbs.BASE}/search/")
        }
    }

    LaunchedEffect(Unit) {
        if (session.query.isBlank()) {
            delay(180)
            runCatching {
                focus.requestFocus()
                keyboard?.show()
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .statusBarsPadding()
                .padding(horizontal = 2.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
            }
            OutlinedTextField(
                value = session.input,
                onValueChange = {
                    session.input = it
                    if (it.isBlank()) {
                        session.query = ""
                        session.state = SearchState.Idle
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focus),
                placeholder = { Text("搜索主题、资源…", fontSize = 14.sp) },
                singleLine = true,
                textStyle = TextStyle(fontSize = 15.sp),
                trailingIcon = if (session.input.isNotEmpty()) {
                    {
                        IconButton(onClick = {
                            session.input = ""
                            session.query = ""
                            session.state = SearchState.Idle
                            runCatching {
                                focus.requestFocus()
                                keyboard?.show()
                            }
                        }) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = "清空",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                } else null,
                keyboardOptions = KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit() }),
                shape = RoundedCornerShape(24.dp)
            )
            IconButton(onClick = { submit() }) {
                Icon(Icons.Filled.Search, contentDescription = "搜索")
            }
        }
        SegmentedTabs(
            tabs = SEARCH_TYPES.map { it.second },
            selectedIndex = session.segment,
            onSelect = { i ->
                if (session.segment != i) {
                    session.scrollIndex = 0
                    session.scrollOffset = 0
                    session.segment = i
                }
            }
        )
        when (val s = session.state) {
            SearchState.Idle -> {
                val history = AppSettings.searchHistory
                if (history.isEmpty()) {
                    EmptyStateView(
                        title = "搜索 MineBBS",
                        subtitle = "输入关键词，查找帖子、服务端插件与游戏模组"
                    )
                } else {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "搜索历史",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = { AppSettings.clearSearchHistory() },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                Text("清空", fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            history.forEach { term ->
                                val chipShape = RoundedCornerShape(50)
                                Row(
                                    modifier = Modifier
                                        .clip(chipShape)
                                        .background(MaterialTheme.colorScheme.surface, chipShape)
                                        .border(0.6.dp, MaterialTheme.colorScheme.outlineVariant, chipShape)
                                        .clickable { submit(term) }
                                        .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = term,
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "删除历史",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clickable { AppSettings.removeSearchHistory(term) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
            SearchState.Loading -> ListCardSkeleton(5)
            is SearchState.Failed -> EmptyStateView(
                title = "搜索失败",
                subtitle = s.message,
                actionText = "重试",
                onAction = { session.tick++ },
                secondaryActionText = "用网页搜索",
                onSecondaryAction = { onOpenWeb(s.webUrl, "搜索") },
                isError = true
            )
            is SearchState.Done -> SearchResultList(s.outcome, session, onOpenUrl, onOpenWeb)
        }
    }
}

@Composable
private fun SearchResultList(
    outcome: SearchOutcome,
    session: SearchSession,
    onOpenUrl: (String) -> Unit,
    onOpenWeb: (String, String) -> Unit
) {
    if (outcome.items.isEmpty()) {
        EmptyStateView(
            title = "未找到相关内容",
            subtitle = "可以换个关键词试试，或切换到「全部」重新搜索",
            actionText = "用网页查看",
            onAction = {
                onOpenWeb(outcome.resultUrl ?: "${MineBbs.BASE}/search/", "搜索结果")
            }
        )
        return
    }
    val listState: LazyListState = rememberLazyListState(
        initialFirstVisibleItemIndex = session.scrollIndex,
        initialFirstVisibleItemScrollOffset = session.scrollOffset
    )
    DisposableEffect(listState) {
        onDispose {
            session.scrollIndex = listState.firstVisibleItemIndex
            session.scrollOffset = listState.firstVisibleItemScrollOffset
        }
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 16.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "找到 ${outcome.items.size} 条结果",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                if (!outcome.resultUrl.isNullOrBlank()) {
                    Text(
                        text = "网页查看",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable {
                            onOpenWeb(outcome.resultUrl, "搜索结果")
                        }
                    )
                }
            }
        }
        itemsIndexed(outcome.items, key = { i, item -> "$i|${item.url}|${item.title}" }) { _, item ->
            SearchRow(item) { onOpenUrl(item.url) }
            RowDivider()
        }
    }
}

@Composable
private fun SearchRow(item: SearchItem, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp)
    ) {
        Text(
            text = item.title,
            fontSize = 15.5.sp,
            lineHeight = 21.sp,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (!item.snippet.isNullOrBlank()) {
            Text(
                text = item.snippet,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        val meta = listOfNotNull(item.author, item.date).joinToString(" · ")
        if (meta.isNotEmpty()) {
            Text(
                text = meta,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                modifier = Modifier.padding(top = 5.dp)
            )
        }
    }
}
