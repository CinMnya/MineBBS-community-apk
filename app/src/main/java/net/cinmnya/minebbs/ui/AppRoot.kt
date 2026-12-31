package net.cinmnya.minebbs.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.cinmnya.minebbs.data.AccountManager
import net.cinmnya.minebbs.data.AuthGate
import net.cinmnya.minebbs.data.DataRepo
import net.cinmnya.minebbs.data.MineBbs

sealed interface Route {
    data class Forum(val url: String) : Route
    data class Thread(val url: String) : Route
    data class Resource(val url: String) : Route
    data class Web(val url: String, val title: String, val refreshOnExit: Boolean = false, val closeOnLogin: Boolean = false) : Route
    data class Login(val addMode: Boolean = false) : Route
    data class Search(val session: SearchSession = SearchSession()) : Route
    data class Reply(val threadUrl: String, val threadId: String) : Route
    data class NewThread(val forumUrl: String, val forumTitle: String) : Route
    data class Conversation(val url: String) : Route
    data class Member(val url: String) : Route
    data class SimplePage(val url: String, val title: String) : Route
    data object AccountDetails : Route
    data object AvatarEdit : Route
    data class NewConversation(val url: String, val to: String) : Route
    data class GenericForm(val url: String, val title: String) : Route
    data class ResourceCategory(val url: String, val title: String) : Route
    data object Accounts : Route
    data object ResourceChooser : Route
    data object Settings : Route
    data object About : Route
    data class ModeratorPanel(
        val url: String = "${MineBbs.BASE}/moderatorpanel/",
        val tabState: androidx.compose.runtime.MutableIntState = androidx.compose.runtime.mutableIntStateOf(0)
    ) : Route
    data class ApprovalQueue(val url: String = "${MineBbs.BASE}/approval-queue/") : Route
    data class ModeratorSubPage(val url: String, val title: String) : Route
    data class ModeratorUserSearch(val url: String = "${MineBbs.BASE}/moderatorpanel/user/search") : Route
}

private data class NavItem(val label: String, val icon: ImageVector)

private val NAV_ITEMS = listOf(
    NavItem("首页", Icons.Filled.Home),
    NavItem("论坛", Icons.AutoMirrored.Filled.List),
    NavItem("资源", Icons.Filled.ShoppingCart),
    NavItem("消息", Icons.Filled.Email),
    NavItem("我的", Icons.Filled.Person)
)

