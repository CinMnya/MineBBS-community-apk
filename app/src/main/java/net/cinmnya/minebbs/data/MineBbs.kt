package net.cinmnya.minebbs.data

import android.content.Context
import android.net.Uri
import android.webkit.CookieManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/** 原始请求结果，样本采集和调试用。 */
data class RawPage(val code: Int, val body: String, val url: String)

/** 被 SafeLine 拦在验证页（468）或拿到的不是论坛页面。url 是原本要访问的地址，验证页通过后用它重试。 */
class ChallengeRequired(val url: String? = null) : IOException("需要完成安全验证")

/** 游客访问需要登录的页面。 */
class LoginRequired : IOException("登录后才能查看这个页面")

/** 本地还留着登录 Cookie，但服务端会话已经失效。 */
class SessionExpired : IOException("登录已过期，请重新登录")

class HttpError(val code: Int) : IOException("HTTP $code")

sealed interface LoginOutcome {
    data object Ok : LoginOutcome
    data class Failed(val message: String) : LoginOutcome
    data class NeedWeb(val message: String) : LoginOutcome
    data class TwoStep(val challenge: TwoStepChallenge) : LoginOutcome
}

object MineBbs {
    const val BASE = "https://www.minebbs.com"
    const val LOGIN = "$BASE/login/"

    @Volatile
    var userAgent: String =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .callTimeout(40, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val req = chain.request()
            val b = req.newBuilder()
            if (req.header("User-Agent") == null) {
                b.header("User-Agent", userAgent)
            }
            if (req.header("Cookie") == null && req.url.host.endsWith("minebbs.com")) {
                cookie()?.takeIf { it.isNotEmpty() }?.let { b.header("Cookie", it) }
            }
            chain.proceed(b.build())
        }
        // 把服务器下发的 Set-Cookie 写回 WebView 的 Cookie 存储，保证原生请求与内嵌网页登录态一致
        .addNetworkInterceptor { chain ->
            val resp = chain.proceed(chain.request())
            val url = resp.request.url
            if (url.host.endsWith("minebbs.com")) {
                val headers = resp.headers("Set-Cookie")
                if (headers.isNotEmpty()) {
                    val cm = CookieManager.getInstance()
                    headers.forEach { sc -> cm.setCookie(url.toString(), sc) }
                    cm.flush()
                }
            }
            resp
        }
        .build()

    fun cookie(): String? = CookieManager.getInstance().getCookie(BASE)

    fun hasCookie(): Boolean = !cookie().isNullOrEmpty()

    fun isLoggedIn(): Boolean = cookie()?.contains("xf_user=") == true

    /** 只清掉登录相关的 Cookie，保留站点的安全验证 Cookie。 */
    fun clearAuth() {
        val cm = CookieManager.getInstance()
        for (name in listOf("xf_user", "xf_session", "xf_csrf")) {
            cm.setCookie(BASE, "$name=; Max-Age=0; Path=/")
        }
        cm.flush()
        if (cookie()?.contains("xf_user=") == true) {
            cm.removeAllCookies(null)
            cm.flush()
        }
    }

