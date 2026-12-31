package net.cinmnya.minebbs

import net.cinmnya.minebbs.data.ForumParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ForumParserTest {

    private fun readSample(name: String): String =
        javaClass.classLoader!!.getResourceAsStream("samples/$name")!!
            .bufferedReader(Charsets.UTF_8).use { it.readText() }

    @Test
    fun parseHome() {
        val d = ForumParser.parseHome(readSample("02-home.html"))
        println("HOME carousel=${d.carousel.size} featured=${d.featured.size} cats=${d.categories.size} latest=${d.latestThreads.size}")
        d.categories.forEach { println("  cat [${it.title}] nodes=${it.nodes.size} desc=${it.description}") }
        println("  carousel0=${d.carousel.firstOrNull()}")
        println("  featured0=${d.featured.firstOrNull()}")
        println("  node0=${d.categories.firstOrNull()?.nodes?.firstOrNull()}")
        println("  latest0=${d.latestThreads.firstOrNull()}")

        assertTrue("carousel", d.carousel.size >= 4)
        assertTrue("featured", d.featured.size >= 2)
        assertEquals(6, d.categories.size)
        assertTrue("latest", d.latestThreads.isNotEmpty())
        val node = d.categories.first().nodes.first()
        assertEquals("新闻资讯", node.title)
        assertTrue(node.url.endsWith("/forums/news/"))
        assertNotNull(node.latestTitle)
        assertNotNull(node.avatar)
        assertNotNull(node.stats)
    }

    @Test
    fun parseForum() {
        val d = ForumParser.parseForum(readSample("03-forums-news.html"))
        println("FORUM title=[${d.title}] desc=[${d.description}] threads=${d.threads.size} next=${d.nextPageUrl}")
        d.threads.take(3).forEach { println("  thread: $it") }
        assertEquals("新闻资讯", d.title)
        assertNotNull(d.description)
        assertTrue("threads", d.threads.size >= 20)
        assertTrue("sticky", d.threads.any { it.sticky })
        assertNotNull(d.nextPageUrl)
        val t = d.threads.first()
        assertTrue(t.title.isNotEmpty())
        assertTrue(t.url.startsWith("https://www.minebbs.com/threads/"))
        assertNotNull(t.author)
        assertNotNull(t.date)
        assertNotNull(t.replies)
    }

    @Test
    fun parseThread() {
        val d = ForumParser.parseThread(readSample("04-threads-51719.html"))
        println("THREAD id=${d.id} prefix=${d.prefix} title=[${d.title}] author=${d.author} posts=${d.posts.size} next=${d.nextPageUrl}")
        d.posts.forEach { println("  post floor=${it.floor} author=${it.author} date=${it.date} len=${it.bodyHtml.length} starter=${it.isStarter} title=${it.userTitle}") }
        assertTrue(d.title.contains("手把手教你"))
        assertEquals("教程攻略", d.prefix)
        assertEquals("天禅吖TvT", d.author)
        assertTrue(d.posts.isNotEmpty())
        val first = d.posts.first()
        assertTrue(first.isStarter)
        assertEquals("#1", first.floor)
        assertTrue(first.bodyHtml.length > 500)
        assertFalse("脚本应被清掉", first.bodyHtml.contains("<script"))
        assertTrue("图片应为绝对地址", first.bodyHtml.contains("https://www.minebbs.com/attachments/"))
    }

    @Test
    fun parseResourceList() {
        val d = ForumParser.parseResourceList(readSample("01-resources-resources.html"))
        println("RES LIST items=${d.items.size} next=${d.nextPageUrl}")
        d.items.take(3).forEach { println("  res: $it") }
        assertEquals(24, d.items.size)
        assertNotNull(d.nextPageUrl)
        val first = d.items.first()
        assertEquals("Nukkit-MOT", first.title)
        assertNotNull(first.icon)
        assertNotNull(first.rating)
        assertNotNull(first.downloads)
        assertNotNull(first.blurb)
        assertTrue(d.items.any { it.price != null })
        assertTrue(d.items.any { it.labels.isNotEmpty() })
    }

    @Test
    fun parseResource() {
        val d = ForumParser.parseResource(readSample("05-resources-5934.html"))
        println("RES id=${d.id} title=${d.title} prefix=${d.prefix} version=${d.version} author=${d.author} created=${d.created} tags=${d.tags} dl=${d.downloadUrl} dlLabel=${d.downloadLabel} discuss=${d.discussUrl} fields=${d.fields.map { it.name + "=" + it.value }} bodyLen=${d.bodyHtml.length}")
        assertEquals("Nukkit-MOT", d.title)
        assertEquals("内核", d.prefix)
        assertEquals("lt_name", d.author)
        assertTrue(d.tags.contains("nukkit"))
        assertTrue(d.downloadUrl != null && d.downloadUrl!!.endsWith("/resources/nukkit-mot.5934/download"))
        assertTrue(d.discussUrl != null && d.discussUrl!!.contains("/threads/"))
        assertTrue(d.fields.isNotEmpty())
        assertTrue(d.bodyHtml.length > 200)
        assertFalse(d.bodyHtml.contains("<script"))
    }

    @Test
    fun parseLoginForm() {
        val html = """
            <html data-template="login"><body>
            <form action="/login/login/" method="post">
              <input type="hidden" name="_xfToken" value="abc123">
              <input name="login"><input name="password" type="password">
            </form></body></html>
        """.trimIndent()
        val f = ForumParser.parseLoginForm(html)
        assertEquals("abc123", f.token)
        assertFalse(f.hasCaptcha)

        val withCaptcha = html.replace("</form>", "<div class=\"g-recaptcha\" data-sitekey=\"x\"></div></form>")
        assertTrue(ForumParser.parseLoginForm(withCaptcha).hasCaptcha)
    }

    @Test
    fun parseAccount() {
        val html = """
            <html><body>
            <div class="p-navgroup p-navgroup--member">
              <a class="p-navgroup-link p-navgroup-link--user" href="/members/x.1/">
                <span class="avatar avatar--xxs"><img src="/data/avatars/s/1/1.jpg" class="avatar"></span>
                <span class="p-navgroup-linkText">测试用户</span>
              </a>
            </div></body></html>
        """.trimIndent()
        val a = ForumParser.parseAccount(html)
        assertEquals("测试用户", a.username)
        assertTrue(a.avatar!!.startsWith("https://www.minebbs.com/"))
    }

    @Test
    fun parseAlerts() {
        val html = """
            <html><body>
            <div class="contentRow">
              <div class="contentRow-main">
                <h3 class="contentRow-title"><a href="/posts/123/">小明 回复了你的主题</a></h3>
                <div class="contentRow-snippet">这是一段回复摘要</div>
                <div class="contentRow-minor"><a class="username" href="/members/a.1/">小明</a><time>3 分钟前</time></div>
              </div>
            </div></body></html>
        """.trimIndent()
        val list = ForumParser.parseAlerts(html)
        assertEquals(1, list.size)
        assertEquals("小明 回复了你的主题", list[0].title)
        assertEquals("https://www.minebbs.com/posts/123/", list[0].url)
        assertEquals("小明", list[0].who)
        assertEquals("3 分钟前", list[0].date)
    }

    @Test
    fun parseConversations() {
        val html = """
            <html><body>
            <div class="structItem structItem--conversation structItem--unread">
              <div class="structItem-cell structItem-cell--main">
                <div class="structItem-title"><a href="/conversations/test.42/">关于资源的讨论</a></div>
                <div class="structItem-minor"><a class="username" href="/members/a.1/">小明</a><a class="username" href="/members/b.2/">小红</a><time>2 小时前</time></div>
              </div>
            </div></body></html>
        """.trimIndent()
        val list = ForumParser.parseConversations(html)
        assertEquals(1, list.size)
        assertEquals("关于资源的讨论", list[0].title)
        assertEquals("https://www.minebbs.com/conversations/test.42/", list[0].url)
        assertEquals("小明、小红", list[0].participants)
        assertTrue(list[0].unread)
    }

    @Test
    fun cleanBodySecurity() {
        val html = """
            <html><body>
            <article class="message message-threadStarterPost" data-author="A" data-content="post-1">
              <div class="message-body"><div class="bbWrapper">
                <p onclick="evil()">hi <a href="javascript:alert(1)">bad</a>
                <img src="data:image/gif;base64,AAA" data-src="/attachments/x.jpg"></p>
                <script>evil()</script>
              </div></div>
            </article></body></html>
        """.trimIndent()
        val d = ForumParser.parseThread(html)
        val body = d.posts[0].bodyHtml
        assertFalse(body.contains("onclick"))
        assertFalse(body.contains("javascript:"))
        assertFalse(body.contains("<script"))
        assertTrue(body.contains("https://www.minebbs.com/attachments/x.jpg"))
    }

    @Test
    fun parseAlertsRealSample() {
        val list = ForumParser.parseAlerts(readSample("10-alerts.html"))
        assertEquals(10, list.size)
        val first = list[0]
        assertTrue(first.title.contains("回复了主题"))
        assertEquals("https://www.minebbs.com/posts/238332/", first.url)
        assertEquals("Sypha130", first.who)
        assertTrue(first.avatar!!.startsWith("https://www.minebbs.com/"))
        assertTrue(first.date != null)
    }

    @Test
    fun parseConversationsRealSample() {
        val list = ForumParser.parseConversations(readSample("10-conversations.html"))
        assertEquals(1, list.size)
        val c = list[0]
        assertEquals("欢迎加入 MineBBS 我的世界中文论坛！", c.title)
        assertEquals("https://www.minebbs.com/direct-messages/minebbs.326807/", c.url)
        assertTrue(c.participants!!.contains("MineBBS"))
        assertFalse(c.participants.orEmpty().contains("testuser"))
        assertTrue(c.unread)
        assertEquals(0, c.replies)
        assertTrue(c.avatar!!.startsWith("https://www.minebbs.com/"))
    }

    @Test
    fun parseAccountRealSample() {
        val a = ForumParser.parseAccount(readSample("10-account.html"))
        assertEquals("testuser", a.username)
        assertEquals("382773", a.userId)
        assertTrue(a.avatar!!.startsWith("https://www.minebbs.com/"))
        assertEquals("https://www.minebbs.com/members/382773/", a.profileUrl)
    }

    @Test
    fun parseSearchFormRealSample() {
        val f = ForumParser.parseSearchForm(readSample("10-search.html"))
        assertEquals("https://www.minebbs.com/search/search", f.action)
        assertTrue(f.token.isNotEmpty())
        assertEquals("", f.searchType)
        assertEquals("relevance", f.order)
    }

    @Test
    fun parseReplyFormRealSample() {
        val f = ForumParser.parseReplyForm(readSample("10-reply.html"))
        assertEquals("https://www.minebbs.com/threads/51719/add-reply", f.action)
        assertTrue(f.token.isNotEmpty())
        assertTrue(f.hidden.containsKey("attachment_hash"))
        assertFalse(f.hidden.keys.any { it.startsWith("_xfSet") })
    }

    @Test
    fun parsePostThreadFormRealSample() {
        val f = ForumParser.parsePostThreadForm(readSample("10-new-thread.html"))
        assertEquals("https://www.minebbs.com/forums/news/post-thread", f.action)
        assertTrue(f.token.isNotEmpty())
        assertTrue(f.prefixes.any { it.value == "124" && it.label == "更新报告" })
        assertTrue(f.licenses.any { it.value == "cc0" })
        assertTrue(f.hasSourceUrl)
    }

    @Test
    fun parseSearchResults() {
        val html = """
            <div class="contentRow">
              <div class="contentRow-title"><a href="/threads/test.123/">测试主题</a></div>
              <div class="contentRow-snippet">一段摘要</div>
              <div class="contentRow-minor"><a class="username">小明</a><time>2 小时前</time></div>
            </div>
        """.trimIndent()
        val items = ForumParser.parseSearchResults(html)
        assertEquals(1, items.size)
        assertEquals("https://www.minebbs.com/threads/test.123/", items[0].url)
        assertEquals("测试主题", items[0].title)
        assertEquals("一段摘要", items[0].snippet)
        assertEquals("小明", items[0].author)
    }

    @Test
    fun plainTextToHtml() {
        val h = ForumParser.plainToHtml("a<b>&c\n第二行")
        assertTrue(h.startsWith("<p>"))
        assertTrue(h.contains("a&lt;b&gt;&amp;c"))
        assertTrue(h.contains("<br>第二行"))
        assertFalse(h.contains("<b>"))
    }

    @Test
    fun formErrorReadsMessage() {
        val html = """<div class="blockMessage blockMessage--error">内容不能为空</div>"""
        assertEquals("内容不能为空", ForumParser.formError(html))
        assertNull(ForumParser.formError("<html><body>正常页面</body></html>"))
    }

    @Test
    fun parseAlertsNewSampleUniqueIds() {
        val list = ForumParser.parseAlerts(readSample("11-alerts.html"))
        assertEquals(12, list.size)
        val ids = list.map { it.id }
        assertTrue(ids.all { it.isNotBlank() })
        assertEquals("通知 id 必须唯一", ids.size, ids.distinct().size)
        val titles = list.map { it.title }
        // 多条“每日签到”通知标题完全一样，但仍应有各自独立的 id
        assertTrue(titles.count { it.contains("每日签到") && it.contains("紫水晶") } >= 2)

        // 关注提醒应指向对方资料页
        val follow = list.first { it.title.contains("关注了您") }
        assertTrue(follow.url, follow.url.startsWith("https://www.minebbs.com/members/"))
        // 回复提醒应指向具体帖子
        val reply = list.first { it.title.contains("回复了主题") }
        assertTrue(reply.url, reply.url.contains("/posts/"))
        // 金粒提醒指向积分记录
        val credit = list.first { it.title.contains("金粒") }
        assertTrue(credit.url, credit.url.contains("/credits/"))
    }

    @Test
    fun parseConversationDetailRealSample() {
        val d = ForumParser.parseConversation(readSample("11-conversation-detail.html"))
        assertEquals("欢迎加入 MineBBS 我的世界中文论坛！", d.title)
        assertEquals(1, d.messages.size)
        val m = d.messages[0]
        assertEquals("MineBBS", m.author)
        assertTrue(m.avatar!!.startsWith("https://www.minebbs.com/"))
        assertTrue(m.bodyHtml.contains("欢迎加入"))
        assertFalse(m.bodyHtml.contains("<script"))
        assertTrue(d.closed)
        assertNull(d.replyForm)
    }

    @Test
    fun parseConversationOpenReplyForm() {
        val html = """
            <html data-template="conversation_view"><body>
            <h1 class="p-title-value">测试会话</h1>
            <article class="message message--conversationMessage" data-author="小明">
              <span class="u-anchorTarget" id="convMessage-42"></span>
              <div class="message-body"><div class="bbWrapper"><p>你好</p></div></div>
            </article>
            <form action="/direct-messages/test.99/reply" method="post">
              <input type="hidden" name="_xfToken" value="tok">
              <input type="hidden" name="attachment_hash" value="hash">
              <textarea name="message_html"></textarea>
            </form>
            </body></html>
        """.trimIndent()
        val d = ForumParser.parseConversation(html)
        assertEquals("测试会话", d.title)
        assertEquals(1, d.messages.size)
        assertEquals("42", d.messages[0].id)
        assertFalse(d.closed)
        assertNotNull(d.replyForm)
        assertEquals("https://www.minebbs.com/direct-messages/test.99/reply", d.replyForm!!.action)
        assertEquals("tok", d.replyForm!!.token)
        assertEquals("hash", d.replyForm!!.hidden["attachment_hash"])
    }

    @Test
    fun parseMemberRealSample() {
        val m = ForumParser.parseMember(readSample("11-member.html"))
        assertEquals("testuser", m.name)
        assertTrue(m.avatar!!.startsWith("https://www.minebbs.com/"))
        assertTrue(m.banners.any { it.contains("正式会员") })
        assertNotNull(m.userTitle)
        assertNotNull(m.registered)
        assertTrue(m.stats.any { it.label.contains("消息") })
        assertTrue(m.stats.any { it.label.contains("金粒") })
        assertEquals("https://www.minebbs.com/direct-messages/add?to=testuser", m.messageUrl)
        assertTrue(m.tabs.any { it.label == "近期信息" })
        assertTrue(m.tabs.all { it.url.startsWith("http") })
    }

    @Test
    fun parseNewThreadTypesAndPoll() {
        val f = ForumParser.parsePostThreadForm(readSample("11-new-thread.html"))
        assertEquals("discussion", f.defaultType)
        assertTrue(f.types.map { it.value }.containsAll(listOf("discussion", "article", "poll")))
        assertTrue(f.types.first { it.value == "poll" }.label.isNotBlank())
        assertTrue(f.hasPollFields)
        assertTrue(f.prefixes.isNotEmpty())
        assertTrue(f.licenses.isNotEmpty())
        assertTrue(f.hasSourceUrl)
    }

    @Test
    fun parseHomeNewSections() {
        val d = ForumParser.parseHome(readSample("11-home.html"))
        assertTrue("最新资源", d.latestResources.isNotEmpty())
        val r = d.latestResources.first()
        assertTrue(r.url.startsWith("https://www.minebbs.com/resources/"))
        assertTrue(r.icon!!.startsWith("https://www.minebbs.com/"))
        assertTrue(d.latestReplies.isNotEmpty())
        val rep = d.latestReplies.first()
        assertTrue(rep.url, rep.url.startsWith("https://www.minebbs.com/threads/"))
        assertFalse(rep.url.endsWith("/unread"))
    }

    @Test
    fun buildConversationPageEscapesAndRenders() {
        val html = """
            <html><body>
            <article class="message message--conversationMessage" data-author="A">
              <div class="message-body"><div class="bbWrapper"><p>hi &lt;b&gt;</p></div></div>
            </article>
            </body></html>
        """.trimIndent()
        val d = ForumParser.parseConversation(html).copy(url = "https://www.minebbs.com/direct-messages/x.1/")
        val page = net.cinmnya.minebbs.ui.buildConversationPage(d, false)
        assertTrue(page.contains("1 条消息"))
        assertTrue(page.contains("hi &lt;b&gt;"))
    }


    @Test
    fun parseAccountDetailsRealSample() {
        val d = ForumParser.parseAccountDetails(readSample("10-account.html"))
        assertEquals("https://www.minebbs.com/account/account-details", d.action)
        assertTrue(d.token.isNotEmpty())
        assertEquals("testuser", d.username)
        assertNotNull(d.usernameNote)
        assertEquals("13800000000", d.phone)
        assertEquals("https://www.minebbs.com/account/sms-verification", d.phoneChangeUrl)
        assertEquals("user@example.com", d.email)
        assertEquals("https://www.minebbs.com/account/email", d.emailChangeUrl)
        assertEquals("2000/01/01", d.birthday)
        assertTrue(d.receiveNews)
        assertTrue(d.activitySummary)
        assertTrue(d.showBirthday)
        assertFalse(d.showBirthYear)
        assertEquals("测试城市", d.location)
        assertEquals("https://www.minebbs.com/account/avatar", d.avatarChangeUrl)
        val github = d.customFields.first { it.label.contains("Github") }
        assertEquals("custom_fields[github]", github.name)
        assertEquals("https://github.com/TestUser", github.value)
        assertTrue(github.isUrl)
        assertEquals(4, d.customFields.size)
    }

    @Test
    fun parseCategoryPageAsForum() {
        val html = """
            <html data-template="forum_view"><body>
            <div class="p-body-pageContent">
              <div class="p-body-header">
                <h1 class="p-title-value">Java游戏资源</h1>
                <div class="p-description">欢迎来到Java版的奇妙世界！</div>
              </div>
              <div class="nodeList">
                <div class="node">
                  <div class="node-title"><a href="/forums/jemods.123/">模组</a></div>
                  <div class="node-description">模组资源</div>
                  <div class="node-stats"><dl><dt>主题</dt><dd>525</dd></dl></div>
                  <div class="node-extra">
                    <span class="node-extra-title">某个模组</span>
                    <span class="username">作者A</span><time>今天 17:16</time>
                    <img src="/data/avatars/s/1/1.jpg">
                  </div>
                </div>
              </div>
            </div></body></html>
        """.trimIndent()
        val d = ForumParser.parseForum(html)
        assertEquals("Java游戏资源", d.title)
        assertEquals("欢迎来到Java版的奇妙世界！", d.description)
        assertTrue(d.isCategory)
        assertTrue(d.threads.isEmpty())
        assertEquals(1, d.nodes.size)
        assertEquals("模组", d.nodes[0].title)
        assertEquals("https://www.minebbs.com/forums/jemods.123/", d.nodes[0].url)
        assertEquals("某个模组", d.nodes[0].latestTitle)
        assertEquals("作者A", d.nodes[0].latestAuthor)
    }

    @Test
    fun parseLoginExtras() {
        val html = """
            <html data-template="login"><body>
            <div class="p-body-pageContent">
              <form action="/login/login/" method="post">
                <input type="hidden" name="_xfToken" value="abc123">
                <input name="login"><input name="password" type="password">
              </form>
              <a href="/lost-password/">邮箱重置密码</a>
              <a href="/lost-password/?type=sms">短信重置密码</a>
              <a href="/register/">没有账号？立即注册</a>
              <a href="/login/github">GitHub</a>
              <a href="/login/microsoft">Microsoft</a>
              <a href="/login/bilibili">BiliBili</a>
            </div></body></html>
        """.trimIndent()
        val f = ForumParser.parseLoginForm(html)
        assertEquals("abc123", f.token)
        assertEquals("https://www.minebbs.com/register/", f.registerUrl)
        assertEquals(2, f.resetLinks.size)
        assertTrue(f.resetLinks.any { it.label.contains("邮箱重置密码") })
        assertEquals(listOf("GitHub", "Microsoft", "BiliBili"), f.providers.map { it.label })
        assertEquals("https://www.minebbs.com/login/github", f.providers[0].url)
    }

    @Test
    fun parseSimplePageContentRowsAndPairs() {
        val html = """
            <html data-template="member_recent_content"><body>
            <h1 class="p-title-value">testuser 的近期信息</h1>
            <div class="p-body-pageContent">
              <div class="block-row">
                <div class="contentRow">
                  <div class="contentRow-figure"><img src="/data/avatars/s/1/1.jpg"></div>
                  <div class="contentRow-main">
                    <h3 class="contentRow-title"><a href="/threads/123/">一个主题</a></h3>
                    <div class="contentRow-snippet">回复内容片段</div>
                    <div class="contentRow-minor"><a class="username" href="/members/x.1/">小明</a> · <time>昨天</time></div>
                  </div>
                </div>
              </div>
              <dl><dt>所在地</dt><dd>测试城市</dd></dl>
            </div></body></html>
        """.trimIndent()
        val p = ForumParser.parseSimplePage(html)
        assertEquals("testuser 的近期信息", p.title)
        assertFalse(p.isEmpty)
        assertEquals(1, p.items.size)
        assertEquals("一个主题", p.items[0].title)
        assertEquals("https://www.minebbs.com/threads/123/", p.items[0].url)
        assertEquals("回复内容片段", p.items[0].snippet)
        assertEquals("小明 · 昨天", p.items[0].subtitle)
        assertTrue(p.pairs.any { it.first == "所在地" && it.second == "测试城市" })
    }

    @Test
    fun parseSimplePageResourcesAuthorStyle() {
        val p = ForumParser.parseSimplePage(readSample("01-resources-resources.html"))
        assertTrue(p.items.isNotEmpty())
        assertTrue(p.items.any { it.url?.contains("/resources/") == true })
    }

    @Test
    fun parseHomeSignAndIcons() {
        val d = ForumParser.parseHome(readSample("11-home.html"))
        assertTrue("轮播图", d.carousel.size >= 4)
        assertTrue("精选内容", d.featured.size >= 4)
        assertEquals("https://www.minebbs.com/featured/", d.featuredUrl)
        val res = d.featured.firstOrNull { it.isResource }
        assertNotNull("应有推荐资源", res)
        assertNotNull("推荐资源应有图标", res?.icon)
        assertTrue(d.featured.any { it.icon != null })
        val news = d.categories.first().nodes.first()
        assertEquals("newspaper", news.icon)

        val sign = d.sign
        assertNotNull(sign)
        assertTrue("样本是已签到状态", sign!!.signed)
        assertEquals("433", sign.todayCount)
        assertEquals("9", sign.signDays)
        assertEquals("450.00金粒", sign.monthReward)
        assertNull(sign.form)
    }

    @Test
    fun parseDailySignUnsignedForm() {
        val html = """
            <html><body>
            <div class="block" data-widget-key="daily_sign">
              <div class="mjc-main-card">
                <h3 class="block-header">每日签到</h3>
                <div class="mjc-signin-status">
                  <div class="mjc-signin-prompt">
                    <p class="mjc-main-message">签到领取金粒</p>
                    <form class="mjc-signin-form" action="/mjc-clock-in/" method="post">
                      <input type="hidden" name="_xfToken" value="tok123">
                      <input type="hidden" name="_xfRedirect" value="/">
                      <button type="submit"><span class="button-text">立即签到</span></button>
                    </form>
                  </div>
                </div>
              </div>
              <div class="mjc-stat-card"><ul class="mjc-stat-list">
                <li><span class="mjc-stat-label">签到次数</span><span class="mjc-stat-value">3</span></li>
                <li><span class="mjc-stat-label">本月奖励</span><span class="mjc-stat-value">150.00金粒</span></li>
              </ul></div>
            </div></body></html>
        """.trimIndent()
        val sign = ForumParser.parseDailySign(html)
        assertNotNull(sign)
        assertFalse(sign!!.signed)
        assertEquals("https://www.minebbs.com/mjc-clock-in/", sign.form?.action)
        assertEquals("tok123", sign.form?.token)
        assertEquals("/", sign.form?.hidden?.get("_xfRedirect"))
        assertEquals("3", sign.signDays)
        assertEquals("150.00金粒", sign.monthReward)
    }

    @Test
    fun parseResourceListFeaturedAndCategories() {
        val d = ForumParser.parseResourceList(readSample("01-resources-resources.html"))
        assertEquals("资源", d.title)
        assertTrue("推荐资源", d.featured.size >= 2)
        assertTrue(d.featured.any { it.title.contains("LeviLamina") })
        assertNotNull(d.featured.first().icon)
        assertTrue("分类", d.categories.size >= 3)
        assertTrue(d.categories.any { it.url.contains("/resources/categories/") })
        assertTrue(d.categories.any { it.count != null })
        assertTrue(d.categories.any { it.depth >= 1 })
        assertEquals("https://www.minebbs.com/resources/add", d.postUrl)
    }

    @Test
    fun parseConversationFormSample() {
        val html = """
            <html data-template="conversation_add"><body>
            <form action="/direct-messages/add" method="post">
              <input type="hidden" name="_xfToken" value="conv-token">
              <input type="hidden" name="attachment_hash" value="hash">
              <input type="text" name="recipients" value="chenchenmiaomiao">
              <input type="text" name="title">
              <textarea name="message_html" class="input"></textarea>
              <button type="submit">发送</button>
            </form></body></html>
        """.trimIndent()
        val f = ForumParser.parseConversationForm(html)
        assertNotNull(f)
        assertEquals("https://www.minebbs.com/direct-messages/add", f!!.action)
        assertEquals("conv-token", f.token)
        assertEquals("recipients", f.recipientsName)
        assertEquals("chenchenmiaomiao", f.recipientsValue)
        assertEquals("title", f.titleName)
        assertEquals("hash", f.hidden["attachment_hash"])
        assertTrue(f.hasMessageField)
        assertNull(ForumParser.parseConversationForm("<html><body><form action='/login/login/'></form></body></html>"))
    }

    @Test
    fun parseGenericRegisterAndLostPasswordForm() {
        val register = """
            <html data-template="register"><body>
            <h1 class="p-title-value">注册</h1>
            <div class="p-description">欢迎加入 MineBBS</div>
            <form action="/register/register" method="post">
              <input type="hidden" name="_xfToken" value="reg-token">
              <div class="formRow"><label class="formRow-label">用户名</label>
                <input type="text" name="username" required></div>
              <div class="formRow"><label class="formRow-label">邮箱</label>
                <input type="email" name="email" required></div>
              <div class="formRow"><label class="formRow-label">密码</label>
                <input type="password" name="password"></div>
              <div class="formRow"><input type="checkbox" name="accept" value="1">
                <label>我同意用户协议和隐私政策</label></div>
              <button type="submit"><span>注册</span></button>
            </form></body></html>
        """.trimIndent()
        val f = ForumParser.parseGenericForm(register, "https://www.minebbs.com/register/")
        assertEquals("https://www.minebbs.com/register/register", f.action)
        assertEquals("注册", f.title)
        assertEquals("欢迎加入 MineBBS", f.description)
        assertEquals("reg-token", f.hidden["_xfToken"])
        assertFalse(f.hasCaptcha)
        assertEquals(listOf("text", "email", "password", "checkbox"), f.fields.map { it.type })
        assertEquals(listOf("用户名", "邮箱", "密码"), f.fields.take(3).map { it.label })
        assertTrue(f.fields[0].required)
        assertEquals("注册", f.submitLabel)
        assertFalse(f.fields[3].label.isBlank())

        val captcha = register.replace("</form>", "<div class=\"cf-turnstile\"></div></form>")
        assertTrue(ForumParser.parseGenericForm(captcha, "https://www.minebbs.com/register/").hasCaptcha)

        val lost = """
            <html data-template="lost_password"><body>
            <h1 class="p-title-value">找回密码</h1>
            <form action="/lost-password/" method="post">
              <input type="hidden" name="_xfToken" value="lp-token">
              <dl class="formRow"><dt><label class="formRow-label">你的邮箱</label></dt>
                <dd><input type="email" name="email" required></dd></dl>
              <div class="blockMessage--error">请输入有效的邮箱地址。</div>
              <button type="submit">发送重置密码邮件</button>
            </form></body></html>
        """.trimIndent()
        val lp = ForumParser.parseGenericForm(lost, "https://www.minebbs.com/lost-password/")
        assertEquals("https://www.minebbs.com/lost-password/", lp.action)
        assertEquals(1, lp.fields.size)
        assertEquals("你的邮箱", lp.fields[0].label)
        assertEquals("发送重置密码邮件", lp.submitLabel)
        assertEquals("请输入有效的邮箱地址。", lp.message)
    }

    @Test
    fun parseCarouselApplyUrl() {
        val d = ForumParser.parseHome(readSample("11-home.html"))
        assertEquals("https://www.minebbs.com/threads/minebbs.44295/", d.carouselApplyUrl)
    }

    @Test
    fun parseRedPacketFieldsFromNewThread() {
        val f = ForumParser.parsePostThreadForm(readSample("11-new-thread.html"))
        assertTrue(f.hasRedPacket)
        assertTrue(f.currencies.any { it.value == "1" && it.label.contains("金粒") })
        assertTrue(f.hasReward)
        assertTrue(f.rewardCurrencies.any { it.value == "1" })
        assertFalse(f.paymentPasswordSet)
        assertEquals("https://www.minebbs.com/credits/payment-password", f.paymentPasswordUrl)
    }

    @Test
    fun parseSimplePageTitleFallbackForSearch() {
        val html = """
            <html data-template="search_results"><body>
            <h1 class="p-title-value">搜索</h1>
            <div class="p-body-pageContent">
              <div class="contentRow">
                <div class="contentRow-title"><a href="/threads/a.1/">帖子一</a></div>
                <div class="contentRow-snippet">摘要</div>
              </div>
            </div></body></html>
        """.trimIndent()
        val p = ForumParser.parseSimplePage(html, "TA 的主题")
        assertEquals("TA 的主题", p.title)
        assertTrue(p.items.isNotEmpty())
    }

    @Test
    fun parseAccountModeratorRealSample() {
        val normal = ForumParser.parseAccount(readSample("10-account.html"))
        assertFalse(normal.isModerator)

        val mod = ForumParser.parseAccount(readSample("16-mod-home.html"))
        assertTrue(mod.isModerator)
        assertEquals("https://www.minebbs.com/moderatorpanel/", mod.moderatorPanelUrl)
        assertEquals("https://www.minebbs.com/approval-queue/", mod.approvalQueueUrl)
    }

    @Test
    fun parseModeratorPanelRealSample() {
        val p = ForumParser.parseModeratorPanel(readSample("16-mod-panel.html"))
        assertEquals("版主面板", p.title)
        assertEquals(3, p.metrics.size)
        assertEquals("审批队列", p.metrics[0].label)
        assertEquals("https://www.minebbs.com/approval-queue/", p.metrics[0].url)

        assertTrue("应解析侧边栏菜单分组", p.navGroups.size >= 3)
        assertTrue(p.navGroups.any { it.title == "用户数据" })
        assertTrue(p.navGroups.any { it.title == "日志" })
        assertTrue(p.navGroups.flatMap { it.items }.any { it.url.endsWith("/moderatorpanel/moderator-log/") })

        assertTrue("应解析面板区块", p.sections.size >= 3)
        val banned = p.sections.first { it.title.contains("封禁") }
        assertTrue(banned.rows.isNotEmpty())
        assertEquals("编辑封禁", banned.rows[0].actionLabel)
        assertTrue(banned.rows[0].actionUrl.orEmpty().contains("/ban"))

        val warned = p.sections.first { it.title.contains("警告") }
        assertTrue(warned.rows.isNotEmpty())
        assertTrue(warned.rows[0].cells.any { it.first == "警告" })
    }

    @Test
    fun parseApprovalQueueEmptyRealSample() {
        val q = ForumParser.parseApprovalQueue(readSample("16-mod-approval-queue.html"))
        assertEquals("审批队列", q.title)
        assertTrue(q.items.isEmpty())
        assertEquals("目前没有内容等待批准。", q.emptyMessage)
        assertEquals("https://www.minebbs.com/approval-queue/filters", q.filterUrl)
    }

    @Test
    fun parseApprovalQueueWithItems() {
        val html = """
            <html data-template="approval_queue"><body>
            <h1 class="p-title-value">审批队列</h1>
            <div class="p-body-pageContent">
              <form action="/approval-queue/" method="post">
                <input type="hidden" name="_xfToken" value="tok-123">
                <div class="block">
                  <div class="block-container">
                    <div class="message">
                      <div class="message-attribution"><a href="/threads/demo.100/">待审核的测试主题</a><time>5 分钟前</time></div>
                      <div class="message-name"><a class="username" href="/members/u.9/">测试作者</a></div>
                      <div class="bbWrapper">这是需要审核的内容摘要</div>
                      <label><input type="radio" name="queue[thread][100]" value="" checked> 不处理</label>
                      <label><input type="radio" name="queue[thread][100]" value="approve"> 批准</label>
                      <label><input type="radio" name="queue[thread][100]" value="delete"> 删除</label>
                      <input type="text" name="reason[thread][100]">
                    </div>
                  </div>
                </div>
              </form>
            </div></body></html>
        """.trimIndent()
        val q = ForumParser.parseApprovalQueue(html)
        assertEquals("tok-123", q.token)
        assertEquals(1, q.items.size)
        val item = q.items[0]
        assertEquals("queue[thread][100]", item.fieldName)
        assertEquals("待审核的测试主题", item.title)
        assertEquals("主题", item.typeLabel)
        assertEquals("测试作者", item.author)
        assertEquals(3, item.actions.size)
        assertEquals("approve", item.actions[1].value)
        assertEquals("reason[thread][100]", item.reasonFieldName)
    }

    @Test
    fun parseThreadModActionsRealSample() {
        val d = ForumParser.parseThread(readSample("16-mod-thread.html"))
        assertTrue("应提取页面 _xfToken", d.xfToken.isNotBlank())
        assertTrue("应解析主题版主操作菜单", d.modActions.size >= 8)
        val labels = d.modActions.map { it.label }
        assertTrue(labels.contains("编辑主题"))
        assertTrue(labels.contains("删除主题"))
        assertTrue(labels.contains("移动主题"))
        assertTrue(labels.contains("置顶主题"))
        assertTrue(labels.any { it.contains("关闭主题") })

        val stick = d.modActions.first { it.label == "置顶主题" }
        assertTrue(stick.isSwitch)
        assertTrue(stick.url.endsWith("/quick-stick"))

        val firstPost = d.posts.first()
        assertTrue("首楼应解析单帖版主操作", firstPost.modActions.isNotEmpty())
        assertTrue(firstPost.modActions.any { it.label == "删除" && it.url.contains("/delete") })
        assertTrue(firstPost.modActions.any { it.label == "违规警告" && it.url.contains("/warn") })
    }

    @Test
    fun parseGenericFormRadio() {
        val html = """
            <html data-template="thread_delete"><body>
            <h1 class="p-title-value">删除主题</h1>
            <form action="/threads/51487/delete" method="post">
              <input type="hidden" name="_xfToken" value="del-tok">
              <dl class="formRow"><dt><label class="formRow-label">删除类型</label></dt>
                <dd>
                  <label><input type="radio" name="hard_delete" value="0" checked> 从公众视野中移除</label>
                  <label><input type="radio" name="hard_delete" value="1"> 永久删除</label>
                </dd>
              </dl>
              <dl class="formRow"><dt><label class="formRow-label">原因</label></dt>
                <dd><input type="text" name="reason"></dd>
              </dl>
              <button type="submit">删除</button>
            </form></body></html>
        """.trimIndent()
        val f = ForumParser.parseGenericForm(html, "https://www.minebbs.com/threads/51487/delete")
        assertEquals(2, f.fields.size)
        val radio = f.fields[0]
        assertEquals("radio", radio.type)
        assertEquals("hard_delete", radio.name)
        assertEquals("0", radio.value)
        assertEquals(2, radio.options.size)
        assertEquals("永久删除", radio.options[1].label)
    }
}
