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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

    fun submit() {
        val q = session.input.trim()
        if (q.isEmpty()) return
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
            SearchState.Failed(e.message?.takeIf { it.isNotBlank() } ?: "搜索失败", "${MineBbs.BASE}/search/")
        }
    }

    LaunchedEffect(Unit) {
        if (session.query.isBlank()) {
            runCatching { focus.requestFocus() }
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
                onValueChange = { session.input = it },
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focus),
                placeholder = { Text("搜索主题、资源…", fontSize = 14.sp) },
                singleLine = true,
                textStyle = TextStyle(fontSize = 15.sp),
                keyboardOptions = KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit() }),
                shape = RoundedCornerShape(24.dp)
            )
            IconButton(onClick = { submit() }) {
                Icon(Icons.Filled.Search, contentDescription = "搜索")
            }
        }
        TabRow(
            selectedTabIndex = session.segment,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            SEARCH_TYPES.forEachIndexed { i, (_, label) ->
                Tab(
                    selected = session.segment == i,
                    onClick = {
                        if (session.segment != i) {
                            session.scrollIndex = 0
                            session.scrollOffset = 0
                            session.segment = i
                        }
                    },
                    text = { Text(label) }
                )
            }
        }
        when (val s = session.state) {
            SearchState.Idle -> SearchHint("输入关键词，搜索 MineBBS 的主题和资源")
            SearchState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            is SearchState.Failed -> Column(
                Modifier
                    .fillMaxWidth()
                    .padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = s.message,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { session.tick++ }) { Text("重试") }
                    OutlinedButton(onClick = { onOpenWeb(s.webUrl, "搜索") }) { Text("用网页搜索") }
                }
            }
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
        Column(
            Modifier
                .fillMaxWidth()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "没有找到相关内容，或搜索结果页结构与预期不同。",
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = {
                onOpenWeb(outcome.resultUrl ?: "${MineBbs.BASE}/search/", "搜索结果")
            }) { Text("在网页中查看结果") }
        }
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

@Composable
private fun SearchHint(text: String) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 13.5.sp,
            lineHeight = 20.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}