    /** 退出登录：尽量按站点正常流程注销服务端会话，无论成功与否都清掉本地登录态。 */
    fun logout() {
        runCatching {
            val page = fetchRaw("$BASE/account/")
            val link = Regex("""href="(/logout/\?[^"]+)"""").find(page.body)?.groupValues?.get(1)
            if (!link.isNullOrBlank()) {
                fetchRaw(BASE + link.replace("&amp;", "&"))
            }
        }
        clearAuth()
    }


    /**
     * 原生登录：向站点 /login/login/ 提交账号密码，手动跟随重定向并同步 Cookie。
     * 如果遇到人机验证、两步验证或结构不符，返回 NeedWeb 由应用内网页兜底。
     */
    fun login(login: String, password: String, remember: Boolean, token: String): LoginOutcome {
        val noRedirect = client.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        var url = "$BASE/login/login/"
        var isPost = true
        var step = 0
        while (step < 6) {
            step++
            val builder = Request.Builder().url(url)
                .header("User-Agent", userAgent)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.6")
                .header("Referer", "$BASE/login/")
            cookie()?.takeIf { it.isNotEmpty() }?.let { builder.header("Cookie", it) }
            if (isPost) {
                val body = FormBody.Builder()
                    .add("login", login)
                    .add("password", password)
                    .add("remember", if (remember) "1" else "0")
                    .add("_xfToken", token)
                    .add("_xfRedirect", "$BASE/")
                    .build()
                builder.post(body)
            } else {
                builder.get()
            }

            var outcome: LoginOutcome? = null
            var nextUrl: String? = null
            noRedirect.newCall(builder.build()).execute().use { resp ->
                val code = resp.code
                val body = resp.body?.string().orEmpty()
                val location = resp.header("Location")
                when {
                    code == 468 -> throw ChallengeRequired()
                    code in 300..399 && location != null -> {
                        if (isLoggedIn()) {
                            outcome = LoginOutcome.Ok
                        } else {
                            val resolved = resp.request.url.resolve(location)?.toString()
                            if (resolved == null || !resolved.startsWith(BASE)) {
                                outcome = LoginOutcome.NeedWeb("登录跳转异常，请用应用内网页登录")
                            } else {
                                nextUrl = resolved
                            }
                        }
                    }
                    code >= 400 -> {
                        val err = ForumParser.loginError(body) ?: ForumParser.formError(body)
                        outcome = if (err != null) {
                            LoginOutcome.Failed(err)
                        } else {
                            LoginOutcome.Failed("服务器返回 HTTP $code")
                        }
                    }
                    else -> {
                        if (isLoggedIn()) {
                            outcome = LoginOutcome.Ok
                        } else {
                            val pageUrl = resp.request.url.toString()
                            val twoStep = ForumParser.parseTwoStep(body, pageUrl)
                            val error = ForumParser.loginError(body)
                            val form = ForumParser.parseLoginForm(body)
                            outcome = when {
                                twoStep != null -> LoginOutcome.TwoStep(twoStep)
                                error != null -> LoginOutcome.Failed(error)
                                isTwoStepUrl(pageUrl) ->
                                    LoginOutcome.NeedWeb("两步验证页面结构无法识别，请用应用内网页完成")
                                pageUrl.contains("/account/two-step") ||
                                    body.contains("data-template=\"account_two_step\"") ->
                                    LoginOutcome.NeedWeb("账号需要先设置两步验证，请用应用内网页完成")
                                body.contains("data-template=\"login\"") ->
                                    LoginOutcome.Failed("登录状态已失效，请重新输入账号密码")
                                form.hasCaptcha -> LoginOutcome.NeedWeb("站点登录需要人机验证，请用应用内网页完成")
                                else -> LoginOutcome.Failed("登录未成功，请检查账号或密码")
                            }
                        }
                    }
                }
            }
            outcome?.let { return it }
            url = nextUrl ?: return LoginOutcome.Failed("登录响应异常，请用应用内网页登录")
            isPost = false
        }
        return LoginOutcome.Failed("登录跳转次数过多，请用应用内网页登录")
    }

    private fun isTwoStepUrl(url: String): Boolean =
        url.contains("/login/two-step") || url.contains("/login/two_step")

    private fun twoStepProviderUrl(challenge: TwoStepChallenge, providerId: String): String {
        val link = challenge.providers.firstOrNull { it.id == providerId }?.link
        if (!link.isNullOrBlank()) return link
        val sb = StringBuilder(challenge.action.ifBlank { "$BASE/login/two-step" })
        sb.append(if (sb.contains("?")) "&" else "?")
        sb.append("provider=").append(java.net.URLEncoder.encode(providerId, "UTF-8"))
        challenge.hidden["remember"]?.let {
            sb.append("&remember=").append(java.net.URLEncoder.encode(it, "UTF-8"))
        }
        challenge.hidden["_xfRedirect"]?.let {
            sb.append("&_xfRedirect=").append(java.net.URLEncoder.encode(it, "UTF-8"))
        }
        return sb.toString()
    }

    /**
     * 切换两步验证方式，或重新进入当前方式（邮箱验证码可用于重发）。
     * XenForo 的方式切换就是 GET 带 provider 参数的同一页面。
     */
    fun twoStepOpen(challenge: TwoStepChallenge, providerId: String): LoginOutcome {
        val target = twoStepProviderUrl(challenge, providerId)
        val page = fetchRaw(target)
        if (page.code == 468) throw ChallengeRequired(target)
        if (isLoggedIn()) return LoginOutcome.Ok
        val parsed = ForumParser.parseTwoStep(page.body, page.url)
        if (parsed != null) return LoginOutcome.TwoStep(parsed)
        val msg = ForumParser.loginError(page.body) ?: ForumParser.formError(page.body)
        if (msg != null) return LoginOutcome.Failed(msg)
        if (page.url.contains("/login") && !isTwoStepUrl(page.url)) {
            return LoginOutcome.Failed("验证已过期，请重新输入账号密码登录")
        }
        return LoginOutcome.NeedWeb("这个验证方式需要在应用内网页中完成")
    }

    /**
     * 提交两步验证码。成功时会拿到 xf_user Cookie 并返回 Ok；
     * 验证码错误或账号被临时锁定会返回 TwoStep（带 error），留在当前页面重试；
     * 通行密钥等原生做不了的方式返回 NeedWeb。
     */
    fun twoStepVerify(
        challenge: TwoStepChallenge,
        values: Map<String, String>,
        trust: Boolean
    ): LoginOutcome {
        if (challenge.requiresWeb) {
            return LoginOutcome.NeedWeb(challenge.webReason ?: "当前验证方式需要在应用内网页中完成")
        }
        val fields = mutableListOf<Pair<String, String>>()
        challenge.hidden.forEach { (k, v) ->
            if (k != "_xfToken" && k != "provider" && k != "confirm") fields.add(k to v)
        }
        if (challenge.providerId.isNotBlank()) fields.add("provider" to challenge.providerId)
        fields.add("confirm" to (challenge.hidden["confirm"]?.takeIf { it.isNotBlank() } ?: "1"))
        if (challenge.token.isNotBlank()) fields.add("_xfToken" to challenge.token)
        challenge.fields.forEach { f ->
            fields.add(f.name to (values[f.name] ?: "").trim())
        }
        if (trust && challenge.trustSupported) fields.add("trust" to "1")
        val body = FormBody.Builder().apply { fields.forEach { (k, v) -> add(k, v) } }.build()

        var url = challenge.action.ifBlank { "$BASE/login/two-step" }
        var isPost = true
        var step = 0
        while (step < 6) {
            step++
            val builder = Request.Builder().url(url)
                .header("User-Agent", userAgent)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.6")
                .header("Referer", challenge.pageUrl.ifBlank { "$BASE/login/two-step" })
                .header("Origin", BASE)
            cookie()?.takeIf { it.isNotEmpty() }?.let { builder.header("Cookie", it) }
            if (isPost) builder.post(body) else builder.get()

            var code = 0
            var resBody = ""
            var next: String? = null
            noRedirect.newCall(builder.build()).execute().use { resp ->
                code = resp.code
                resBody = resp.body?.string().orEmpty()
                val loc = resp.header("Location")
                if (resp.code in 300..399 && loc != null) {
                    next = resp.request.url.resolve(loc)?.toString()
                }
            }
            if (code == 468) throw ChallengeRequired(url)
            if (isLoggedIn()) return LoginOutcome.Ok

            val redirect = next
            if (redirect != null) {
                if (!redirect.startsWith(BASE) && !redirect.startsWith("https://minebbs.com/")) {
                    return LoginOutcome.NeedWeb("验证后跳转到了站外地址，请用应用内网页登录")
                }
                // 成功时 Cookie 已在拦截器里写入，上面的 isLoggedIn() 会直接命中；
                // 还停在这里说明还需要继续走页面（例如回到两步验证页）。
                url = redirect
                isPost = false
                continue
            }

            val err = ForumParser.loginError(resBody) ?: ForumParser.formError(resBody)
            if (err != null) {
                return LoginOutcome.TwoStep(challenge.copy(error = err))
            }
            if (code >= 400) {
                return LoginOutcome.Failed("验证失败（HTTP $code），请重试或改用网页登录")
            }
            val parsed = ForumParser.parseTwoStep(resBody, url)
            if (parsed != null) {
                return LoginOutcome.TwoStep(
                    parsed.copy(error = parsed.error ?: "验证码未通过，请检查后重新输入")
                )
            }
            if (resBody.contains("data-template=\"login\"") ||
                (url.contains("/login") && !isTwoStepUrl(url))
            ) {
                return LoginOutcome.Failed("登录已过期，请重新输入账号密码")
            }
            return LoginOutcome.Failed("验证结果无法确认，请重试或改用网页登录")
        }
        return LoginOutcome.Failed("验证跳转次数过多，请改用应用内网页登录")
    }

    fun normalizeUrl(raw: String): String {
        val url = raw.trim()
        return when {
            url.startsWith("http://") || url.startsWith("https://") -> url
            url.startsWith("/") -> BASE + url
            else -> "$BASE/$url"
        }
    }

    /** 不抛异常的原始 GET，供样本采集使用：返回状态码、正文和最终地址。 */
    fun fetchRaw(rawUrl: String): RawPage {
        val builder = Request.Builder().url(normalizeUrl(rawUrl))
            .header("User-Agent", userAgent)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.6")
        cookie()?.takeIf { it.isNotEmpty() }?.let { builder.header("Cookie", it) }
        client.newCall(builder.build()).execute().use { resp ->
            return RawPage(resp.code, resp.body?.string().orEmpty(), resp.request.url.toString())
        }
    }

    private val noRedirect: OkHttpClient by lazy {
        client.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    class SubmitResult(
        val code: Int,
        val body: String,
        val finalUrl: String
    )

    /** 提交表单并手动跟随站内重定向；不抛 468 之外的异常。 */
    private fun submitForm(action: String, fields: List<Pair<String, String>>, referer: String): SubmitResult {
        val form = FormBody.Builder()
        fields.forEach { (k, v) -> form.add(k, v) }
        val body = form.build()
        var url = normalizeUrl(action)
        var isPost = true
        var lastCode = 0
        var lastBody = ""
        var finalUrl = url
        var step = 0
        while (step < 6) {
            step++
            val b = Request.Builder().url(url)
                .header("User-Agent", userAgent)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.6")
                .header("Referer", referer)
                .header("Origin", BASE)
            cookie()?.takeIf { it.isNotEmpty() }?.let { b.header("Cookie", it) }
            if (isPost) b.post(body) else b.get()
            var next: String? = null
            noRedirect.newCall(b.build()).execute().use { resp ->
                lastCode = resp.code
                lastBody = resp.body?.string().orEmpty()
                finalUrl = resp.request.url.toString()
                val loc = resp.header("Location")
                if (resp.code in 300..399 && loc != null) {
                    val resolved = resp.request.url.resolve(loc)?.toString()
                    if (resolved != null && (resolved.startsWith(BASE) || resolved.startsWith("https://minebbs.com/"))) {
                        next = resolved
                    }
                }
            }
            if (lastCode == 468) throw ChallengeRequired(action)
            if (next == null) break
            url = next
            isPost = false
        }
        return SubmitResult(lastCode, lastBody, finalUrl)
    }

    private fun interpretSubmit(res: SubmitResult, kind: String): FormResult {
        val err = ForumParser.formError(res.body)
        if (err != null) return FormResult(false, err, null, needWeb = true)
        val path = res.finalUrl.removePrefix(BASE).substringBefore("?")
        val threadBase = Regex("""^/threads/[^/]+/""").find(path)?.value
        if (threadBase != null && !path.contains("/reply") && !path.contains("/add-reply") && !path.contains("/post-thread")) {
            return FormResult(true, null, BASE + threadBase)
        }
        if (res.body.contains("data-template=\"thread_view\"")) {
            return FormResult(true, null, res.finalUrl)
        }
        return FormResult(
            false,
            "提交没有成功，可能内容被拦截或需要额外验证，可以改用应用内网页$kind",
            null,
            needWeb = true
        )
    }

    /** 读取帖子回复页的表单（含附件上传入口）。 */
    fun replyForm(threadId: String, fallbackUrl: String = ""): ReplyForm {
        val pageUrl = if (threadId.isNotBlank()) "$BASE/threads/$threadId/reply" else fallbackUrl
        if (pageUrl.isBlank()) throw IOException("无法识别帖子编号")
        return ForumParser.parseReplyForm(get(pageUrl))
    }

    /** 在帖子下回复。markdown=true 时按 MineBBS 的 [MD] 语法发送；form 为已加载的回复表单，带附件时复用同一个 hash。 */
    fun replyThread(
        threadId: String,
        text: String,
        markdown: Boolean = true,
        form: ReplyForm? = null
    ): FormResult {
        if (threadId.isBlank()) return FormResult(false, "无法识别帖子编号", null, needWeb = true)
        if (text.isBlank()) return FormResult(false, "回复内容不能为空", null)
        val pageUrl = "$BASE/threads/$threadId/reply"
        val f = form ?: run {
            val page = fetchRaw(pageUrl)
            if (page.code == 468) throw ChallengeRequired(pageUrl)
            if (page.url.contains("/login") || page.body.contains("data-template=\"login\"")) {
                return FormResult(false, "请先登录后再回复", null)
            }
            if (page.code >= 400 || !ForumParser.isForumPage(page.body)) {
                return FormResult(false, "无法打开回复页面（HTTP ${page.code}）", null, needWeb = true)
            }
            runCatching { ForumParser.parseReplyForm(page.body) }.getOrNull()
                ?: return FormResult(false, "回复页面结构无法识别，请改用网页回复", null, needWeb = true)
        }
        val fields = mutableListOf(
            "_xfToken" to f.token,
            "message_html" to ForumParser.plainToHtml(if (markdown) Markdown.wrapForPost(text) else text)
        )
        f.hidden.forEach { (k, v) -> fields.add(k to v) }
        val res = submitForm(f.action, fields, pageUrl)
        if (res.finalUrl.contains("/login")) return FormResult(false, "登录已失效，请重新登录", null)
        return interpretSubmit(res, "回复")
    }

    /** 在版块下发新主题。forumUrl 形如 https://www.minebbs.com/forums/news/ */
    fun createThread(
        forumUrl: String,
        title: String,
        text: String,
        prefixId: String?,
        license: String?,
        sourceUrl: String?,
        discussionType: String = "discussion",
        pollQuestion: String? = null,
        pollOptions: List<String> = emptyList(),
        watchThread: Boolean = true,
        markdown: Boolean = true,
        redPacketAmount: Int = 0,
        redPacketCount: Int = 0,
        redPacketMessage: String = "",
        currencyId: String? = null,
        rewardAmount: Int = 0,
        rewardCurrencyId: String? = null,
        form: PostThreadForm? = null
    ): FormResult {
        val t = title.trim()
        if (t.isEmpty()) return FormResult(false, "标题不能为空", null)
        if (text.isBlank()) return FormResult(false, "正文不能为空", null)
        val pageUrl = forumUrl.trimEnd('/') + "/post-thread"
        val f = form ?: run {
            val page = fetchRaw(pageUrl)
            if (page.code == 468) throw ChallengeRequired(pageUrl)
            if (page.url.contains("/login") || page.body.contains("data-template=\"login\"")) {
                return FormResult(false, "请先登录后再发帖", null)
            }
            if (page.code >= 400 || !ForumParser.isForumPage(page.body)) {
                return FormResult(false, "无法打开发帖页面（HTTP ${page.code}）", null, needWeb = true)
            }
            runCatching { ForumParser.parsePostThreadForm(page.body) }.getOrNull()
                ?: return FormResult(false, "发帖页面结构无法识别，请改用网页发帖", null, needWeb = true)
        }
        val fields = mutableListOf(
            "_xfToken" to f.token,
            "title" to t,
            "message_html" to ForumParser.plainToHtml(if (markdown) Markdown.wrapForPost(text) else text),
            "discussion_type" to discussionType.ifBlank { f.defaultType }
        )
        if (!prefixId.isNullOrBlank()) fields.add("prefix_id[]" to prefixId)
        if (!license.isNullOrBlank()) fields.add("custom_fields[cc_license]" to license)
        if (!sourceUrl.isNullOrBlank()) fields.add("custom_fields[source_url]" to sourceUrl.trim())
        if (discussionType == "poll") {
            pollQuestion?.trim()?.takeIf { it.isNotEmpty() }?.let { fields.add("poll[question]" to it) }
            pollOptions.map { it.trim() }.filter { it.isNotEmpty() }.take(20).forEach {
                fields.add("poll[new_responses][]" to it)
            }
            fields.add("poll[max_votes_type]" to "single")
            fields.add("poll[max_votes_value]" to "1")
            fields.add("poll[change_vote]" to "1")
            fields.add("poll[view_results_unvoted]" to "1")
        }
        if (f.hasRedPacket) {
            fields.add("currency_id" to (currencyId?.takeIf { it.isNotBlank() } ?: f.currencies.firstOrNull()?.value ?: "1"))
            fields.add("total_point" to redPacketAmount.coerceAtLeast(0).toString())
            fields.add("total_people" to redPacketCount.coerceAtLeast(0).toString())
            fields.add("bonus_message" to redPacketMessage.trim().take(10))
        }
        if (f.hasReward) {
            fields.add(
                "reward_currency_id" to (
                    rewardCurrencyId?.takeIf { it.isNotBlank() }
                        ?: f.rewardCurrencies.firstOrNull()?.value
                        ?: f.currencies.firstOrNull()?.value
                        ?: "1"
                    )
            )
            fields.add("reward_amount" to rewardAmount.coerceAtLeast(0).toString())
        }
        if (watchThread) {
            fields.add("watch_thread" to "1")
            fields.add("_xfSet[watch_thread]" to "1")
        }
        f.hidden.forEach { (k, v) -> fields.add(k to v) }
        val res = submitForm(f.action, fields, pageUrl)
        if (res.finalUrl.contains("/login")) return FormResult(false, "登录已失效，请重新登录", null)
        return interpretSubmit(res, "发帖")
    }

    /** 回复一条私信会话。表单来自会话详情页，找到对应回复表单后调用。 */
    fun replyConversation(pageUrl: String, form: ReplyForm, text: String, markdown: Boolean = true): FormResult {
        if (text.isBlank()) return FormResult(false, "回复内容不能为空", null)
        val fields = mutableListOf(
            "_xfToken" to form.token,
            "message_html" to ForumParser.plainToHtml(if (markdown) Markdown.wrapForPost(text) else text)
        )
        form.hidden.forEach { (k, v) -> fields.add(k to v) }
        val res = submitForm(form.action, fields, pageUrl)
        if (res.finalUrl.contains("/login")) return FormResult(false, "登录已失效，请重新登录", null)
        val err = ForumParser.formError(res.body)
        if (err != null) return FormResult(false, err, null, needWeb = true)
        if (res.finalUrl.contains("/direct-messages/")) return FormResult(true, null, res.finalUrl)
        if (res.body.contains("data-template=\"conversation_view\"")) return FormResult(true, null, pageUrl)
        return FormResult(false, "发送没有成功，可能被站点拦截，可以改用应用内网页回复", null, needWeb = true)
    }

    /** 搜索站内内容。type 为空表示全部，post 表示主题，resource 表示资源。 */
    fun search(keywords: String, type: String): SearchOutcome {
        val q = keywords.trim()
        if (q.isEmpty()) return SearchOutcome(false, "请输入关键词", emptyList(), null)
        val formUrl = "$BASE/search/" + if (type.isBlank()) "" else "?type=$type"
        val page = fetchRaw(formUrl)
        if (page.code == 468) throw ChallengeRequired(formUrl)
        if (page.url.contains("/login") || page.body.contains("data-template=\"login\"")) return SearchOutcome(false, "搜索需要登录，请先登录", emptyList(), null)
        if (page.code >= 400 || !ForumParser.isForumPage(page.body)) {
            return SearchOutcome(false, "无法打开搜索页面（HTTP ${page.code}）", emptyList(), null)
        }
        val form = runCatching { ForumParser.parseSearchForm(page.body) }.getOrNull()
            ?: return SearchOutcome(false, "搜索页面结构无法识别", emptyList(), null)
        val fields = mutableListOf(
            "_xfToken" to form.token,
            "keywords" to q,
            "order" to form.order
        )
        val searchType = type.ifBlank { form.searchType }
        if (searchType.isNotBlank()) fields.add("search_type" to searchType)
        val res = submitForm(form.action, fields, formUrl)
        if (res.finalUrl.contains("/login")) return SearchOutcome(false, "搜索需要登录，请先登录", emptyList(), null)
        val err = ForumParser.formError(res.body)
        if (err != null) return SearchOutcome(false, err, emptyList(), res.finalUrl)
        if (res.code >= 400) return SearchOutcome(false, "搜索失败（HTTP ${res.code}）", emptyList(), res.finalUrl)
        val items = ForumParser.parseSearchResults(res.body)
        val resultUrl = res.finalUrl.takeIf { it.contains("/search/") }
        return SearchOutcome(true, null, items, resultUrl)
    }

    /** 每日签到：提交首页签到表单。成功后服务端会把首页渲染成已签到状态。 */
    fun sign(form: SignForm): FormResult {
        val fields = mutableListOf<Pair<String, String>>()
        if (form.token.isNotBlank()) fields.add("_xfToken" to form.token)
        form.hidden.forEach { (k, v) -> if (k != "_xfToken") fields.add(k to v) }
        val res = submitForm(form.action, fields, "$BASE/")
        if (res.finalUrl.contains("/login")) return FormResult(false, "请先登录后再签到", null)
        val err = ForumParser.formError(res.body)
        val ds = runCatching { ForumParser.parseDailySign(res.body) }.getOrNull()
        if (ds?.signed == true) return FormResult(true, ds.message ?: "签到成功", null)
        if (err != null) return FormResult(false, err, null, needWeb = true)
        if (res.code >= 400) return FormResult(false, "签到失败（HTTP ${res.code}）", null, needWeb = true)
        return FormResult(false, "签到结果未确认，可以改用应用内网页查看", null, needWeb = true)
    }

    /** 发送一条新私信。recipients 可以是多个用逗号分隔的用户名。 */
    fun startConversation(
        form: ConversationForm,
        recipients: String,
        title: String,
        text: String,
        markdown: Boolean = true
    ): FormResult {
        val to = recipients.trim()
        if (to.isEmpty()) return FormResult(false, "请填写收件人", null)
        if (title.trim().isEmpty()) return FormResult(false, "请填写标题", null)
        if (text.isBlank()) return FormResult(false, "请填写内容", null)
        val fields = mutableListOf<Pair<String, String>>()
        if (form.token.isNotBlank()) fields.add("_xfToken" to form.token)
        form.hidden.forEach { (k, v) -> if (k != "_xfToken") fields.add(k to v) }
        fields.add(form.recipientsName to to)
        fields.add(form.titleName to title.trim())
        fields.add("message_html" to ForumParser.plainToHtml(if (markdown) Markdown.wrapForPost(text) else text))
        val res = submitForm(form.action, fields, "$BASE/direct-messages/add")
        if (res.finalUrl.contains("/login")) return FormResult(false, "登录已失效，请重新登录", null)
        val err = ForumParser.formError(res.body)
        if (err != null) return FormResult(false, err, null, needWeb = true)
        val path = res.finalUrl.removePrefix(BASE).substringBefore("?").trimEnd('/')
        val slug = Regex("""^/(?:direct-messages|conversations)/([^/]+)$""").find(path)?.groupValues?.get(1)
        if (slug != null && slug != "add" && slug != "popup" && slug != "replies") {
            return FormResult(true, null, "$BASE/direct-messages/$slug/")
        }
        if (res.body.contains("data-template=\"conversation_view\"")) {
            return FormResult(true, null, res.finalUrl)
        }
        return FormResult(false, "发送没有成功，可能内容被拦截或需要额外验证，可以改用应用内网页", null, needWeb = true)
    }

    /** 提交通用原生表单（注册、找回密码等）。values 里 key 是字段名，checkbox 选中时值为 "1"。 */
    fun submitGenericForm(form: GenericForm, values: Map<String, String>): FormResult {
        val fields = mutableListOf<Pair<String, String>>()
        form.hidden.forEach { (k, v) -> fields.add(k to v) }
        for (f in form.fields) {
            if (f.type == "checkbox") {
                if (values[f.name] == "1") {
                    fields.add(f.name to f.value.ifBlank { "1" })
                }
            } else if (f.name == "message_html" || f.name.endsWith("_html")) {
                val text = values[f.name] ?: f.value
                fields.add(f.name to if (text.isBlank()) "" else ForumParser.plainToHtml(text))
            } else {
                fields.add(f.name to (values[f.name] ?: f.value))
            }
        }
        val res = submitForm(form.action, fields, form.pageUrl.ifBlank { "$BASE/" })
        if (res.finalUrl.contains("/login") && !form.action.contains("/login")) {
            return FormResult(false, "登录已失效，请重新登录", null)
        }
        val err = ForumParser.formError(res.body)
        if (err != null) return FormResult(false, err, null, needWeb = true)

        val visibleBody = res.body
            .replace(Regex("""<script\b[^>]*>.*?</script>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), " ")
            .replace(Regex("""<style\b[^>]*>.*?</style>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), " ")
        val successText = Regex(
            """(?:class="[^"]*(?:blockMessage--success|flashMessage--success|alert--success)[^"]*"[^>]*>([^<]{2,200}))|((?:[^<>]{0,30})(?:成功|已发送|已注册|已提交|请查收)(?:[^<>]{0,40}))"""
        ).find(visibleBody)?.groupValues?.filter { it.isNotBlank() }?.lastOrNull()
            ?.let { ForumParser.plainText(it) }

        val sameForm = runCatching { ForumParser.parseGenericForm(res.body, res.finalUrl) }.getOrNull()
        val stillSame = sameForm != null && sameForm.action == form.action && sameForm.fields.isNotEmpty()
        if (stillSame && successText == null) {
            return FormResult(false, sameForm.message ?: "提交没有成功，请检查填写内容", null, needWeb = true)
        }
        if (res.code >= 400) return FormResult(false, "提交失败（HTTP ${res.code}）", null, needWeb = true)
        val finalPath = res.finalUrl.removePrefix(BASE).substringBefore("?")
        if (finalPath.contains("pending_approval")) {
            return FormResult(true, "已提交，等待审核通过后显示", res.finalUrl.takeIf { it != form.pageUrl })
        }
        if (Regex("""^/resources/[^/]+/?$""").matches(finalPath)) {
            return FormResult(true, "发布成功", res.finalUrl)
        }
        if (form.pageUrl.contains("/moderatorpanel/user/search") || form.action.contains("/moderatorpanel/user/list")) {
            val parsed = runCatching {
                ForumParser.parseModeratorSubPage(res.body, res.finalUrl, "搜索结果")
            }.getOrNull()
            if (parsed != null && (parsed.rows.isNotEmpty() || parsed.sections.isNotEmpty() || parsed.simpleItems.isNotEmpty())) {
                DataRepo.cacheModSubPage(res.finalUrl, parsed)
            }
            return FormResult(true, "搜索完成", res.finalUrl)
        }
        return FormResult(true, successText ?: "提交成功", res.finalUrl.takeIf { it != form.pageUrl })
    }

    /** 上传自定义头像到 /account/avatar。 */
    fun uploadAvatar(
        token: String,
        bytes: ByteArray,
        fileName: String,
        mimeType: String
    ): FormResult {
        if (token.isBlank()) return FormResult(false, "缺少校验参数，请刷新后重试", null, needWeb = true)
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("_xfToken", token)
            .addFormDataPart("use_custom", "1")
            .addFormDataPart("avatar_crop_x", "0")
            .addFormDataPart("avatar_crop_y", "0")
            .addFormDataPart(
                "upload",
                fileName.ifBlank { "avatar.jpg" },
                bytes.toRequestBody(mimeType.ifBlank { "image/jpeg" }.toMediaTypeOrNull())
            )
            .build()
        val req = Request.Builder()
            .url("$BASE/account/avatar")
            .header("User-Agent", userAgent)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.6")
            .header("Referer", "$BASE/account/avatar")
            .header("Origin", BASE)
            .apply { cookie()?.takeIf { it.isNotEmpty() }?.let { header("Cookie", it) } }
            .post(body)
            .build()
        client.newCall(req).execute().use { resp ->
            val respBody = resp.body.string()
            if (resp.code == 468) throw ChallengeRequired("$BASE/account/avatar")
            if (resp.request.url.toString().contains("/login")) {
                return FormResult(false, "登录已失效，请重新登录", null)
            }
            val err = ForumParser.formError(respBody)
            if (err != null) return FormResult(false, err, null, needWeb = true)
            if (!resp.isSuccessful) return FormResult(false, "上传失败（HTTP ${resp.code}）", null, needWeb = true)
            return FormResult(true, "头像已更新", null)
        }
    }

    /** 删除当前自定义头像。 */
    fun deleteAvatar(token: String): FormResult {
        if (token.isBlank()) return FormResult(false, "缺少校验参数，请刷新后重试", null, needWeb = true)
        val res = submitForm(
            "$BASE/account/avatar",
            listOf("_xfToken" to token, "delete_avatar" to "1"),
            "$BASE/account/avatar"
        )
        if (res.finalUrl.contains("/login")) return FormResult(false, "登录已失效，请重新登录", null)
        val err = ForumParser.formError(res.body)
        if (err != null) return FormResult(false, err, null, needWeb = true)
        if (res.code >= 400) return FormResult(false, "删除失败（HTTP ${res.code}）", null, needWeb = true)
        return FormResult(true, "头像已删除", null)
    }

    /** 保存账户详情。 */
    fun saveAccountDetails(details: AccountDetails, fields: List<Pair<String, String>>): FormResult {
        val all = mutableListOf("_xfToken" to details.token)
        all.addAll(fields)
        val res = submitForm(details.action, all, "$BASE/account/account-details")
        if (res.finalUrl.contains("/login")) return FormResult(false, "登录已失效，请重新登录", null)
        val err = ForumParser.formError(res.body)
        if (err != null) return FormResult(false, err, null, needWeb = true)
        if (res.code >= 400) return FormResult(false, "保存失败（HTTP ${res.code}）", null, needWeb = true)
        return FormResult(true, "账户详情已保存", null)
    }

    /** 版主面板：直接按用户名/邮箱搜索用户，POST /moderatorpanel/user/list 并立即解析结果列表。 */
    fun searchModUsers(
        token: String,
        username: String,
        exactMatch: Boolean = false,
        email: String = ""
    ): ModeratorSubPageData {
        if (token.isBlank()) throw IOException("缺少校验参数，请刷新页面重试")
        val fields = mutableListOf(
            "_xfToken" to token,
            "criteria[username][name]" to username.trim(),
            "criteria[email][address]" to email.trim()
        )
        if (exactMatch) fields.add("criteria[username][exact_match]" to "1")
        val res = submitForm("$BASE/moderatorpanel/user/list", fields, "$BASE/moderatorpanel/user/search")
        if (res.finalUrl.contains("/login")) throw LoginRequired()
        val err = ForumParser.formError(res.body)
        if (err != null) throw IOException(err)
        if (res.code >= 400) throw HttpError(res.code)
        return ForumParser.parseModeratorSubPage(res.body, res.finalUrl, "搜索结果")
    }

    /** 提交审批队列中的审核决定。 */
    fun submitApprovalQueue(
        queue: ApprovalQueueData,
        decisions: Map<String, String>,
        reasons: Map<String, String> = emptyMap()
    ): FormResult {
        if (queue.token.isBlank()) return FormResult(false, "缺少校验参数，请刷新后重试", null, needWeb = true)
        val fields = mutableListOf<Pair<String, String>>("_xfToken" to queue.token)
        queue.hidden.forEach { (k, v) -> if (k != "_xfToken") fields.add(k to v) }
        decisions.forEach { (name, value) -> fields.add(name to value) }
        reasons.forEach { (name, value) -> if (value.isNotBlank()) fields.add(name to value) }
        val res = submitForm(queue.action, fields, "$BASE/approval-queue/")
        if (res.finalUrl.contains("/login")) return FormResult(false, "登录已失效，请重新登录", null)
        val err = ForumParser.formError(res.body)
        if (err != null) return FormResult(false, err, null, needWeb = true)
        if (res.code >= 400) return FormResult(false, "提交失败（HTTP ${res.code}）", null, needWeb = true)
        return FormResult(true, "审批操作已提交", null)
    }

    /** 执行帖子版主快捷切换操作（如置顶/取消置顶、关闭/开放主题）。 */
    fun performModSwitch(actionUrl: String, token: String, referer: String): FormResult {
        if (token.isBlank()) return FormResult(false, "缺少校验参数，请刷新页面后重试", null, needWeb = true)
        val fields = listOf("_xfToken" to token)
        val res = submitForm(actionUrl, fields, referer)
        if (res.finalUrl.contains("/login")) return FormResult(false, "登录已失效，请重新登录", null)
        val err = ForumParser.formError(res.body)
        if (err != null) return FormResult(false, err, null, needWeb = true)
        if (res.code >= 400) return FormResult(false, "操作失败（HTTP ${res.code}）", null, needWeb = true)
        return FormResult(true, "操作已完成", null)
    }

    /** 同步 GET 一个论坛页面；Cookie 与 WebView 共享。Swift/锁屏线程外调用。 */
    fun get(url: String): String {
        val full = normalizeUrl(url)
        val builder = Request.Builder().url(full)
            .header("User-Agent", userAgent)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.6")
        cookie()?.takeIf { it.isNotEmpty() }?.let { builder.header("Cookie", it) }
        client.newCall(builder.build()).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (resp.code == 468) throw ChallengeRequired(full)
            if (!ForumParser.isForumPage(body)) throw ChallengeRequired(full)
            val askedLogin = full.contains("/login") || full.contains("/register") || full.contains("/lost-password")
            // 站点把未登录或会话失效的请求送到登录页：区分「游客需要登录」和「登录已过期」
            if (!askedLogin && body.contains("data-template=\"login\"")) {
                if (isLoggedIn()) {
                    clearAuth()
                    throw SessionExpired()
                }
                throw LoginRequired()
            }
            if (resp.code >= 400) {
                throw HttpError(resp.code)
            }
            return body
        }
    }
}

object DataRepo {
    private var homeCache: HomeData? = null
    private var accountCache: AccountInfo? = null
    private var resourcesCache: ResourceListData? = null
    private var alertsCache: List<AlertItem>? = null
    private var conversationsCache: List<ConversationItem>? = null
    private val memberCache = mutableMapOf<String, MemberData>()
    private val forumCache = mutableMapOf<String, ForumData>()
    private val threadCache = mutableMapOf<String, ThreadData>()
    private val resourceCache = mutableMapOf<String, ResourceData>()
    private var modSubPageCache: Pair<String, ModeratorSubPageData>? = null

