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
}