@Composable
fun AppRoot() {
    val stack = remember { mutableStateListOf<Route>() }
    var tab by rememberSaveable { mutableStateOf(0) }

    fun openUrl(raw: String) {
        val clean = raw.trim().substringBefore("#")
        if (clean.isEmpty() || !clean.startsWith("http")) return
        if (!clean.startsWith(MineBbs.BASE)) {
            stack.add(Route.Web(clean, "网页"))
            return
        }
        val rest = clean.removePrefix(MineBbs.BASE)
        if (rest.startsWith("/login")) {
            stack.add(Route.Login())
            return
        }
        if (Regex("""^/register/?(\?.*)?$""").matches(rest)) {
            stack.add(Route.GenericForm(clean, "注册"))
            return
        }
        if (Regex("""^/(?:lost-password|password-reset)/?(\?.*)?$""").matches(rest)) {
            stack.add(Route.GenericForm(clean, "找回密码"))
            return
        }
        if (Regex("""^/credits/payment-password(?:[/?#]|$)""").containsMatchIn(rest)) {
            stack.add(Route.GenericForm(clean, "设置支付密码"))
            return
        }
        if (Regex("""^/resources/add/?(\?.*)?$""").matches(rest) ||
            Regex("""^/resources/categories/add(?:[/?#]|$)""").containsMatchIn(rest)
        ) {
            stack.add(Route.ResourceChooser)
            return
        }
        if (Regex("""^/resources/categories/[^/?#]+/add(?:[/?#]|$)""").containsMatchIn(rest)) {
            stack.add(Route.GenericForm(clean, "发布资源"))
            return
        }
        if (rest.startsWith("/direct-messages/add") || rest.startsWith("/conversations/add")) {
            stack.add(Route.NewConversation(clean, ""))
            return
        }
        val resCat = Regex("""^/resources/categories/([^/?#]+)""").find(rest)
        if (resCat != null) {
            stack.add(Route.ResourceCategory(clean, "资源分类"))
            return
        }
        if (Regex("""^/account/account-details/?$""").matches(rest)) {
            stack.add(Route.AccountDetails)
            return
        }
        if (Regex("""^/account/email/?(\?.*)?$""").matches(rest)) {
            stack.add(Route.GenericForm(clean, "更改邮箱"))
            return
        }
        if (Regex("""^/account/avatar/?(\?.*)?$""").matches(rest)) {
            stack.add(Route.AvatarEdit)
            return
        }
        if (Regex("""^/moderatorpanel/?(\?.*)?$""").matches(rest)) {
            stack.add(Route.ModeratorPanel(clean))
            return
        }
        if (Regex("""^/approval-queue/?(\?.*)?$""").matches(rest)) {
            stack.add(Route.ApprovalQueue(clean))
            return
        }
        if (Regex("""^/moderatorpanel/user/search(?:[/?#]|$)""").containsMatchIn(rest)) {
            stack.add(Route.ModeratorUserSearch(clean))
            return
        }
        if (rest.startsWith("/moderatorpanel/") || rest.startsWith("/approval-queue/")) {
            stack.add(Route.ModeratorSubPage(clean, "版主工具"))
            return
        }
        if (Regex("""^/members/\d+/ban(?:[/?#]|$)""").containsMatchIn(rest)) {
            stack.add(Route.GenericForm(clean, "编辑封禁"))
            return
        }
        if (rest.startsWith("/spam-cleaner/")) {
            stack.add(Route.GenericForm(clean, "垃圾信息清理"))
            return
        }
        val threadMod = Regex("""^/threads/[^/?#]+/(edit|change-type|feature|delete|move|reply-bans|moderator-actions)(?:[/?#]|$)""").find(rest)
        if (threadMod != null) {
            val action = threadMod.groupValues[1]
            val title = when (action) {
                "edit" -> "编辑主题"
                "change-type" -> "更改主题类型"
                "feature" -> "推荐主题"
                "delete" -> "删除主题"
                "move" -> "移动主题"
                "reply-bans" -> "禁止回复"
                "moderator-actions" -> "版主操作"
                else -> "主题管理"
            }
            if (action == "moderator-actions") {
                stack.add(Route.ModeratorSubPage(clean, title))
            } else {
                stack.add(Route.GenericForm(clean, title))
            }
            return
        }
        val postMod = Regex("""^/posts/\d+/(edit|delete|warn|ip|undelete|approve|unapprove)(?:[/?#]|$)""").find(rest)
        if (postMod != null) {
            val action = postMod.groupValues[1]
            val title = when (action) {
                "edit" -> "编辑回复"
                "delete" -> "删除回复"
                "warn" -> "违规警告"
                "ip" -> "IP 信息"
                "undelete" -> "恢复回复"
                "approve" -> "批准回复"
                "unapprove" -> "取消批准"
                else -> "回复管理"
            }
            if (action == "ip") {
                stack.add(Route.ModeratorSubPage(clean, title))
            } else {
                stack.add(Route.GenericForm(clean, title))
            }
            return
        }
        val dm = Regex("""^/(?:direct-messages|conversations)/([^/?#]+)""").find(rest)
        if (dm != null) {
            val slug = dm.groupValues[1]
            if (slug != "add" && slug != "popup" && slug != "replies") {
                stack.add(Route.Conversation("${MineBbs.BASE}/direct-messages/$slug/"))
                return
            }
        }
        if (Regex("""^/members/[^/?#]+/?$""").matches(rest)) {
            stack.add(Route.Member(clean.trimEnd('/') + "/"))
            return
        }
        if (Regex("""^/members/[^/?#]+/(recent-content|about|trophies)/?$""").matches(rest) ||
            rest.startsWith("/award/") || rest.startsWith("/tool-shop/")
        ) {
            stack.add(Route.SimplePage(clean, "会员资料"))
            return
        }
        if (rest.startsWith("/resources/authors/")) {
            stack.add(Route.ResourceCategory(clean, "TA 的资源"))
            return
        }
        val thread = Regex("""^/threads/([^/?#]+)""").find(rest)
        if (thread != null) {
            stack.add(Route.Thread("${MineBbs.BASE}/threads/${thread.groupValues[1]}/"))
            return
        }
        val res = Regex("""^/resources/([^/?#]+)""").find(rest)
        if (res != null && res.groupValues[1] != "categories" && res.groupValues[1] != "authors") {
            stack.add(Route.Resource("${MineBbs.BASE}/resources/${res.groupValues[1]}/"))
            return
        }
        val forum = Regex("""^/forums/([^/?#]+)""").find(rest)
        if (forum != null) {
            stack.add(Route.Forum("${MineBbs.BASE}/forums/${forum.groupValues[1]}/"))
            return
        }
        val category = Regex("""^/categories/([^/?#]+)""").find(rest)
        if (category != null) {
            stack.add(Route.Forum("${MineBbs.BASE}/categories/${category.groupValues[1]}/"))
            return
        }
        if (Regex("""^/posts/\d+""").containsMatchIn(rest)) {
            stack.add(Route.Thread(clean))
            return
        }
        if (rest.startsWith("/search/member")) {
            stack.add(Route.SimplePage(clean, "TA 的主题"))
            return
        }
        if (Regex("""^/search/(\?.*)?$""").matches(rest)) {
            stack.add(Route.Search())
            return
        }
        stack.add(Route.Web(clean, "网页", refreshOnExit = rest.startsWith("/logout")))
    }

    fun refreshAll() {
        DataRepo.clear()
        AuthGate.finished.value += 1
    }

    val scope = rememberCoroutineScope()
    val gate = AuthGate.finished.value
    // 登录成功后把当前账号保存到本机账号列表，用于多账号切换
    LaunchedEffect(gate) {
        if (MineBbs.isLoggedIn()) {
            withContext(Dispatchers.IO) {
                runCatching { AccountManager.saveCurrentSession() }
            }
        }
    }

    BackHandler(enabled = stack.isNotEmpty()) {
        stack.removeAt(stack.lastIndex)
    }

    val loginReq = AuthGate.loginRequests.value
    LaunchedEffect(loginReq) {
        if (loginReq > 0 && stack.lastOrNull() !is Route.Login) {
            stack.add(Route.Login())
        }
    }

    if (AuthGate.visible.value) {
        ChallengeScreen(onPassed = { AuthGate.complete() })
        return
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        if (stack.isNotEmpty()) {
            val route = stack.last()
            val pop: () -> Unit = { stack.removeAt(stack.lastIndex) }
            when (route) {
                is Route.Forum -> ForumScreen(
                    url = route.url,
                    onBack = pop,
                    onOpenUrl = ::openUrl,
                    onComposeThread = { t -> stack.add(Route.NewThread(route.url, t)) }
                )
                is Route.Thread -> ThreadScreen(
                    url = route.url,
                    onBack = pop,
                    onOpenUrl = ::openUrl,
                    onReply = { id -> stack.add(Route.Reply(route.url, id)) },
                    onOpenWeb = { stack.add(Route.Web(it, "帖子")) }
                )
                is Route.Conversation -> ConversationScreen(
                    url = route.url,
                    onBack = pop,
                    onOpenUrl = ::openUrl,
                    onOpenWeb = { stack.add(Route.Web(route.url, "私信")) }
                )
                is Route.Member -> MemberScreen(
                    url = route.url,
                    onBack = pop,
                    onOpenUrl = ::openUrl,
                    onOpenWeb = { stack.add(Route.Web(route.url, "会员资料")) },
                    onMessage = { msgUrl, name -> stack.add(Route.NewConversation(msgUrl, name)) }
                )
                is Route.NewConversation -> {
                    val webUrl = route.url.ifBlank { "${MineBbs.BASE}/direct-messages/add" }
                    NewConversationScreen(
                        url = webUrl,
                        toName = route.to,
                        onBack = pop,
                        onOpenWeb = { stack.add(Route.Web(webUrl, "发送私信")) },
                        onDone = { next ->
                            pop()
                            AuthGate.finished.value += 1
                            if (next.isNotBlank()) stack.add(Route.Conversation(next))
                        }
                    )
                }
                is Route.GenericForm -> GenericFormScreen(
                    url = route.url,
                    fallbackTitle = route.title,
                    onBack = pop,
                    onOpenWeb = { stack.add(Route.Web(route.url, route.title)) },
                    onOpenNext = { next ->
                        pop()
                        openUrl(next)
                    }
                )
                is Route.ResourceChooser -> ResourceChooserScreen(
                    url = "${MineBbs.BASE}/resources/add/",
                    onBack = pop,
                    onOpenUrl = ::openUrl,
                    onOpenWeb = { url, title -> stack.add(Route.Web(url, title)) }
                )
                is Route.Settings -> SettingsScreen(onBack = pop)
                is Route.About -> AboutScreen(onBack = pop)
                is Route.ResourceCategory -> ResourceCategoryScreen(
                    url = route.url,
                    fallbackTitle = route.title,
                    onBack = pop,
                    onOpenUrl = ::openUrl,
                    onOpenWeb = { url, title -> stack.add(Route.Web(url, title)) }
                )
                is Route.SimplePage -> SimplePageScreen(
                    url = route.url,
                    fallbackTitle = route.title,
                    onBack = pop,
                    onOpenUrl = ::openUrl,
                    onOpenWeb = { stack.add(Route.Web(route.url, route.title)) }
                )
                is Route.AccountDetails -> AccountDetailsScreen(
                    onBack = pop,
                    onOpenUrl = ::openUrl,
                    onOpenWeb = { stack.add(Route.Web("${MineBbs.BASE}/account/", "账户设置")) }
                )
                is Route.AvatarEdit -> AvatarEditScreen(
                    onBack = pop,
                    onDone = {
                        pop()
                        AuthGate.finished.value += 1
                    },
                    onOpenWeb = { stack.add(Route.Web("${MineBbs.BASE}/account/avatar", "修改头像")) }
                )
                is Route.ModeratorPanel -> ModeratorPanelScreen(
                    url = route.url,
                    tabState = route.tabState,
                    onBack = pop,
                    onOpenUrl = ::openUrl,
                    onOpenWeb = { url, title -> stack.add(Route.Web(url, title)) }
                )
                is Route.ApprovalQueue -> ApprovalQueueScreen(
                    url = route.url,
                    onBack = pop,
                    onOpenUrl = ::openUrl,
                    onOpenWeb = { url, title -> stack.add(Route.Web(url, title)) }
                )
                is Route.ModeratorSubPage -> ModeratorSubPageScreen(
                    url = route.url,
                    fallbackTitle = route.title,
                    onBack = pop,
                    onOpenUrl = ::openUrl,
                    onOpenWeb = { url, title -> stack.add(Route.Web(url, title)) }
                )
                is Route.ModeratorUserSearch -> ModeratorUserSearchScreen(
                    url = route.url,
                    onBack = pop,
                    onOpenUrl = ::openUrl,
                    onOpenWeb = { url, title -> stack.add(Route.Web(url, title)) }
                )
                is Route.Resource -> ResourceScreen(
                    url = route.url,
                    onBack = pop,
                    onOpenUrl = ::openUrl,
                    onOpenWeb = { url, title -> stack.add(Route.Web(url, title, refreshOnExit = false)) }
                )
                is Route.Web -> WebScreen(
                    url = route.url,
                    title = route.title,
                    closeOnLogin = route.closeOnLogin || route.url.contains("/login") || route.url.contains("/register"),
                    onLoggedIn = {
                        while (stack.isNotEmpty() && (
                                stack.last() is Route.Web || stack.last() is Route.Login || stack.last() is Route.Accounts
                                )
                        ) {
                            stack.removeAt(stack.lastIndex)
                        }
                        refreshAll()
                    },
                    onBack = {
                        pop()
                        if (route.refreshOnExit) refreshAll()
                    }
                )
                is Route.Accounts -> AccountsScreen(
                    onBack = pop,
                    onAddAccount = {
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                runCatching { AccountManager.saveCurrentSession() }
                            }
                            AccountManager.clearForNewAccount()
                            AuthGate.finished.value += 1
                            stack.add(Route.Login(addMode = true))
                        }
                    },
                    onSwitched = {
                        pop()
                        refreshAll()
                    }
                )
                is Route.Login -> LoginScreen(
                    onBack = {
                        pop()
                        if (route.addMode && !MineBbs.isLoggedIn()) {
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    runCatching { AccountManager.restoreCurrent() }
                                }
                                refreshAll()
                            }
                        }
                    },
                    onDone = {
                        pop()
                        if (route.addMode) {
                            while (stack.isNotEmpty() && stack.last() is Route.Accounts) {
                                stack.removeAt(stack.lastIndex)
                            }
                        }
                        refreshAll()
                    },
                    onOpenWeb = { url, title ->
                        val close = url.contains("/login") || url.contains("/register") ||
                            url.contains("oauth", ignoreCase = true) || url.contains("/connected-accounts")
                        stack.add(Route.Web(url, title, refreshOnExit = false, closeOnLogin = close))
                    },
                    onOpenForm = { url, title -> stack.add(Route.GenericForm(url, title)) }
                )
                is Route.Search -> SearchScreen(
                    session = route.session,
                    onBack = pop,
                    onOpenUrl = ::openUrl,
                    onOpenWeb = { url, title -> stack.add(Route.Web(url, title, refreshOnExit = false)) }
                )
                is Route.Reply -> {
                    val replyPage = if (route.threadId.isNotBlank()) {
                        "${MineBbs.BASE}/threads/${route.threadId}/reply"
                    } else {
                        route.threadUrl
                    }
                    ReplyScreen(
                        threadUrl = route.threadUrl,
                        threadId = route.threadId,
                        onBack = pop,
                        onDone = {
                            pop()
                            AuthGate.finished.value += 1
                        },
                        onOpenWeb = { stack.add(Route.Web(replyPage, "回复", refreshOnExit = false)) }
                    )
                }
                is Route.NewThread -> NewThreadScreen(
                    forumUrl = route.forumUrl,
                    forumTitle = route.forumTitle,
                    onBack = pop,
                    onDone = { newUrl ->
                        pop()
                        AuthGate.finished.value += 1
                        stack.add(Route.Thread(newUrl))
                    },
                    onOpenWeb = {
                        stack.add(
                            Route.Web(
                                route.forumUrl.trimEnd('/') + "/post-thread",
                                "发帖",
                                refreshOnExit = false
                            )
                        )
                    },
                    onOpenUrl = ::openUrl
                )
            }
        } else {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                            .navigationBarsPadding()
                    ) {
                        RowDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceAround
                        ) {
                            NAV_ITEMS.forEachIndexed { i, item ->
                                val selected = tab == i
                                val tint = if (selected) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { tab = i }
                                        .padding(vertical = 5.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        item.icon,
                                        contentDescription = item.label,
                                        tint = tint,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Text(
                                        text = item.label,
                                        fontSize = 10.sp,
                                        lineHeight = 12.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = tint,
                                        modifier = Modifier.padding(top = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            ) { padding ->
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(padding)
                ) {
                    when (tab) {
                        0 -> HomeScreen(
                            onOpenUrl = ::openUrl,
                            onLogin = { stack.add(Route.Login()) },
                            onCompose = { url, title -> stack.add(Route.NewThread(url, title)) },
                            onOpenMe = { tab = 4 }
                        )
                        1 -> ForumTabScreen(::openUrl)
                        2 -> ResourcesTabScreen(
                            onOpenUrl = ::openUrl,
                            onOpenWeb = { url, title -> stack.add(Route.Web(url, title)) }
                        )
                        3 -> MessagesTabScreen(
                            onOpenUrl = ::openUrl,
                            onLogin = { stack.add(Route.Login()) }
                        )
                        else -> MeTabScreen(
                            onOpenUrl = ::openUrl,
                            onLogin = { stack.add(Route.Login()) },
                            onLoggedOut = { refreshAll() },
                            onAccounts = { stack.add(Route.Accounts) },
                            onSettings = { stack.add(Route.Settings) },
                            onAbout = { stack.add(Route.About) }
                        )
                    }
                }
            }
        }
    }
}