    fun clear() {
        homeCache = null
        accountCache = null
        resourcesCache = null
        alertsCache = null
        conversationsCache = null
        memberCache.clear()
        forumCache.clear()
        threadCache.clear()
        resourceCache.clear()
        modSubPageCache = null
    }

    fun cachedHome(): HomeData? = homeCache

    fun cachedAccount(): AccountInfo? = accountCache

    fun cachedResources(): ResourceListData? = resourcesCache

    fun cachedAlerts(): List<AlertItem>? = alertsCache

    fun cachedConversations(): List<ConversationItem>? = conversationsCache

    fun cachedMember(url: String): MemberData? = memberCache[url.trimEnd('/')]

    fun cachedForum(url: String): ForumData? = forumCache[url.trimEnd('/')]

    fun cachedThread(url: String): ThreadData? = threadCache[url.trimEnd('/')]

    fun cachedResource(url: String): ResourceData? = resourceCache[url.trimEnd('/')]

    fun cacheModSubPage(url: String, data: ModeratorSubPageData) {
        modSubPageCache = url to data
    }

    suspend fun home(force: Boolean = false): HomeData = withContext(Dispatchers.IO) {
        val cached = homeCache
        if (!force && cached != null) {
            return@withContext cached
        }
        val data = ForumParser.parseHome(MineBbs.get("${MineBbs.BASE}/"))
        homeCache = data
        data
    }

    suspend fun forum(url: String): ForumData = withContext(Dispatchers.IO) {
        val data = ForumParser.parseForum(MineBbs.get(url))
        forumCache[url.trimEnd('/')] = data
        data
    }

    suspend fun thread(url: String): ThreadData = withContext(Dispatchers.IO) {
        val data = ForumParser.parseThread(MineBbs.get(url))
        threadCache[url.trimEnd('/')] = data
        data
    }

    suspend fun resources(url: String = "${MineBbs.BASE}/resources/"): ResourceListData =
        withContext(Dispatchers.IO) {
            val data = ForumParser.parseResourceList(MineBbs.get(url))
            if (url.trimEnd('/') == "${MineBbs.BASE}/resources") {
                resourcesCache = data
            }
            data
        }

    suspend fun resource(url: String): ResourceData = withContext(Dispatchers.IO) {
        val data = ForumParser.parseResource(MineBbs.get(url))
        resourceCache[url.trimEnd('/')] = data
        data
    }

    suspend fun loginForm(): LoginForm = withContext(Dispatchers.IO) {
        ForumParser.parseLoginForm(MineBbs.get(MineBbs.LOGIN))
    }

    suspend fun login(login: String, password: String, remember: Boolean, token: String): LoginOutcome =
        withContext(Dispatchers.IO) {
            MineBbs.login(login, password, remember, token)
        }

    suspend fun twoStepOpen(challenge: TwoStepChallenge, providerId: String): LoginOutcome =
        withContext(Dispatchers.IO) {
            MineBbs.twoStepOpen(challenge, providerId)
        }

    suspend fun twoStepVerify(
        challenge: TwoStepChallenge,
        values: Map<String, String>,
        trust: Boolean
    ): LoginOutcome = withContext(Dispatchers.IO) {
        MineBbs.twoStepVerify(challenge, values, trust)
    }

    suspend fun logout() = withContext(Dispatchers.IO) {
        MineBbs.logout()
    }

    suspend fun account(force: Boolean = false): AccountInfo = withContext(Dispatchers.IO) {
        val cached = accountCache
        if (!force && cached != null) return@withContext cached
        val info = ForumParser.parseAccount(MineBbs.get("${MineBbs.BASE}/account/"))
        accountCache = info
        info
    }

    suspend fun alerts(): List<AlertItem> = withContext(Dispatchers.IO) {
        val list = ForumParser.parseAlerts(MineBbs.get("${MineBbs.BASE}/account/alerts"))
        alertsCache = list
        list
    }

    suspend fun conversations(): List<ConversationItem> = withContext(Dispatchers.IO) {
        val list = ForumParser.parseConversations(MineBbs.get("${MineBbs.BASE}/direct-messages/"))
        conversationsCache = list
        list
    }

    suspend fun conversation(url: String): ConversationData = withContext(Dispatchers.IO) {
        val html = MineBbs.get(url)
        ForumParser.parseConversation(html).copy(url = url)
    }

    suspend fun simplePage(url: String, fallbackTitle: String = "页面"): SimplePage =
        withContext(Dispatchers.IO) {
            ForumParser.parseSimplePage(MineBbs.get(url), fallbackTitle)
        }

    suspend fun accountDetails(): AccountDetails = withContext(Dispatchers.IO) {
        ForumParser.parseAccountDetails(MineBbs.get("${MineBbs.BASE}/account/account-details"))
    }

    suspend fun uploadAvatar(
        token: String,
        bytes: ByteArray,
        fileName: String,
        mimeType: String
    ): FormResult = withContext(Dispatchers.IO) {
        MineBbs.uploadAvatar(token, bytes, fileName, mimeType)
    }

    suspend fun deleteAvatar(token: String): FormResult = withContext(Dispatchers.IO) {
        MineBbs.deleteAvatar(token)
    }

    suspend fun saveAccountDetails(
        details: AccountDetails,
        fields: List<Pair<String, String>>
    ): FormResult = withContext(Dispatchers.IO) {
        MineBbs.saveAccountDetails(details, fields)
    }

    suspend fun member(url: String): MemberData = withContext(Dispatchers.IO) {
        val html = MineBbs.get(url)
        val parsed = ForumParser.parseMember(html)
        val data = if (parsed.url.isBlank()) parsed.copy(url = url) else parsed
        memberCache[url.trimEnd('/')] = data
        if (data.url.isNotBlank()) memberCache[data.url.trimEnd('/')] = data
        data
    }

    suspend fun replyConversation(pageUrl: String, form: ReplyForm, text: String, markdown: Boolean = true): FormResult =
        withContext(Dispatchers.IO) {
            MineBbs.replyConversation(pageUrl, form, text, markdown)
        }

    suspend fun sign(form: SignForm): FormResult = withContext(Dispatchers.IO) {
        MineBbs.sign(form)
    }

    suspend fun conversationForm(url: String = "${MineBbs.BASE}/direct-messages/add"): ConversationForm =
        withContext(Dispatchers.IO) {
            ForumParser.parseConversationForm(MineBbs.get(url))
                ?: throw IOException("新建私信页面结构无法识别，可以用应用内网页")
        }

    suspend fun startConversation(
        form: ConversationForm,
        recipients: String,
        title: String,
        text: String,
        markdown: Boolean = true
    ): FormResult = withContext(Dispatchers.IO) {
        MineBbs.startConversation(form, recipients, title, text, markdown)
    }

    suspend fun genericForm(url: String): GenericForm = withContext(Dispatchers.IO) {
        ForumParser.parseGenericForm(MineBbs.get(url), url)
    }

    suspend fun resourceChooser(url: String): ResourceChooser = withContext(Dispatchers.IO) {
        ForumParser.parseResourceChooser(MineBbs.get(url))
    }

    suspend fun submitGenericForm(form: GenericForm, values: Map<String, String>): FormResult =
        withContext(Dispatchers.IO) {
            MineBbs.submitGenericForm(form, values)
        }

    suspend fun moderatorPanel(url: String = "${MineBbs.BASE}/moderatorpanel/"): ModeratorPanelData =
        withContext(Dispatchers.IO) {
            ForumParser.parseModeratorPanel(MineBbs.get(url))
        }

    suspend fun moderatorSubPage(url: String, fallbackTitle: String = "版主页面", force: Boolean = false): ModeratorSubPageData =
        withContext(Dispatchers.IO) {
            if (!force) {
                val cached = modSubPageCache
                if (cached != null && cached.first == url) {
                    modSubPageCache = null
                    return@withContext cached.second
                }
            }
            ForumParser.parseModeratorSubPage(MineBbs.get(url), url, fallbackTitle)
        }

    suspend fun searchModUsers(
        token: String,
        username: String,
        exactMatch: Boolean = false,
        email: String = ""
    ): ModeratorSubPageData = withContext(Dispatchers.IO) {
        MineBbs.searchModUsers(token, username, exactMatch, email)
    }

    suspend fun approvalQueue(url: String = "${MineBbs.BASE}/approval-queue/"): ApprovalQueueData =
        withContext(Dispatchers.IO) {
            ForumParser.parseApprovalQueue(MineBbs.get(url))
        }

    suspend fun submitApprovalQueue(
        queue: ApprovalQueueData,
        decisions: Map<String, String>,
        reasons: Map<String, String> = emptyMap()
    ): FormResult = withContext(Dispatchers.IO) {
        MineBbs.submitApprovalQueue(queue, decisions, reasons)
    }

    suspend fun performModSwitch(actionUrl: String, token: String, referer: String): FormResult =
        withContext(Dispatchers.IO) {
            MineBbs.performModSwitch(actionUrl, token, referer)
        }

    suspend fun search(keywords: String, type: String): SearchOutcome = withContext(Dispatchers.IO) {
        MineBbs.search(keywords, type)
    }

    suspend fun replyThread(
        threadId: String,
        text: String,
        markdown: Boolean = true,
        form: ReplyForm? = null
    ): FormResult = withContext(Dispatchers.IO) {
        MineBbs.replyThread(threadId, text, markdown, form)
    }

    suspend fun replyForm(threadId: String, fallbackUrl: String = ""): ReplyForm =
        withContext(Dispatchers.IO) {
            MineBbs.replyForm(threadId, fallbackUrl)
        }

    suspend fun uploadAttachment(
        context: Context,
        slot: AttachmentSlot,
        uri: Uri,
        fileName: String,
        size: Long,
        referer: String
    ): UploadedAttachment = withContext(Dispatchers.IO) {
        AttachmentUploader.upload(context, slot, uri, fileName, size, referer)
    }

    suspend fun threadForm(forumUrl: String): PostThreadForm = withContext(Dispatchers.IO) {
        val pageUrl = forumUrl.trimEnd('/') + "/post-thread"
        val page = MineBbs.fetchRaw(pageUrl)
        if (page.code == 468) throw ChallengeRequired(pageUrl)
        if (page.url.contains("/login") || page.body.contains("data-template=\"login\"")) throw IOException("请先登录后再发帖")
        if (page.code >= 400 || !ForumParser.isForumPage(page.body)) throw HttpError(page.code)
        ForumParser.parsePostThreadForm(page.body)
    }

    suspend fun createThread(
        forumUrl: String,
        title: String,
        text: String,
        prefixId: String?,
        license: String?,
        sourceUrl: String?,
        discussionType: String = "discussion",
        pollQuestion: String? = null,
        pollOptions: List<String> = emptyList(),
        watchThread: Boolean = true,
        markdown: Boolean = true,
        redPacketAmount: Int = 0,
        redPacketCount: Int = 0,
        redPacketMessage: String = "",
        currencyId: String? = null,
        rewardAmount: Int = 0,
        rewardCurrencyId: String? = null,
        form: PostThreadForm? = null
    ): FormResult = withContext(Dispatchers.IO) {
        MineBbs.createThread(
            forumUrl = forumUrl,
            title = title,
            text = text,
            prefixId = prefixId,
            license = license,
            sourceUrl = sourceUrl,
            discussionType = discussionType,
            pollQuestion = pollQuestion,
            pollOptions = pollOptions,
            watchThread = watchThread,
            markdown = markdown,
            redPacketAmount = redPacketAmount,
            redPacketCount = redPacketCount,
            redPacketMessage = redPacketMessage,
            currencyId = currencyId,
            rewardAmount = rewardAmount,
            rewardCurrencyId = rewardCurrencyId,
            form = form
        )
    }
}

/** 全局的验证闸门：任意页面遇到 ChallengeRequired 就打开内嵌 WebView 让用户/浏览器过验证，完成后通知所有页面重新加载。 */
object AuthGate {
    var visible = androidx.compose.runtime.mutableStateOf(false)
    var finished = androidx.compose.runtime.mutableIntStateOf(0)
    var loginRequests = androidx.compose.runtime.mutableIntStateOf(0)
    var challengeUrl = androidx.compose.runtime.mutableStateOf<String?>(null)

    fun open(url: String? = null) {
        if (!url.isNullOrBlank()) challengeUrl.value = url
        visible.value = true
    }

    fun complete() {
        visible.value = false
        challengeUrl.value = null
        DataRepo.clear()
        finished.value += 1
    }

    fun requestLogin() {
        loginRequests.value += 1
    }

    /** 会话失效时调用：清掉缓存并通知界面刷新登录态。 */
    fun sessionExpired() {
        DataRepo.clear()
        finished.value += 1
    }
}
