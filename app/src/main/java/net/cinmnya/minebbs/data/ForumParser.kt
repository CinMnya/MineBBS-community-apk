package net.cinmnya.minebbs.data

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.io.IOException

/**
 * 基于 XenForo 2.3 页面结构的解析器。
 * 每个公开方法都尽量“宽容”：找不到的字段留空，不抛异常；整体结构不对才抛 ParseError。
 */
object ForumParser {

    class ParseError(message: String) : IOException(message)

    fun isForumPage(html: String): Boolean = html.contains("data-template")

    /** 把一小段 HTML 转成纯文本。 */
    fun plainText(html: String?): String = cleanText(Jsoup.parse(html.orEmpty()).text())

    private fun cleanText(s: String?): String =
        (s ?: "").replace(Regex("\\s+"), " ").trim()

    private fun abs(url: String?, base: String): String? {
        val u = url?.trim().orEmpty()
        if (u.isEmpty()) return null
        return when {
            u.startsWith("http://") || u.startsWith("https://") -> u
            u.startsWith("//") -> "https:$u"
            u.startsWith("/") -> base.trimEnd('/') + u
            u.startsWith("data:") || u.startsWith("javascript:") || u.startsWith("#") -> u
            else -> base.trimEnd('/') + "/" + u
        }
    }

    private fun titleWithout(el: Element?, base: String, vararg removeSelectors: String): String {
        if (el == null) return ""
        val c = el.clone()
        for (sel in removeSelectors) {
            c.select(sel).remove()
        }
        return cleanText(c.text())
    }

    private fun cleanBody(wrapper: Element, base: String): String {
        val c = wrapper.clone()
        c.select("script, style, noscript, link, meta, .bbCodeBlock-expandLink, .js-expandLink").remove()
        c.select("img").forEach { img ->
            val src = img.attr("src").trim()
            val dataSrc = img.attr("data-src").trim()
            // 懒加载图片：优先使用 data-src 的真实地址，跳过 data: 占位图
            val candidates = listOf(dataSrc, src).filter { it.isNotBlank() && !it.startsWith("data:") }
            val chosen = candidates.firstOrNull { it.startsWith("http") || it.startsWith("/") || it.startsWith("//") }
                ?: src.ifBlank { dataSrc }
            if (chosen.isNotBlank()) {
                abs(chosen, base)?.let { img.attr("src", it) }
            }
            img.removeAttr("srcset")
            img.removeAttr("loading")
            img.removeAttr("data-src")
        }
        c.allElements.forEach { el ->
            val events = el.attributes().asList().map { it.key }.filter { it.startsWith("on") }
            events.forEach { el.removeAttr(it) }
        }
        c.select("a").forEach { a ->
            val href = a.attr("href").trim()
            if (href.startsWith("javascript:", ignoreCase = true)) {
                a.removeAttr("href")
            } else if (href.isNotBlank()) {
                abs(href, base)?.let { a.attr("href", it) }
            }
        }
        // 关闭美化输出，保留 [MD] 区块里的原始换行（Markdown 语法依赖换行）
        c.ownerDocument()?.outputSettings()?.prettyPrint(false)
        return Markdown.renderMdBlocks(c.html())
    }

    /** 把帖子/私信下方的附件列表转成简单 HTML，拼到正文后面展示。 */
    private fun attachmentListHtml(item: Element): String {
        val box = item.selectFirst(".message-attachments") ?: return ""
        val files = box.select(".attachmentList li.file, .attachmentList > li")
            .ifEmpty { box.select(".attachmentList .file") }
        if (files.isEmpty()) return ""
        val sb = StringBuilder("<div class=\"postAttachments\">")
        for (li in files) {
            val linkEl = li.selectFirst("a.file-name[href], .file-info a[href], a.file-preview[href]")
            val link = abs(linkEl?.attr("href"), BASE).orEmpty()
            val img = li.selectFirst("img[src], img[data-src]")
            val thumb = abs(
                img?.let { it.attr("data-src").ifBlank { it.attr("src") } },
                BASE
            )
            val name = cleanText(
                li.selectFirst(".file-name")?.text()
                    ?: img?.attr("alt").orEmpty()
            ).ifEmpty { "附件" }
            val meta = cleanText(li.selectFirst(".file-meta")?.text())
            val href = link.ifEmpty { thumb.orEmpty() }
            sb.append("<div class=\"attItem\">")
            if (!thumb.isNullOrBlank() && thumb != href) {
                if (href.isNotBlank()) sb.append("<a href=\"").append(escHtml(href)).append("\">")
                sb.append("<img class=\"attThumb\" src=\"").append(escHtml(thumb)).append("\" alt=\"\">")
                if (href.isNotBlank()) sb.append("</a>")
            }
            if (href.isNotBlank()) {
                sb.append("<a class=\"attName\" href=\"").append(escHtml(href)).append("\">")
                    .append(escHtml(name)).append("</a>")
            } else {
                sb.append("<span class=\"attName\">").append(escHtml(name)).append("</span>")
            }
            if (meta.isNotEmpty()) {
                sb.append("<span class=\"attMeta\">").append(escHtml(meta)).append("</span>")
            }
            sb.append("</div>")
        }
        sb.append("</div>")
        return sb.toString()
    }

    private fun escHtml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    // ------------------------------------------------------------------ 首页

    fun parseHome(html: String): HomeData {
        val doc = Jsoup.parse(html, BASE)
        if (doc.selectFirst("[data-template]") == null) {
            throw ParseError("不是论坛页面")
        }

        val carousel = doc.select("[data-widget-key=forum_slide] .swiper-slide").mapNotNull { slide ->
            val a = slide.select("a").firstOrNull { it.selectFirst("img") != null } ?: return@mapNotNull null
            val img = a.selectFirst("img") ?: return@mapNotNull null
            val rawSrc = listOf(img.attr("data-src"), img.attr("src"))
                .firstOrNull { it.isNotBlank() && !it.startsWith("data:") }
                ?: return@mapNotNull null
            val src = abs(rawSrc, BASE) ?: return@mapNotNull null
            CarouselItem(image = src, link = abs(a.attr("href"), BASE).orEmpty())
        }.distinctBy { it.image }

        val featured = doc.select("[data-widget-key=featured_content] .carousel-item").mapNotNull { item ->
            val a = item.selectFirst(".contentRow-title a") ?: return@mapNotNull null
            val minor = item.selectFirst(".contentRow-minor")
            val parts = minor?.select("li")?.map { cleanText(it.text()) }.orEmpty()
            val timeText = minor?.selectFirst("time")?.text()?.let { cleanText(it) }
            val reply = parts.firstOrNull { it.startsWith("回复") }
                ?.replace(Regex("回复[:：]\\s*"), "")?.trim()
            val link = abs(a.attr("href"), BASE).orEmpty()
            val rating = item.selectFirst(".ratingStars")?.attr("title")
                ?.replace("星", "")?.trim()?.takeIf { it.isNotEmpty() && it != "0.00" && it != "0" }
            FeaturedItem(
                title = cleanText(a.text()),
                link = link,
                excerpt = cleanText(item.selectFirst(".contentRow-lesser")?.text().orEmpty()).take(120),
                author = minor?.selectFirst(".username")?.text()?.let { cleanText(it) },
                date = timeText,
                replies = reply,
                icon = abs(item.selectFirst(".contentRow-figure img")?.attr("src"), BASE),
                isResource = link.contains("/resources/"),
                rating = rating
            )
        }

        val categories = doc.select(".block--category").mapIndexedNotNull { idx, block ->
            val header = block.selectFirst(".block-header") ?: return@mapIndexedNotNull null
            val title = cleanText(header.selectFirst("a")?.text() ?: header.text())
            val desc = header.selectFirst(".block-desc")?.text()?.let { cleanText(it) }
            val body = block.selectFirst(".block-body") ?: return@mapIndexedNotNull null
            val nodes = body.children().filter { it.hasClass("node") }.mapNotNull { node ->
                val titleEl = node.selectFirst(".node-title a") ?: return@mapNotNull null
                val extra = node.selectFirst(".node-extra")
                val stats = node.selectFirst(".node-stats")?.let { s ->
                    s.select("dl").joinToString(" · ") { dl -> cleanText(dl.text()) }.ifEmpty { null }
                }
                val iconClass = node.selectFirst(".node-icon i")?.className().orEmpty()
                val faIcon = Regex("""(?:^|\s)fa-([a-z][a-z0-9-]*)""").findAll(iconClass)
                    .map { it.groupValues[1] }
                    .firstOrNull { it !in setOf("xf", "solid", "regular", "light", "thin", "duotone") }
                HomeNode(
                    id = "cat-$idx-" + cleanText(titleEl.text()) + "-" + titleEl.attr("href"),
                    title = cleanText(titleEl.text()),
                    url = abs(titleEl.attr("href"), BASE).orEmpty(),
                    description = node.selectFirst(".node-description")?.text()?.let { cleanText(it) },
                    stats = stats,
                    latestTitle = extra?.selectFirst(".node-extra-title")?.let {
                        cleanText(it.clone().apply { select(".label, .label-append").remove() }.text())
                    },
                    latestUrl = abs(extra?.selectFirst(".node-extra-title")?.attr("href"), BASE),
                    latestAuthor = extra?.selectFirst(".username")?.text()?.let { cleanText(it) },
                    latestDate = extra?.selectFirst("time")?.text()?.let { cleanText(it) },
                    avatar = abs(extra?.selectFirst("img")?.attr("src"), BASE),
                    isCategory = node.hasClass("node--category"),
                    icon = faIcon
                )
            }
            HomeCategory(id = "cat-$idx", title = title, description = desc, nodes = nodes)
        }.filter { it.nodes.isNotEmpty() }

        val latest = doc.select("[data-widget-key=thread] .block-row").mapNotNull { row ->
            val main = row.selectFirst(".contentRow-main") ?: return@mapNotNull null
            val titleLink = main.children().firstOrNull { it.tagName() == "a" } ?: return@mapNotNull null
            val prefix = titleLink.selectFirst(".label")?.text()?.let { cleanText(it) }
            val title = cleanText(
                titleLink.clone().apply { select(".label, .label-append").remove() }.text()
            )
            val ul = main.selectFirst(".contentRow-minor ul")
            val lis = ul?.select("li")?.map { cleanText(it.text()) }.orEmpty()
            val timeText = ul?.selectFirst("time")?.text()?.let { cleanText(it) }
            val replyText = lis.firstOrNull { it.startsWith("回复") }
            val author = lis.firstOrNull { it != timeText && !it.startsWith("回复") }
            LatestThread(
                title = title,
                url = abs(titleLink.attr("href"), BASE).orEmpty(),
                prefix = prefix,
                author = author,
                date = timeText,
                replies = replyText?.replace(Regex("回复[:：]\\s*"), "")?.trim(),
                forum = main.select("a[href^='/forums/']").firstOrNull()?.text()?.let { cleanText(it) },
                avatar = abs(row.selectFirst("img")?.attr("src"), BASE)
            )
        }

        val latestResources = doc.select("[data-widget-key=xfrm_forum_overview_new_resources] li.block-row").mapNotNull { row ->
            val main = row.selectFirst(".contentRow-main") ?: return@mapNotNull null
            val titleLink = main.children().firstOrNull { it.tagName() == "a" } ?: return@mapNotNull null
            val labels = titleLink.select(".label, .resTag").map { cleanText(it.text()) }.filter { it.isNotEmpty() }
            val title = cleanText(
                titleLink.clone().apply { select(".label, .resTag, .label-append").remove() }.text()
            )
            if (title.isEmpty()) return@mapNotNull null
            val author = main.select(".contentRow-minor li").filter { it.selectFirst("time") == null }
                .map { cleanText(it.text()) }.firstOrNull { it.isNotEmpty() }
            LatestResource(
                title = title,
                url = abs(titleLink.attr("href"), BASE).orEmpty(),
                icon = abs(row.selectFirst(".contentRow-figure img")?.attr("src"), BASE),
                labels = labels,
                blurb = main.selectFirst(".contentRow-lesser")?.text()?.let { cleanText(it) }?.takeIf { it.isNotEmpty() },
                author = author,
                date = main.selectFirst("time")?.text()?.let { cleanText(it) }
            )
        }

        val latestReplies = doc.select("[data-widget-key=post] li.block-row").mapNotNull { row ->
            val main = row.selectFirst(".contentRow-main") ?: return@mapNotNull null
            val titleLink = main.children().firstOrNull { it.tagName() == "a" } ?: return@mapNotNull null
            val prefix = titleLink.selectFirst(".label")?.text()?.let { cleanText(it) }
            val title = cleanText(
                titleLink.clone().apply { select(".label, .label-append").remove() }.text()
            )
            if (title.isEmpty()) return@mapNotNull null
            val author = main.select(".contentRow-minor li").filter { it.selectFirst("time") == null }
                .map { cleanText(it.text()) }.firstOrNull { it.isNotEmpty() }
            LatestThread(
                title = title,
                url = abs(titleLink.attr("href"), BASE).orEmpty().replace(Regex("/(unread|latest)/?$"), "/"),
                prefix = prefix,
                author = author,
                date = main.selectFirst("time")?.text()?.let { cleanText(it) },
                replies = null,
                forum = main.select("a[href^='/forums/']").lastOrNull()?.text()?.let { cleanText(it) },
                avatar = abs(row.selectFirst("img")?.attr("src"), BASE)
            )
        }

        val featuredUrl = abs(
            doc.selectFirst("[data-widget-key=featured_content] .carousel-footer a[href]")?.attr("href"),
            BASE
        )

        val carouselApplyUrl = abs(
            doc.selectFirst("[data-widget-key=forum_slide] a.apply_button[href]")?.attr("href"),
            BASE
        )

        return HomeData(
            carousel = carousel,
            featured = featured,
            categories = categories,
            latestThreads = latest,
            latestResources = latestResources,
            latestReplies = latestReplies,
            sign = parseDailySign(html),
            featuredUrl = featuredUrl,
            carouselApplyUrl = carouselApplyUrl
        )
    }

    /** 解析首页的「每日签到」组件（站点的 mjc 签到插件）。找不到组件时返回 null。 */
    fun parseDailySign(html: String): DailySign? {
        val doc = Jsoup.parse(html, BASE)
        val widget = doc.selectFirst("[data-widget-key=daily_sign]") ?: return null
        val text = cleanText(widget.text())
        val formEl = widget.selectFirst("form.mjc-signin-form")
            ?: widget.selectFirst("form.mjc-clock-form")
            ?: widget.selectFirst("form")
        val signed = widget.selectFirst(".mjc-signed-message") != null ||
            text.contains("签到已完成") || text.contains("今日已签到") || text.contains("今日签到完成") ||
            (text.contains("已签到") && formEl == null)
        val todayCount = widget.selectFirst(".mjc-sub-message")?.text()?.let { s ->
            Regex("""(\d+)""").find(s)?.groupValues?.get(1)
        }
        var signDays: String? = null
        var monthReward: String? = null
        widget.select(".mjc-stat-list li").forEach { li ->
            val label = cleanText(li.selectFirst(".mjc-stat-label")?.text())
            val value = cleanText(li.selectFirst(".mjc-stat-value")?.text())
            if (label.contains("签到次数") || label.contains("累计")) signDays = value
            if (label.contains("本月") || label.contains("奖励")) monthReward = value
        }
        val form = formEl?.let { f ->
            val inputs = f.select("input[name]")
            val hidden = linkedMapOf<String, String>()
            inputs.filter { it.attr("type").equals("hidden", true) }.forEach { inp ->
                val n = inp.attr("name")
                if (n.isNotBlank()) hidden[n] = inp.attr("value")
            }
            val token = hidden["_xfToken"] ?: f.selectFirst("input[name=_xfToken]")?.attr("value").orEmpty()
            hidden.remove("_xfToken")
            val action = abs(f.attr("action").ifBlank { "/" }, BASE) ?: "$BASE/"
            SignForm(action = action, token = token, hidden = hidden)
        }
        val message = cleanText(
            widget.selectFirst(".mjc-main-message")?.text()
                ?: widget.selectFirst(".mjc-signin-prompt")?.text().orEmpty()
        ).takeIf { it.isNotEmpty() }
        return DailySign(
            signed = signed,
            todayCount = todayCount,
            signDays = signDays,
            monthReward = monthReward,
            message = message,
            form = if (signed) null else form
        )
    }

    // ------------------------------------------------------------------ 版块

    fun parseForum(html: String): ForumData {
        val doc = Jsoup.parse(html, BASE)
        val threadItems = doc.select(".structItem--thread")
        val nodeItems = doc.select(".p-body-pageContent .node, .nodeList .node, .block-body > .node")
            .filter { it.selectFirst(".node-title a[href]") != null }
            .distinctBy { it.selectFirst(".node-title a[href]")?.attr("href") }
        val titleEl = doc.selectFirst(".p-title-value") ?: doc.selectFirst(".p-body-header .p-title")
        if (threadItems.isEmpty() && nodeItems.isEmpty() && titleEl == null) {
            throw ParseError("版块页面结构无法识别")
        }
        val title = (titleEl?.let { titleWithout(it, BASE, ".label", ".label-append", "a.button") }
            ?.takeIf { it.isNotEmpty() }
            ?: cleanText(titleEl?.text().orEmpty()).takeIf { it.isNotEmpty() }
            ?: doc.title().substringBefore(" | ").trim())
        val description = doc.selectFirst(".p-description")?.text()?.let { cleanText(it) }
            ?.takeIf { it.isNotEmpty() }

        val nodes = nodeItems.mapIndexedNotNull { idx, node ->
            val titleA = node.selectFirst(".node-title a[href]") ?: return@mapIndexedNotNull null
            val nodeTitle = cleanText(titleA.text())
            if (nodeTitle.isEmpty()) return@mapIndexedNotNull null
            val extra = node.selectFirst(".node-extra")
            val stats = node.selectFirst(".node-stats")?.let { st ->
                st.select("dl").joinToString(" · ") { dl -> cleanText(dl.text()) }.ifEmpty { null }
            }
            val extraTitleEl = extra?.selectFirst(".node-extra-title")
            HomeNode(
                id = "forum-node-$idx-" + nodeTitle + "-" + titleA.attr("href"),
                title = nodeTitle,
                url = abs(titleA.attr("href"), BASE).orEmpty(),
                description = node.selectFirst(".node-description")?.text()?.let { cleanText(it) }
                    ?.takeIf { it.isNotEmpty() },
                stats = stats,
                latestTitle = extraTitleEl?.let {
                    cleanText(it.clone().apply { select(".label, .label-append").remove() }.text())
                }?.takeIf { it.isNotEmpty() },
                latestUrl = abs(extraTitleEl?.attr("href"), BASE),
                latestAuthor = extra?.selectFirst(".username")?.text()?.let { cleanText(it) },
                latestDate = extra?.selectFirst("time")?.text()?.let { cleanText(it) },
                avatar = abs(
                    extra?.selectFirst("img")?.attr("src"),
                    BASE
                ) ?: abs(node.selectFirst(".node-icon img")?.attr("src"), BASE),
                isCategory = node.hasClass("node--category")
            )
        }

        val threads = threadItems.mapNotNull { item ->
            val titleWrap = item.selectFirst(".structItem-title") ?: return@mapNotNull null
            val link = titleWrap.select("a").lastOrNull { !it.hasClass("labelLink") } ?: return@mapNotNull null
            val prefix = titleWrap.selectFirst(".label")?.text()?.let { cleanText(it) }
            val stats = mutableMapOf<String, String>()
            item.select(".structItem-cell--meta dl").forEach { dl ->
                val k = cleanText(dl.selectFirst("dt")?.text())
                val v = cleanText(dl.selectFirst("dd")?.text())
                if (k.isNotEmpty()) stats[k] = v
            }
            val dateEl = item.selectFirst(".structItem-minor time")
            ThreadSummary(
                title = cleanText(link.clone().apply { select(".label").remove() }.text()),
                url = abs(link.attr("href"), BASE).orEmpty(),
                prefix = prefix,
                author = item.selectFirst(".structItem-minor .username")?.text()?.let { cleanText(it) },
                date = dateEl?.let { cleanText(it.text()) },
                replies = stats["回复"],
                views = stats["查看"],
                sticky = item.hasClass("structItem--sticky") || item.selectFirst(".structItem-status--sticky") != null,
                avatar = abs(item.selectFirst(".structItem-cell--icon img")?.attr("src"), BASE),
                deleted = item.hasClass("is-deleted") || item.selectFirst(".structItem-status--deleted") != null
            )
        }

        return ForumData(
            title = title,
            description = description,
            threads = threads,
            nextPageUrl = doc.selectFirst("a.pageNav-jump--next")?.attr("href")?.let { abs(it, BASE) },
            nodes = nodes,
            isCategory = threads.isEmpty() && nodes.isNotEmpty()
        )
    }

    // ------------------------------------------------------------------ 帖子

    private fun extractAuthorUrl(el: Element): String? {
        val href = el.selectFirst(".message-name a.username[href]")?.attr("href")
            ?: el.selectFirst(".message-cell--user .message-avatar a[href*='/members/']")?.attr("href")
            ?: el.selectFirst(".message-attribution a.username[href]")?.attr("href")
            ?: el.selectFirst("a.username[href*='/members/']")?.attr("href")
            ?: el.selectFirst(".message-avatar a[href*='/members/']")?.attr("href")
        return href?.takeIf { it.isNotBlank() }?.let { abs(it, BASE) }
    }

    fun parseThread(html: String): ThreadData {
        val doc = Jsoup.parse(html, BASE)
        val titleEl = doc.selectFirst(".p-title-value")
        if (titleEl == null && doc.selectFirst("article.message") == null) {
            throw ParseError("帖子页面结构无法识别")
        }
        val prefix = titleEl?.selectFirst(".label")?.text()?.let { cleanText(it) }
        val title = titleWithout(titleEl, BASE, ".label", ".label-append", ".u-muted")

        val posts = doc.select("article.message").mapNotNull { item ->
            val wrapper = item.selectFirst(".message-body .bbWrapper")
                ?: item.selectFirst(".message-body") ?: return@mapNotNull null
            val author = item.attr("data-author").ifBlank {
                item.selectFirst(".message-name .username")?.text().orEmpty()
            }
            val floor = item.select(".message-attribution-opposite a")
                .map { cleanText(it.text()) }
                .firstOrNull { it.startsWith("#") }
            val timeText = item.selectFirst(".message-attribution time")?.text()?.let { cleanText(it) }
            val avatar = abs(
                item.selectFirst(".message-cell--user .message-avatar img")?.attr("src")
                    ?: item.selectFirst(".message-cell--user img.avatar")?.attr("src"),
                BASE
            )
            val userTitle = item.selectFirst(".userTitle")?.text()?.let { cleanText(it) }
            val reactions = item.selectFirst(".reactionsBar")?.let { bar ->
                val t = cleanText(bar.text())
                if (t.isEmpty()) null else t.take(80)
            }
            val postModActions = item.select(".actionBar-set--internal a.actionBar-action--menuItem[href]").mapNotNull { a ->
                val href = abs(a.attr("href"), BASE) ?: return@mapNotNull null
                val label = cleanText(a.text())
                if (label.isEmpty()) return@mapNotNull null
                ModAction(
                    label = label,
                    url = href,
                    isSwitch = a.attr("data-xf-click") == "switch",
                    isOverlay = a.attr("data-xf-click") == "overlay"
                )
            }.distinctBy { it.url }
            val postDeletedNotice = item.selectFirst(".messageNotice--deleted")
                ?.let { cleanText(it.text()) }?.takeIf { it.isNotEmpty() }
                ?: if (item.hasClass("is-deleted")) "此楼层已被删除" else null
            Post(
                id = item.attr("data-content").ifBlank { item.id() },
                author = cleanText(author),
                avatar = avatar,
                userTitle = userTitle,
                date = timeText,
                floor = floor,
                bodyHtml = cleanBody(wrapper, BASE) + attachmentListHtml(item),
                reactions = reactions,
                isStarter = item.hasClass("message-threadStarterPost"),
                modActions = postModActions,
                authorUrl = extractAuthorUrl(item),
                deletedNotice = postDeletedNotice
            )
        }
        if (posts.isEmpty()) {
            throw ParseError("没有解析到帖子内容")
        }
        val id = doc.selectFirst("html")?.attr("data-content-key")?.substringAfterLast("-") ?: ""
        val starter = posts.firstOrNull { it.isStarter } ?: posts.first()
        val threadModActions = parseThreadModActions(doc)
        val xfToken = doc.selectFirst("input[name=_xfToken]")?.attr("value")
            ?: doc.selectFirst("html")?.attr("data-csrf")
            ?: ""
        val deletedNotice = doc.selectFirst(".blockStatus-message--deleted")
            ?.let { cleanText(it.text()) }?.takeIf { it.isNotEmpty() }
        val prevPageUrl = doc.selectFirst("a.pageNav-jump--prev")?.attr("href")?.let { abs(it, BASE) }
        val nextPageUrl = doc.selectFirst("a.pageNav-jump--next")?.attr("href")?.let { abs(it, BASE) }
        val pageNums = doc.select(".pageNav-main .pageNav-page a").mapNotNull { cleanText(it.text()).toIntOrNull() }
        val currentPageEl = doc.selectFirst(".pageNav-main .pageNav-page--current a")?.text()?.let { cleanText(it).toIntOrNull() }
        val simplePage = doc.selectFirst(".pageNavSimple-el--current")?.text()?.let { cleanText(it) }
        val simpleMatch = simplePage?.let { Regex("""(\d+)\s*/\s*(\d+)""").find(it) }
        val currentPage = currentPageEl
            ?: simpleMatch?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?: 1
        val totalPages = maxOf(
            pageNums.maxOrNull() ?: 1,
            simpleMatch?.groupValues?.getOrNull(2)?.toIntOrNull() ?: 1,
            currentPage,
            if (nextPageUrl != null) currentPage + 1 else 1
        )
        return ThreadData(
            id = id,
            title = title.ifEmpty { cleanText(doc.title()) },
            prefix = prefix,
            author = starter.author,
            date = starter.date,
            posts = posts,
            nextPageUrl = nextPageUrl,
            modActions = threadModActions,
            xfToken = xfToken,
            authorUrl = starter.authorUrl,
            authorAvatar = starter.avatar,
            deletedNotice = deletedNotice,
            prevPageUrl = prevPageUrl,
            currentPage = currentPage,
            totalPages = totalPages
        )
    }

    private fun parseThreadModActions(doc: Document): List<ModAction> {
        val result = mutableListOf<ModAction>()
        val seen = mutableSetOf<String>()
        val modPathRegex = Regex("""/(?:threads/[^/?#]+/(?:edit|change-type|quick-close|quick-stick|feature|delete|move|reply-bans|moderator-actions|manage-tags)|moderatorpanel/thread-warnings/)""")
        for (menu in doc.select(".p-body-main .menu-content")) {
            val links = menu.select("a.menu-linkRow[href]")
            if (links.none { modPathRegex.containsMatchIn(it.attr("href")) }) continue
            for (a in links) {
                val rawHref = a.attr("href").trim()
                if (rawHref.isEmpty() || !modPathRegex.containsMatchIn(rawHref)) continue
                val url = abs(rawHref, BASE) ?: continue
                if (!seen.add(url)) continue
                val label = cleanText(a.text())
                if (label.isEmpty()) continue
                result.add(
                    ModAction(
                        label = label,
                        url = url,
                        isSwitch = a.attr("data-xf-click") == "switch",
                        isOverlay = a.attr("data-xf-click") == "overlay"
                    )
                )
            }
        }
        return result
    }

    // ------------------------------------------------------------------ 资源列表

    fun parseResourceList(html: String): ResourceListData {
        val doc = Jsoup.parse(html, BASE)
        if (doc.selectFirst("[data-template]") == null) {
            throw ParseError("不是论坛页面")
        }
        val items = doc.select(".structItem--resource").mapNotNull { item ->
            val titleWrap = item.selectFirst(".structItem-title") ?: return@mapNotNull null
            val link = titleWrap.select("a").lastOrNull { !it.hasClass("labelLink") } ?: return@mapNotNull null
            val price = titleWrap.selectFirst(".label--primary")?.let { cleanText(it.text()) }
            val labels = titleWrap.select(".label").map { cleanText(it.text()) }
                .filter { it.isNotEmpty() && (price == null || it != price) }
            val rating = item.selectFirst(".ratingStars")?.attr("title")
                ?.replace("星", "")?.trim()?.let { if (it == "0.00" || it == "0") null else it }
            val ratingCount = item.selectFirst(".ratingStarsRow-text")?.let { cleanText(it.text()) }
                ?.let { if (it.startsWith("0 ")) null else it }
            ResourceSummary(
                title = cleanText(link.clone().apply { select(".label, .label-append").remove() }.text()),
                url = abs(link.attr("href"), BASE).orEmpty(),
                icon = abs(item.selectFirst(".structItem-cell--icon a[href^='/resources/'] img")?.attr("src"), BASE),
                labels = labels,
                price = price,
                version = titleWrap.selectFirst(".u-muted")?.text()?.let { cleanText(it) },
                author = item.selectFirst(".structItem-minor .username")?.text()?.let { cleanText(it) },
                category = item.selectFirst(".structItem-minor a[href*='/resources/categories/']")
                    ?.text()?.let { cleanText(it) },
                blurb = item.selectFirst(".structItem-resourceTagLine")?.text()?.let { cleanText(it) },
                rating = rating,
                ratingCount = ratingCount,
                downloads = item.selectFirst(".structItem-metaItem--downloads dd")?.text()?.let { cleanText(it) },
                updated = item.selectFirst(".structItem-metaItem--lastUpdate time")?.text()?.let { cleanText(it) }
            )
        }
        val featured = doc.select("[data-widget-key=xfrm_list_featured_resources] .carousel-item").mapNotNull { item ->
            val a = item.selectFirst(".contentRow-title a") ?: return@mapNotNull null
            val url = abs(a.attr("href"), BASE) ?: return@mapNotNull null
            val rating = item.selectFirst(".ratingStars")?.attr("title")
                ?.replace("星", "")?.trim()?.takeIf { it.isNotEmpty() && it != "0.00" && it != "0" }
            FeaturedResource(
                title = cleanText(a.text()),
                url = url,
                icon = abs(item.selectFirst(".contentRow-figure img")?.attr("src"), BASE),
                blurb = item.selectFirst(".contentRow-lesser")?.text()?.let { cleanText(it) }?.takeIf { it.isNotEmpty() },
                author = item.selectFirst(".contentRow-minor .username")?.text()?.let { cleanText(it) },
                date = item.selectFirst("time")?.text()?.let { cleanText(it) },
                rating = rating
            )
        }.distinctBy { it.url }

        val categories = doc.select(".categoryList-link[href]").mapNotNull { a ->
            val url = abs(a.attr("href"), BASE) ?: return@mapNotNull null
            val row = a.parent()
            val count = row?.selectFirst(".categoryList-label")?.text()?.let { cleanText(it) }
                ?.takeIf { it.isNotEmpty() }
            val depth = (a.parents().count { it.hasClass("categoryList") } - 1).coerceAtLeast(0)
            ResourceCategory(
                title = cleanText(a.text()),
                url = url,
                count = count,
                depth = depth
            )
        }.distinctBy { it.url }

        val postUrl = abs(
            doc.selectFirst(".p-title-pageAction a[href*='/resources/add']")?.attr("href")
                ?: doc.selectFirst("a[href='/resources/add']")?.attr("href"),
            BASE
        )

        return ResourceListData(
            items = items,
            nextPageUrl = doc.selectFirst("a.pageNav-jump--next")?.attr("href")?.let { abs(it, BASE) },
            title = cleanText(doc.selectFirst(".p-title-value")?.text()).ifEmpty { "资源" },
            featured = featured,
            categories = categories,
            postUrl = postUrl
        )
    }

    // ------------------------------------------------------------------ 资源详情

    fun parseResource(html: String): ResourceData {
        val doc = Jsoup.parse(html, BASE)
        val header = doc.selectFirst(".p-body-header")
        val titleEl = header?.selectFirst(".p-title-value") ?: doc.selectFirst(".p-title-value")
        if (titleEl == null) {
            throw ParseError("资源页面结构无法识别")
        }
        val prefix = titleEl.selectFirst(".label")?.text()?.let { cleanText(it) }
        val version = titleEl.selectFirst(".u-muted")?.text()?.let { cleanText(it) }
        val title = titleWithout(titleEl, BASE, ".label", ".label-append", ".u-muted")
        val icon = abs(header?.selectFirst(".contentRow-figure img, .avatar img")?.attr("src"), BASE)
        val desc = header?.selectFirst(".p-description")
        val authorLink = desc?.selectFirst("a.username[href]") ?: desc?.selectFirst(".username")
        val author = authorLink?.text()?.let { cleanText(it) }
        val authorUrl = authorLink?.attr("href")?.takeIf { it.isNotBlank() }?.let { abs(it, BASE) }
        val authorUserId = authorLink?.attr("data-user-id")?.takeIf { it.isNotBlank() }
        val authorAvatar = run {
            val byId = authorUserId?.let { uid ->
                doc.selectFirst("a.avatar[data-user-id='$uid'] img[src]")?.attr("src")
                    ?: doc.selectFirst("img.avatar-u$uid-s[src], img.avatar-u$uid-m[src], img.avatar-u$uid-l[src]")?.attr("src")
            }
            val byHref = if (byId.isNullOrBlank() && !authorUrl.isNullOrBlank()) {
                doc.select("a.avatar[href] img[src]").firstOrNull { img ->
                    val a = img.parent() ?: return@firstOrNull false
                    abs(a.attr("href"), BASE)?.trimEnd('/') == authorUrl.trimEnd('/')
                }?.attr("src")
            } else {
                null
            }
            abs(byId ?: byHref, BASE)
        }
        val created = desc?.selectFirst("time")?.text()?.let { cleanText(it) }
        val tags = desc?.select("a.tagItem")?.map { cleanText(it.text()) }
            ?.filter { it.isNotEmpty() }?.distinct().orEmpty()
        val fields = doc.select(".resourceBody-fields dl").mapNotNull { dl ->
            val n = dl.selectFirst("dt")?.text()?.let { cleanText(it) } ?: return@mapNotNull null
            val v = dl.selectFirst("dd")?.text()?.let { cleanText(it) } ?: ""
            ResourceField(n, v)
        }
        val bodyEl = doc.selectFirst(".resourceBody .bbWrapper") ?: doc.selectFirst(".resourceBody")
        val bodyHtml = if (bodyEl != null) cleanBody(bodyEl, BASE) else ""
        val downloadA = header?.selectFirst(".p-title-pageAction a.button")
            ?: doc.selectFirst("a[href*='/download']")
        val discussA = doc.select("a[href^='/threads/']").firstOrNull {
            val t = it.text()
            t.contains("参与讨论") || t.trim() == "讨论"
        }
        val id = doc.selectFirst("html")?.attr("data-content-key")?.substringAfterLast("-") ?: ""
        return ResourceData(
            id = id,
            title = title,
            prefix = prefix,
            version = version,
            icon = icon,
            author = author,
            created = created,
            tags = tags,
            fields = fields,
            bodyHtml = bodyHtml,
            downloadUrl = downloadA?.attr("href")?.let { abs(it, BASE) },
            downloadLabel = downloadA?.let { cleanText(it.text()) }?.takeIf { it.isNotEmpty() },
            discussUrl = discussA?.attr("href")?.let { abs(it, BASE) },
            authorUrl = authorUrl,
            authorAvatar = authorAvatar
        )
    }


    // ------------------------------------------------------------------ 登录 / 账户 / 消息

    fun parseLoginForm(html: String): LoginForm {
        val doc = Jsoup.parse(html, BASE)
        val form = doc.selectFirst("form[action*='/login/login']") ?: doc.selectFirst("form[action*='login']")
        val scope: Element = form ?: doc
        val token = scope.selectFirst("input[name=_xfToken]")?.attr("value")
            ?: doc.selectFirst("input[name=_xfToken]")?.attr("value").orEmpty()
        val captchaSelector = ".captcha, [data-xf-init*=captcha], .g-recaptcha, .h-captcha, .cf-turnstile, iframe[src*=captcha], iframe[src*=turnstile]"
        val hasCaptcha = scope.selectFirst(captchaSelector) != null ||
            doc.selectFirst("iframe[src*=captcha], iframe[src*=turnstile], .cf-turnstile") != null

        val page = doc.selectFirst(".p-body-pageContent") ?: doc
        val providerNames = listOf("通行密钥", "GitHub", "Microsoft", "Gitee", "微博", "BiliBili", "Modrinth")
        val providers = page.select("a[href]").mapNotNull { a ->
            val label = cleanText(a.text()).replace(" ", "")
            val matched = providerNames.firstOrNull { name ->
                label.equals(name.replace(" ", ""), ignoreCase = true) ||
                    (name.equals("GitHub", true) && label.contains("github", true)) ||
                    (name.equals("Microsoft", true) && label.contains("microsoft", true)) ||
                    (name.equals("Modrinth", true) && label.contains("modrinth", true)) ||
                    (name.equals("BiliBili", true) && label.contains("bilibili", true)) ||
                    (name.equals("Gitee", true) && label.contains("gitee", true))
            } ?: return@mapNotNull null
            val href = abs(a.attr("href"), BASE) ?: return@mapNotNull null
            if (href.startsWith("javascript:", ignoreCase = true)) return@mapNotNull null
            LoginLink(label = matched, url = href)
        }.distinctBy { it.label + "|" + it.url }

        val registerUrl = page.select("a[href]").firstOrNull { a ->
            val href = a.attr("href")
            val text = cleanText(a.text())
            href.contains("/register") || (text.contains("注册") && (href.contains("register") || href.contains("login")))
        }?.let { abs(it.attr("href"), BASE) }

        val resetLinks = page.select("a[href]").mapNotNull { a ->
            val text = cleanText(a.text())
            val href = abs(a.attr("href"), BASE) ?: return@mapNotNull null
            val isReset = text.contains("重置密码") || href.contains("lost-password") ||
                href.contains("password-reset") || href.contains("forgot")
            if (!isReset) return@mapNotNull null
            LoginLink(label = text.ifEmpty { "找回密码" }.take(12), url = href)
        }.distinctBy { it.url }

        return LoginForm(
            token = token,
            hasCaptcha = hasCaptcha,
            providers = providers,
            registerUrl = registerUrl,
            resetLinks = resetLinks
        )
    }

    /** 从登录失败页面里取站点返回的错误提示。 */
    fun loginError(html: String): String? {
        val doc = Jsoup.parse(html, BASE)
        val el = doc.selectFirst(".blockMessage--error")
            ?: doc.selectFirst(".formRow-error")
            ?: doc.selectFirst(".flashMessage--error")
            ?: doc.selectFirst(".alert--error")
        return cleanText(el?.text()).takeIf { it.isNotEmpty() }?.take(200)
    }

    private fun twoStepProviderName(id: String, fallback: String): String {
        val known = when (id.lowercase()) {
            "totp" -> "验证器应用"
            "email" -> "邮箱验证码"
            "backup" -> "备份代码"
            "authy" -> "Authy"
            else -> ""
        }
        return known.ifEmpty { fallback.ifBlank { id } }
    }

    private fun isWebOnlyTwoStepProvider(id: String, label: String): Boolean {
        val key = (id + " " + label).lowercase()
        return key.contains("passkey") || key.contains("webauthn") || key.contains("fido") ||
            key.contains("security key") || key.contains("security_key") ||
            label.contains("通行密钥") || label.contains("安全密钥")
    }

    fun isTwoStepPage(html: String, pageUrl: String = ""): Boolean {
        if (pageUrl.contains("/login/two-step") || pageUrl.contains("/login/two_step")) return true
        return html.contains("data-template=\"login_two_step\"") ||
            html.contains("data-template=\"two_step\"") ||
            html.contains("data-template=\"two_step_")
    }

    /**
     * 解析 XenForo 的两步验证页（login_two_step）。
     * 标准页面结构：顶部是验证方式的 tab 链接（?provider=totp/email/backup），
     * 下面是一个 POST 到 /login/two-step 的表单，含 confirm、provider、remember、_xfRedirect 隐藏字段，
     * 一个 code 输入框和一个 trust 复选框。
     * 解析不了或需要通行密钥等网页能力时，把 requiresWeb 置为 true，由页面提示改用网页。
     */
    fun parseTwoStep(html: String, pageUrl: String = ""): TwoStepChallenge? {
        val doc = Jsoup.parse(html, BASE)
        val content = doc.selectFirst(".p-body-pageContent") ?: doc.body() ?: return null
        val form = doc.selectFirst("form[action*='two-step']")
        val title = cleanText(doc.title())
        val looksLike = isTwoStepPage(html, pageUrl) || form != null ||
            title.contains("两步验证") || title.contains("Two-step verification", true)
        if (!looksLike || form == null) return null

        val action = abs(form.attr("action"), BASE) ?: "$BASE/login/two-step"
        val token = form.selectFirst("input[name=_xfToken]")?.attr("value")
            ?: doc.selectFirst("input[name=_xfToken]")?.attr("value").orEmpty()

        val hidden = linkedMapOf<String, String>()
        form.select("input[type=hidden][name]").forEach { el ->
            val name = el.attr("name")
            if (name.isNotBlank() && name != "_xfToken" && name !in hidden) {
                hidden[name] = el.attr("value")
            }
        }

        val providerQuery = Regex("[?&]provider=([^&#]+)").find(pageUrl)?.groupValues?.get(1)
        val tabProviders = content.select("a[href]").mapNotNull { a ->
            val href = abs(a.attr("href"), BASE) ?: return@mapNotNull null
            if (!href.contains("two-step") && !href.contains("two_step")) return@mapNotNull null
            val id = Regex("[?&]provider=([^&#]+)").find(href)?.groupValues?.get(1)
                ?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val label = twoStepProviderName(id, cleanText(a.text()))
            TwoStepProvider(
                id = id,
                label = label,
                webOnly = isWebOnlyTwoStepProvider(id, label),
                active = a.hasClass("is-active"),
                link = href
            )
        }.distinctBy { it.id }

        val formProviders = mutableListOf<TwoStepProvider>()
        form.select("input[type=radio][name=provider]").forEach { el ->
            val id = el.attr("value").takeIf { it.isNotBlank() } ?: return@forEach
            val labelEl = if (el.id().isNotBlank()) form.selectFirst("label[for=\"${el.id()}\"]") else null
            val label = twoStepProviderName(id, cleanText(labelEl?.text() ?: el.parent()?.text()))
            formProviders.add(
                TwoStepProvider(
                    id = id,
                    label = label,
                    webOnly = isWebOnlyTwoStepProvider(id, label),
                    active = el.hasAttr("checked"),
                    link = null
                )
            )
        }
        form.select("select[name=provider] option").forEach { el ->
            val id = el.attr("value").takeIf { it.isNotBlank() } ?: return@forEach
            val label = twoStepProviderName(id, cleanText(el.text()))
            formProviders.add(
                TwoStepProvider(
                    id = id,
                    label = label,
                    webOnly = isWebOnlyTwoStepProvider(id, label),
                    active = el.hasAttr("selected"),
                    link = null
                )
            )
        }

        val allProviders = (tabProviders + formProviders).distinctBy { it.id }
        val providerId = hidden["provider"]?.takeIf { it.isNotBlank() }
            ?: providerQuery?.takeIf { it.isNotBlank() }
            ?: allProviders.firstOrNull { it.active }?.id
            ?: allProviders.firstOrNull()?.id
            ?: ""
        val providers = allProviders.map { it.copy(active = it.id == providerId) }
            .ifEmpty {
                if (providerId.isNotBlank()) {
                    val label = twoStepProviderName(providerId, "")
                    listOf(
                        TwoStepProvider(
                            id = providerId,
                            label = label,
                            webOnly = isWebOnlyTwoStepProvider(providerId, label),
                            active = true
                        )
                    )
                } else {
                    emptyList()
                }
            }

        val fields = mutableListOf<TwoStepField>()
        form.select("input, textarea, select").forEach { el ->
            val tag = el.tagName()
            if (tag == "select" || tag == "button") return@forEach
            val name = el.attr("name")
            if (name.isBlank()) return@forEach
            val type = el.attr("type").lowercase()
            if (type in setOf("hidden", "submit", "button", "reset", "image", "file", "checkbox", "radio")) {
                return@forEach
            }
            if (name in setOf("_xfToken", "provider", "trust", "confirm", "remember", "_xfRedirect")) return@forEach
            if (fields.any { it.name == name }) return@forEach
            var row: Element? = el.parent()
            while (row != null && row != form && !row.hasClass("formRow")) row = row.parent()
            val label = cleanText(
                row?.selectFirst("label.formRow-label, .formRow-label")
                    ?.let { l ->
                        l.clone().apply { select("span, a, i, svg, abbr").remove() }.text()
                    }
                    ?: el.attr("aria-label").ifBlank { el.attr("placeholder") }
            ).takeIf { it.isNotBlank() }
            val lowerProvider = providerId.lowercase()
            val numeric = el.attr("inputmode").equals("numeric", true) ||
                (name == "code" && lowerProvider in setOf("totp", "email", "backup", "authy"))
            fields.add(
                TwoStepField(
                    name = name,
                    label = label,
                    numeric = numeric,
                    maxLength = el.attr("maxlength").toIntOrNull(),
                    placeholder = el.attr("placeholder").takeIf { it.isNotBlank() }
                )
            )
        }

        val trustEl = form.selectFirst("input[type=checkbox][name=trust]")
        val instruction = cleanText(
            form.selectFirst(".formInfoRow, .formRow--info, .formRow-info, .formRow--explain")?.text()
        ).takeIf { it.isNotBlank() }
        val email = if (providerId.equals("email", true)) {
            Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
                .find(instruction.orEmpty() + " " + cleanText(content.text()))
                ?.value
        } else {
            null
        }

        val providerIds = providers.map { it.id }.toSet()
        val lostUrl = content.select("a[href]").firstOrNull { a ->
            val href = abs(a.attr("href"), BASE) ?: return@firstOrNull false
            val text = cleanText(a.text())
            if (Regex("[?&]provider=([^&#]+)").find(href)?.groupValues?.get(1) in providerIds) return@firstOrNull false
            val textHit = text.contains("丢失") || text.contains("无法使用") || text.contains("无法访问") ||
                text.contains("失去") || text.contains("lost", true) || text.contains("can't access", true) ||
                text.contains("cannot access", true) || text.contains("trouble", true)
            val hrefHit = href.contains("lost", true) || href.contains("recover", true) ||
                href.contains("two-step", true) || href.contains("two_step", true)
            textHit && hrefHit
        }?.attr("href")?.let { abs(it, BASE) }

        val activeProvider = providers.firstOrNull { it.id == providerId }
        val providerLabel = activeProvider?.label ?: twoStepProviderName(providerId, "")
        val webOnly = activeProvider?.webOnly == true ||
            (providerId.isNotBlank() && isWebOnlyTwoStepProvider(providerId, providerLabel))
        val requiresWeb = webOnly || fields.isEmpty()

        return TwoStepChallenge(
            action = action,
            token = token,
            hidden = hidden,
            providers = providers,
            providerId = providerId,
            providerLabel = providerLabel,
            fields = fields,
            instruction = instruction,
            email = email,
            trustSupported = trustEl != null,
            trustChecked = trustEl?.hasAttr("checked") == true,
            error = loginError(html),
            pageUrl = pageUrl.ifBlank { "$BASE/login/two-step" },
            requiresWeb = requiresWeb,
            webReason = when {
                webOnly -> "这种验证方式（${providerLabel.ifBlank { "通行密钥" }}）需要在应用内网页中完成。"
                fields.isEmpty() -> "当前验证方式需要在应用内网页中完成。"
                else -> null
            },
            lostUrl = lostUrl
        )
    }

    fun parseAccount(html: String): AccountInfo {
        val doc = Jsoup.parse(html, BASE)
        val userLink = doc.selectFirst(".p-navgroup--member .p-navgroup-link--user")
            ?: doc.selectFirst(".p-navgroup-link--user")
        val username = userLink?.selectFirst(".p-navgroup-linkText")?.text()?.let { cleanText(it) }
            ?.takeIf { it.isNotEmpty() }
            ?: userLink?.attr("title")?.let { cleanText(it) }?.takeIf { it.isNotEmpty() }
            ?: doc.selectFirst(".p-description .username")?.text()?.let { cleanText(it) }
            ?: doc.selectFirst(".message-name .username")?.text()?.let { cleanText(it) }
        val avatarImg = userLink?.selectFirst(".avatar img, img.avatar, img[src*='/data/avatars/']")
            ?: doc.selectFirst(".p-navgroup--member .avatar img")
            ?: doc.selectFirst(".p-navgroup--member img")
        val avatar = abs(avatarImg?.attr("src"), BASE)
        val userId = avatarImg?.attr("data-user-id")?.takeIf { it.isNotBlank() }
            ?: userLink?.selectFirst("[data-user-id]")?.attr("data-user-id")?.takeIf { it.isNotBlank() }
            ?: avatarImg?.className()?.let { Regex("""avatar-u(\d+)-""").find(it)?.groupValues?.get(1) }
        val profileUrl = userId?.let { "$BASE/members/$it/" }
        val staffBar = doc.selectFirst(".p-staffBar")
        val modPanelLink = staffBar?.selectFirst("a[href*='/moderatorpanel']")
            ?: doc.selectFirst("a[href='/moderatorpanel/']")
        val approvalLink = staffBar?.selectFirst("a[href*='/approval-queue']")
            ?: doc.selectFirst("a[href='/approval-queue/']")
        val isModerator = staffBar != null || modPanelLink != null || approvalLink != null
        val queueCount = approvalLink?.attr("data-badge")?.trim()?.toIntOrNull()
            ?: staffBar?.selectFirst(".badgeContainer[data-badge]")?.attr("data-badge")?.trim()?.toIntOrNull()
            ?: 0
        return AccountInfo(
            username = username,
            avatar = avatar,
            userId = userId,
            profileUrl = profileUrl,
            isModerator = isModerator,
            moderatorPanelUrl = modPanelLink?.attr("href")?.let { abs(it, BASE) }
                ?: if (isModerator) "$BASE/moderatorpanel/" else null,
            approvalQueueUrl = approvalLink?.attr("href")?.let { abs(it, BASE) }
                ?: if (isModerator) "$BASE/approval-queue/" else null,
            approvalQueueCount = queueCount
        )
    }

    fun parseAlerts(html: String): List<AlertItem> {
        val doc = Jsoup.parse(html, BASE)
        val alerts = doc.select("li.alert, .alert[data-alert-id]")
        val fromAlerts = alerts.mapNotNull { row ->
            val main = row.selectFirst(".contentRow-main") ?: return@mapNotNull null
            val alertId = row.attr("data-alert-id").trim()
            val clone = main.clone()
            clone.select(".contentRow-minor").remove()
            // 优先用 XenForo 标记的整行链接：关注通知指向对方资料，金粒通知指向积分记录，回复通知指向帖子
            val faux = main.selectFirst("a.fauxBlockLink-blockLink[href]")?.attr("href")?.trim().orEmpty()
            val link = if (faux.isNotEmpty()) faux else clone.select("a[href]").firstOrNull { a ->
                val h = a.attr("href")
                !h.contains("/members/") && !h.contains("alert-toggle")
            }?.attr("href").orEmpty()
            val url = abs(link, BASE)
                ?: abs(row.selectFirst(".contentRow-figure a[href]")?.attr("href"), BASE)
                ?: BASE
            val title = cleanText(clone.text())
            if (title.isEmpty()) return@mapNotNull null
            val who = clone.selectFirst("a.username")?.text()?.let { cleanText(it) }?.takeIf { it.isNotEmpty() }
                ?: row.selectFirst(".contentRow-figure img")?.attr("alt")?.let { cleanText(it) }?.takeIf { it.isNotEmpty() }
            val date = row.selectFirst("time")?.text()?.let { cleanText(it) }?.takeIf { it.isNotEmpty() }
            val avatar = abs(row.selectFirst(".contentRow-figure img")?.attr("src"), BASE)
            val cls = row.className()
            val unread = cls.contains("alert--unread") || cls.contains("is-unread") || row.hasClass("unread")
            AlertItem(
                title = title,
                url = url,
                who = who,
                date = date,
                snippet = null,
                avatar = avatar,
                unread = unread,
                id = alertId
            )
        }
        if (fromAlerts.isNotEmpty()) return fromAlerts

        val rows = doc.select(".contentRow")
        val fromRows = rows.mapNotNull { row ->
            val a = row.selectFirst(".contentRow-title a") ?: return@mapNotNull null
            val href = abs(a.attr("href"), BASE) ?: return@mapNotNull null
            val title = cleanText(a.text())
            if (title.isEmpty()) return@mapNotNull null
            val minor = row.selectFirst(".contentRow-minor")
            AlertItem(
                title = title,
                url = href,
                who = minor?.selectFirst(".username")?.text()?.let { cleanText(it) }?.takeIf { it.isNotEmpty() },
                date = minor?.selectFirst("time")?.text()?.let { cleanText(it) }?.takeIf { it.isNotEmpty() },
                snippet = row.selectFirst(".contentRow-snippet")?.text()?.let { cleanText(it) }?.take(100)?.takeIf { it.isNotEmpty() },
                avatar = abs(row.selectFirst(".contentRow-figure img")?.attr("src"), BASE),
                id = row.attr("data-alert-id").trim()
            )
        }
        if (fromRows.isNotEmpty()) return fromRows

        return doc.select(".block-row").mapNotNull { row ->
            val a = row.selectFirst("h3 a, .title a, a[href*='/posts/'], a[href*='/threads/']")
                ?: return@mapNotNull null
            val href = abs(a.attr("href"), BASE) ?: return@mapNotNull null
            val title = cleanText(a.text())
            if (title.isEmpty()) return@mapNotNull null
            val minor = row.selectFirst(".contentRow-minor, .minor")
            AlertItem(
                title = title,
                url = href,
                who = minor?.selectFirst(".username")?.text()?.let { cleanText(it) }?.takeIf { it.isNotEmpty() },
                date = row.selectFirst("time")?.text()?.let { cleanText(it) }?.takeIf { it.isNotEmpty() },
                snippet = null,
                avatar = abs(row.selectFirst("img.avatar")?.attr("src"), BASE)
            )
        }
    }

    fun parseConversations(html: String): List<ConversationItem> {
        val doc = Jsoup.parse(html, BASE)
        val me = doc.selectFirst(".p-navgroup-link--user")?.let { el ->
            cleanText(el.selectFirst(".p-navgroup-linkText")?.text() ?: el.attr("title"))
        }?.takeIf { it.isNotEmpty() }
        fun isConvLink(href: String): Boolean =
            href.contains("/direct-messages/") || href.contains("/conversations/")

        val structs = doc.select(".structItem--conversation")
        val fromStruct = structs.mapNotNull { item ->
            val a = item.selectFirst(".structItem-title a[href]")
                ?: item.selectFirst("a.structItem-title[href]")
                ?: return@mapNotNull null
            val rawHref = a.attr("href").trim()
            if (!isConvLink(rawHref)) return@mapNotNull null
            val cleanHref = rawHref.replace(Regex("/(unread|latest)/?$"), "/")
            val url = abs(cleanHref, BASE) ?: return@mapNotNull null
            val title = cleanText(a.clone().apply { select(".label, .label-append").remove() }.text())
            if (title.isEmpty()) return@mapNotNull null
            val people = item.select(".structItem-parts .username, .structItem-minor .username")
                .map { cleanText(it.text()) }
                .filter { it.isNotEmpty() && it != me }
                .distinct()
            val date = (item.selectFirst(".structItem-startDate time") ?: item.selectFirst("time"))?.text()
                ?.let { cleanText(it) }?.takeIf { it.isNotEmpty() }
            val avatar = abs(item.selectFirst(".structItem-cell--icon img")?.attr("src"), BASE)
            val replies = item.select(".structItem-cell--meta dt")
                .firstOrNull { cleanText(it.text()).contains("回复") }
                ?.nextElementSibling()?.text()?.trim()?.toIntOrNull()
            ConversationItem(
                title = title,
                url = url,
                participants = people.joinToString("、").takeIf { it.isNotEmpty() },
                date = date,
                unread = rawHref.trimEnd('/').endsWith("/unread") || item.hasClass("structItem--unread"),
                avatar = avatar,
                replies = replies,
                id = cleanHref
            )
        }
        if (fromStruct.isNotEmpty()) return fromStruct

        return doc.select(".contentRow").mapNotNull { row ->
            val a = row.selectFirst(".contentRow-title a[href*='/direct-messages/']")
                ?: row.selectFirst("a[href*='/direct-messages/']")
                ?: row.selectFirst(".contentRow-title a[href*='/conversations/']")
                ?: row.selectFirst("a[href*='/conversations/']")
                ?: return@mapNotNull null
            val rawHref = a.attr("href").trim()
            val url = abs(rawHref.replace(Regex("/(unread|latest)/?$"), "/"), BASE) ?: return@mapNotNull null
            val title = cleanText(a.text())
            if (title.isEmpty()) return@mapNotNull null
            val minor = row.selectFirst(".contentRow-minor")
            ConversationItem(
                title = title,
                url = url,
                participants = minor?.select(".username")?.map { cleanText(it.text()) }
                    ?.filter { it.isNotEmpty() && it != me }
                    ?.distinct()?.joinToString("、")?.takeIf { it.isNotEmpty() },
                date = minor?.selectFirst("time")?.text()?.let { cleanText(it) }?.takeIf { it.isNotEmpty() },
                unread = row.hasClass("contentRow--unread") || rawHref.trimEnd('/').endsWith("/unread"),
                avatar = abs(row.selectFirst(".contentRow-figure img")?.attr("src"), BASE),
                id = rawHref
            )
        }
    }

    /** 从表单提交结果页面里提取错误提示。 */
    fun formError(html: String): String? {
        val doc = Jsoup.parse(html, BASE)
        val selectors = listOf(
            ".blockMessage--error",
            ".formRow-error",
            ".errorMessage",
            ".flashMessage--error",
            ".alert--error",
            ".formRow--error .formRow-explain"
        )
        for (sel in selectors) {
            val el = doc.selectFirst(sel) ?: continue
            val text = cleanText(el.text())
            if (text.isNotEmpty()) return text.take(200)
        }
        return null
    }

    fun parseSearchForm(html: String): SearchForm {
        val doc = Jsoup.parse(html, BASE)
        val candidates = doc.select("form[action*='/search/search']")
        val form = candidates.firstOrNull {
            it.selectFirst("input[name=keywords]") != null && it.selectFirst("input[name=_xfToken]") != null
        } ?: throw ParseError("搜索页面结构无法识别")
        val token = form.selectFirst("input[name=_xfToken]")?.attr("value").orEmpty()
        if (token.isEmpty()) throw ParseError("搜索表单缺少校验参数")
        val searchType = form.selectFirst("input[name=search_type]")?.attr("value").orEmpty()
        val order = form.selectFirst("input[name=order][checked]")?.attr("value")?.ifBlank { "relevance" } ?: "relevance"
        val action = abs(form.attr("action"), BASE) ?: "$BASE/search/search"
        return SearchForm(action, token, searchType, order)
    }

    fun parseSearchResults(html: String): List<SearchItem> {
        val doc = Jsoup.parse(html, BASE)
        val rows = doc.select(".contentRow")
        val fromRows = rows.mapNotNull { row ->
            val titleLink = row.selectFirst(".contentRow-title a[href]") ?: return@mapNotNull null
            val href = titleLink.attr("href").trim()
            if (href.isEmpty() || href.startsWith("#") || href.startsWith("javascript:", ignoreCase = true)) {
                return@mapNotNull null
            }
            val url = abs(href, BASE) ?: return@mapNotNull null
            val title = cleanText(titleLink.clone().apply { select(".label").remove() }.text())
            if (title.isEmpty()) return@mapNotNull null
            val snippet = row.selectFirst(".contentRow-snippet")?.text()?.let { cleanText(it) }
                ?.take(140)?.takeIf { it.isNotEmpty() }
            val minor = row.selectFirst(".contentRow-minor")
            val author = minor?.selectFirst(".username")?.text()?.let { cleanText(it) }?.takeIf { it.isNotEmpty() }
            val date = minor?.selectFirst("time")?.text()?.let { cleanText(it) }?.takeIf { it.isNotEmpty() }
            SearchItem(title = title, url = url, snippet = snippet, author = author, date = date, meta = null)
        }
        if (fromRows.isNotEmpty()) return fromRows

        return doc.select(".structItem--thread").mapNotNull { item ->
            val a = item.selectFirst(".structItem-title a[href]") ?: return@mapNotNull null
            val url = abs(a.attr("href"), BASE) ?: return@mapNotNull null
            val title = cleanText(a.text())
            if (title.isEmpty()) return@mapNotNull null
            SearchItem(
                title = title,
                url = url,
                snippet = null,
                author = item.selectFirst(".username")?.text()?.let { cleanText(it) },
                date = item.selectFirst("time")?.text()?.let { cleanText(it) },
                meta = null
            )
        }
    }

    /** 从表单里找附件上传入口（需要 attachment_hash 和上传链接同时存在）。 */
    private fun attachmentSlot(form: Element, doc: Document, token: String): AttachmentSlot? {
        if (token.isBlank()) return null
        val hash = form.selectFirst("input[name=attachment_hash]")?.attr("value").orEmpty()
        if (hash.isBlank()) return null
        val link = form.selectFirst("a.js-attachmentUpload[href], a[href*='/attachments/upload']")
            ?: doc.selectFirst("a.js-attachmentUpload[href], a[href*='/attachments/upload']")
            ?: return null
        val uploadUrl = abs(link.attr("href"), BASE) ?: return null
        val accept = link.attr("data-accept")
            .split(',')
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
        return AttachmentSlot(uploadUrl = uploadUrl, token = token, accept = accept)
    }

    fun parseReplyForm(html: String): ReplyForm {
        val doc = Jsoup.parse(html, BASE)
        val form = doc.selectFirst("form[action*='/add-reply']")
            ?: doc.selectFirst(".p-body-pageContent form[data-xf-init*=attachment-manager]")
            ?: throw ParseError("回复页面结构无法识别")
        val action = abs(form.attr("action"), BASE) ?: throw ParseError("回复表单地址无法识别")
        val token = form.selectFirst("input[name=_xfToken]")?.attr("value").orEmpty()
        if (token.isEmpty()) throw ParseError("回复表单缺少校验参数")
        val hidden = mutableMapOf<String, String>()
        listOf("attachment_hash", "attachment_hash_combined").forEach { name ->
            form.selectFirst("input[name=$name]")?.attr("value")
                ?.takeIf { it.isNotBlank() }?.let { hidden[name] = it }
        }
        return ReplyForm(
            action = action,
            token = token,
            hidden = hidden,
            upload = attachmentSlot(form, doc, token)
        )
    }

    fun parsePostThreadForm(html: String): PostThreadForm {
        val doc = Jsoup.parse(html, BASE)
        val form = doc.selectFirst(".p-body-pageContent form[action*='/post-thread']")
            ?: doc.selectFirst("form[action*='/post-thread']")
            ?: throw ParseError("发帖页面结构无法识别")
        val action = abs(form.attr("action"), BASE) ?: throw ParseError("发帖表单地址无法识别")
        val token = form.selectFirst("input[name=_xfToken]")?.attr("value").orEmpty()
        if (token.isEmpty()) throw ParseError("发帖表单缺少校验参数")
        val hidden = mutableMapOf<String, String>()
        listOf("attachment_hash", "attachment_hash_combined").forEach { name ->
            form.selectFirst("input[name=$name]")?.attr("value")
                ?.takeIf { it.isNotBlank() }?.let { hidden[name] = it }
        }
        fun options(selector: String): List<SelectOption> =
            form.select("$selector option").mapNotNull { opt ->
                val v = opt.attr("value")
                if (v.isBlank()) null else SelectOption(value = v, label = cleanText(opt.text()))
            }
        val prefixes = options("select[name='prefix_id[]']")
        val licenses = options("select[name='custom_fields[cc_license]']")
        val hasSourceUrl = form.selectFirst("input[name='custom_fields[source_url]']") != null
        val types = form.select("input[name=discussion_type][type=radio]").mapNotNull { input ->
            val v = input.attr("value").trim()
            if (v.isEmpty()) return@mapNotNull null
            val label = input.closest("label")?.let { lab ->
                cleanText(lab.clone().apply { select("input, i, svg, .inputTypes-icon").remove() }.text())
            }?.takeIf { it.isNotEmpty() } ?: v
            SelectOption(value = v, label = label)
        }.distinctBy { it.value }
        val defaultType = form.selectFirst("input[name=discussion_type][checked]")?.attr("value")
            ?.takeIf { it.isNotBlank() } ?: types.firstOrNull()?.value ?: "discussion"
        val hasPollFields = form.selectFirst("input[name='poll[question]'], textarea[name='poll[question]']") != null
        val hasRedPacket = form.selectFirst("input[name=total_point]") != null
        fun selectOptions(name: String): List<SelectOption> =
            form.select("select[name=$name] option").mapNotNull { opt ->
                val v = opt.attr("value")
                if (v.isBlank()) null else SelectOption(value = v, label = cleanText(opt.text()))
            }
        val currencies = selectOptions("currency_id")
        val hasReward = form.selectFirst("input[name=reward_amount]") != null
        val rewardCurrencies = selectOptions("reward_currency_id")
        val paymentInput = form.selectFirst(
            "input[name=payment_password], input[name=bonus_password], input[name=payment_password_input]"
        )
        val formText = cleanText(form.text())
        val needsPaymentSetup = formText.contains("尚未设置支付密码") || formText.contains("请先设置支付密码")
        val paymentPasswordSet = paymentInput != null || !needsPaymentSetup
        val paymentPasswordUrl = abs(
            form.selectFirst("a[href*='/credits/payment-password']")?.attr("href")
                ?: form.selectFirst("a[href*='payment-password']")?.attr("href"),
            BASE
        )
        return PostThreadForm(
            action = action,
            token = token,
            hidden = hidden,
            prefixes = prefixes,
            licenses = licenses,
            hasSourceUrl = hasSourceUrl,
            types = types,
            defaultType = defaultType,
            hasPollFields = hasPollFields,
            hasRedPacket = hasRedPacket,
            currencies = currencies,
            hasReward = hasReward,
            rewardCurrencies = rewardCurrencies,
            paymentPasswordSet = paymentPasswordSet,
            paymentPasswordUrl = paymentPasswordUrl,
            upload = attachmentSlot(form, doc, token)
        )
    }

    /** 把纯文本回复转成 XenForo 富文本编辑器接受的 HTML 片段。 */
    fun plainToHtml(text: String): String {
        val escaped = text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
        return "<p>" + escaped.replace("\r\n", "\n").replace("\n", "<br>") + "</p>"
    }

    // ------------------------------------------------------------------ 私信会话

    private fun replyFormOrNull(doc: Document, actionPart: String): ReplyForm? {
        val form = doc.select("form[action*='$actionPart']").firstOrNull { f ->
            f.selectFirst("textarea[name=message_html], textarea[name=message]") != null &&
                f.selectFirst("input[name=_xfToken]") != null
        } ?: return null
        val action = abs(form.attr("action"), BASE) ?: return null
        val token = form.selectFirst("input[name=_xfToken]")?.attr("value").orEmpty()
        if (token.isEmpty()) return null
        val hidden = mutableMapOf<String, String>()
        listOf("attachment_hash", "attachment_hash_combined").forEach { name ->
            form.selectFirst("input[name=$name]")?.attr("value")
                ?.takeIf { it.isNotBlank() }?.let { hidden[name] = it }
        }
        return ReplyForm(
            action = action,
            token = token,
            hidden = hidden,
            upload = attachmentSlot(form, doc, token)
        )
    }

    fun parseConversation(html: String): ConversationData {
        val doc = Jsoup.parse(html, BASE)
        val articles = doc.select("article.message").filter { it.selectFirst(".message-body") != null }
        val replyForm = replyFormOrNull(doc, "/direct-messages")
        if (articles.isEmpty() && replyForm == null) {
            throw ParseError("私信页面结构无法识别")
        }
        val me = doc.selectFirst(".p-navgroup-link--user")?.let { el ->
            cleanText(el.selectFirst(".p-navgroup-linkText")?.text() ?: el.attr("title"))
        }.orEmpty()
        val titleEl = doc.selectFirst(".p-title-value")
        val title = titleWithout(titleEl, BASE, ".label", ".label-append").ifEmpty { cleanText(doc.title()) }
        val messages = articles.mapNotNull { item ->
            val wrapper = item.selectFirst(".message-body .bbWrapper") ?: item.selectFirst(".message-body")
                ?: return@mapNotNull null
            val author = cleanText(item.attr("data-author").ifBlank {
                item.selectFirst(".message-name .username")?.text().orEmpty()
            })
            val id = item.selectFirst("[id^=convMessage-]")?.id()?.removePrefix("convMessage-")
                ?: item.selectFirst("[data-lb-id]")?.attr("data-lb-id")?.removePrefix("message-")
                ?: ""
            ConversationMessage(
                id = id,
                author = author,
                avatar = abs(
                    item.selectFirst(".message-cell--user .message-avatar img")?.attr("src")
                        ?: item.selectFirst(".message-cell--user img.avatar")?.attr("src"),
                    BASE
                ),
                userTitle = item.selectFirst(".userTitle")?.text()?.let { cleanText(it) }?.takeIf { it.isNotEmpty() },
                date = item.selectFirst(".message-attribution time")?.text()?.let { cleanText(it) },
                bodyHtml = cleanBody(wrapper, BASE) + attachmentListHtml(item),
                isMine = me.isNotEmpty() && author == me,
                authorUrl = extractAuthorUrl(item)
            )
        }
        val participants = doc.select("dl.pairs").firstOrNull {
            cleanText(it.selectFirst("dt")?.text()) == "参与者"
        }?.selectFirst("dd")?.text()?.let { cleanText(it) }?.takeIf { it.isNotEmpty() }
        val text = doc.text()
        val closed = doc.selectFirst(".blockStatus-message--locked") != null ||
            text.contains("此私信已对新回复关闭") || text.contains("已对新回复关闭")
        return ConversationData(
            url = "",
            title = title,
            participants = participants,
            messages = messages,
            closed = closed,
            replyForm = if (closed) null else replyForm
        )
    }

    // ------------------------------------------------------------------ 会员资料

    fun parseMember(html: String): MemberData {
        val doc = Jsoup.parse(html, BASE)
        val header = doc.selectFirst(".memberHeader") ?: throw ParseError("会员资料页结构无法识别")
        val name = cleanText(
            header.selectFirst(".memberHeader-name .username")?.text()
                ?: header.selectFirst(".memberHeader-name")?.text().orEmpty()
        )
        val avatar = abs(header.selectFirst(".memberHeader-avatar img[src]")?.attr("src"), BASE)
            ?: abs(header.selectFirst("img.avatar")?.attr("src"), BASE)
        val bannerStyle = header.selectFirst(".memberProfileBanner[style]")?.attr("style").orEmpty()
        val bannerRaw = Regex("""background-image\s*:\s*url\(\s*['"]?([^'")]+)['"]?\s*\)""", RegexOption.IGNORE_CASE)
            .find(bannerStyle)?.groupValues?.get(1)?.trim()
        val bannerUrl = bannerRaw?.takeIf { it.isNotBlank() }?.let { abs(it, BASE) }
        val profilePosts = doc.select("article.message.message--simple").mapNotNull { art ->
            val author = cleanText(
                art.attr("data-author").ifBlank {
                    art.selectFirst(".message-attribution .username, .username")?.text().orEmpty()
                }
            )
            val body = art.selectFirst(".message-body .bbWrapper, .message-body")?.let { cleanText(it.text()) }.orEmpty()
            if (author.isEmpty() && body.isEmpty()) return@mapNotNull null
            MemberPost(
                author = author.ifEmpty { "用户" },
                avatar = abs(art.selectFirst(".message-avatar img")?.attr("src"), BASE),
                date = art.selectFirst("time")?.let { cleanText(it.text()) }?.takeIf { it.isNotEmpty() },
                body = body,
                authorUrl = extractAuthorUrl(art)
            )
        }
        val banners = header.select(".memberHeader-banners .userBanner")
            .map { cleanText(it.text()) }.filter { it.isNotEmpty() }.distinct()
        val userTitle = header.selectFirst(".memberHeader-blurb .userTitle")?.text()
            ?.let { cleanText(it) }?.takeIf { it.isNotEmpty() }
        val blurbEl = header.selectFirst(".memberHeader-blurb")
        val blurb = blurbEl?.let {
            cleanText(it.clone().apply { select(".userTitle").remove() }.text())
        }?.replace(Regex("^[·\\s]+"), "")?.takeIf { it.isNotEmpty() }
        fun info(label: String): String? = header.select(".memberHeader-blurb dl").firstOrNull {
            cleanText(it.selectFirst("dt")?.text()).contains(label)
        }?.selectFirst("dd")?.text()?.let { cleanText(it) }?.takeIf { it.isNotEmpty() }
        val stats = header.select(".memberHeader-stats dl").mapNotNull { dl ->
            val label = cleanText(dl.selectFirst("dt")?.text())
            val value = cleanText(dl.selectFirst("dd")?.text())
            if (label.isEmpty() || value.isEmpty()) null else MemberStat(
                label = label,
                value = value,
                url = abs(dl.selectFirst("dd a[href]")?.attr("href"), BASE)
            )
        }
        val tabs = doc.select(".block-tabHeader .tabs-tab[href]").mapNotNull { a ->
            val href = abs(a.attr("href"), BASE) ?: return@mapNotNull null
            val label = cleanText(a.text())
            if (label.isEmpty()) null else MemberTab(label = label, url = href)
        }
        val messageUrl = abs(header.selectFirst(".memberHeader-buttons a[href*='/direct-messages/add']")?.attr("href"), BASE)
        val followA = header.selectFirst(".memberHeader-buttons a[href*='/follow']")
        val followUrl = abs(followA?.attr("href"), BASE)
        val followLabel = followA?.let { cleanText(it.text()) }?.takeIf { it.isNotEmpty() }
        val isFollowing = followLabel?.contains("取消") == true
        val ignoreA = header.selectFirst(".memberHeader-buttons a[href*='/ignore']")
        val ignoreUrl = abs(ignoreA?.attr("href"), BASE)
        val ignoreLabel = ignoreA?.let { cleanText(it.text()) }?.takeIf { it.isNotEmpty() }
        val isIgnoring = ignoreLabel?.contains("取消") == true
        val xfToken = doc.selectFirst("input[name=_xfToken]")?.attr("value")
            ?: doc.selectFirst("html")?.attr("data-csrf")
            ?: ""
        val musicSource = doc.selectFirst("[data-widget-key=dbtech_shop_profilemusic] audio source[src], [data-widget-definition=dbtech_shop_profilemusic] audio source[src], [data-widget-key=dbtech_shop_profilemusic] audio[src], .p-body-pageContent audio source[src], .p-body-pageContent audio[src]")
        val musicUrl = musicSource?.attr("src")?.takeIf { it.isNotBlank() }?.let { abs(it, BASE) }
        val musicTitle = musicUrl?.let { raw ->
            val file = raw.substringBefore('?').substringAfterLast('/')
            val decoded = runCatching { java.net.URLDecoder.decode(file, "UTF-8") }.getOrDefault(file)
            decoded
                .substringBeforeLast('.')
                .replace(Regex("""^\d{8,}[-_]"""), "")
                .trim()
                .takeIf { it.isNotEmpty() }
        }
        val canonical = abs(doc.selectFirst("link[rel=canonical]")?.attr("href"), BASE)
            ?: abs(doc.selectFirst(".memberHeader-name a[href^='/members/']")?.attr("href"), BASE) ?: ""
        return MemberData(
            name = name,
            avatar = avatar,
            banners = banners,
            userTitle = userTitle,
            blurb = blurb,
            registered = info("注册"),
            online = info("在线"),
            lastSeen = info("最后浏览"),
            stats = stats,
            tabs = tabs,
            messageUrl = messageUrl,
            url = canonical,
            bannerUrl = bannerUrl,
            profilePosts = profilePosts,
            followUrl = followUrl,
            followLabel = followLabel,
            isFollowing = isFollowing,
            ignoreUrl = ignoreUrl,
            ignoreLabel = ignoreLabel,
            isIgnoring = isIgnoring,
            xfToken = xfToken,
            musicUrl = musicUrl,
            musicTitle = musicTitle
        )
    }

    // ------------------------------------------------------------------ 通用子页面（会员近期信息 / 资源 / 勋章 / 背包等）

    fun parseSimplePage(html: String, fallbackTitle: String = "页面"): SimplePage {
        val doc = Jsoup.parse(html, BASE)
        val content = doc.selectFirst(".p-body-pageContent") ?: doc.body()
        val parsedTitle = cleanText(
            doc.selectFirst(".p-title-value")?.text()
                ?: doc.selectFirst(".p-body-header .p-title")?.text()
                ?: doc.title().substringBefore(" | ").trim()
        )
        val title = parsedTitle.takeIf { it.isNotEmpty() && it != "搜索" && it != "搜索结果" }
            ?: fallbackTitle

        val items = mutableListOf<SimpleItem>()
        val seen = mutableSetOf<String>()
        fun add(item: SimpleItem) {
            val key = (item.url ?: "") + "|" + item.title
            if (item.title.isBlank() || !seen.add(key)) return
            items.add(item)
        }

        // AddonFlare 勋章系统（展示奖章页 & 个人勋章列表页）：仅保留已获得的勋章
        val allAwardItems = content.select("li.nestable-item:has(.afAwardImg), .block-row:has(.afAwardImg), .contentRow:has(.afAwardImg), tr:has(.afAwardImg)")
        if (allAwardItems.isNotEmpty()) {
            val hasAnyEarnedDate = allAwardItems.any { it.selectFirst("time") != null }
            val earnedAwardItems = allAwardItems.filter { el ->
                val cls = el.className().lowercase()
                val style = (el.attr("style") + " " + (el.selectFirst("img.afAwardImg")?.attr("style").orEmpty())).lowercase()
                val isMarkedUnearned = cls.contains("unavailable") || cls.contains("notearned") ||
                    cls.contains("is-disabled") || style.contains("grayscale") || style.contains("opacity")
                val hasDate = el.selectFirst("time") != null
                !isMarkedUnearned && (!hasAnyEarnedDate || hasDate || el.hasClass("nestable-item"))
            }
            earnedAwardItems.forEach { el ->
                val img = el.selectFirst("img.afAwardImg") ?: return@forEach
                val icon = abs(img.attr("src"), BASE)
                val rawTitleAttr = cleanText(img.attr("title"))
                val date = el.selectFirst("time")?.let { cleanText(it.text()) }?.takeIf { it.isNotEmpty() }
                val contentWrap = el.selectFirst(".nestable-content:has(.afAwardImg), .contentRow-main, .block-row") ?: el
                val textWithoutTime = cleanText(
                    contentWrap.clone().apply { select("time, .smilieText, .moveAward, .nestable-handle").remove() }.text()
                )
                val attrName = rawTitleAttr.substringBefore('：').substringBefore(':').trim()
                val attrDesc = rawTitleAttr.substringAfter('：', "").ifEmpty { rawTitleAttr.substringAfter(':', "") }.trim()
                val awardTitle = textWithoutTime.ifEmpty { attrName }.ifEmpty { "勋章" }
                add(
                    SimpleItem(
                        title = awardTitle,
                        url = el.selectFirst("a[href]")?.attr("href")?.let { abs(it, BASE) },
                        subtitle = attrDesc.takeIf { it.isNotEmpty() && it != awardTitle },
                        meta = date,
                        icon = icon
                    )
                )
            }
            if (items.isNotEmpty()) {
                return SimplePage(title = title, items = items)
            }
        }

        content.select(".contentRow").forEach { row ->
            val link = row.selectFirst(".contentRow-title a[href]")
                ?: row.selectFirst("a[href]") ?: return@forEach
            val url = abs(link.attr("href"), BASE) ?: return@forEach
            val rowTitle = cleanText(link.clone().apply { select(".label").remove() }.text())
            val minor = row.selectFirst(".contentRow-minor")
            val snippet = row.selectFirst(".contentRow-snippet")?.text()?.let { cleanText(it) }
                ?.take(160)?.takeIf { it.isNotEmpty() }
            val meta = minor?.let { m ->
                cleanText(m.clone().apply { select(".username, time").remove() }.text())
                    .takeIf { it.isNotEmpty() }
            }
            val author = minor?.selectFirst(".username")?.text()?.let { cleanText(it) }
            val date = minor?.selectFirst("time")?.text()?.let { cleanText(it) }
            add(
                SimpleItem(
                    title = rowTitle.ifEmpty { cleanText(link.text()) },
                    url = url,
                    subtitle = listOfNotNull(author, date).joinToString(" · ").takeIf { it.isNotEmpty() },
                    snippet = snippet ?: meta,
                    meta = meta,
                    icon = abs(row.selectFirst(".contentRow-figure img")?.attr("src"), BASE),
                    badge = row.selectFirst(".contentRow-title .label")?.text()?.let { cleanText(it) }
                )
            )
        }

        content.select(".block-row").forEach { row ->
            val link = row.selectFirst(".contentRow-title a[href]")
                ?: row.selectFirst(".block-rowTitle a[href]")
                ?: row.selectFirst("h3 a[href]")
                ?: row.selectFirst("a[href]") ?: return@forEach
            val url = abs(link.attr("href"), BASE) ?: return@forEach
            val rowTitle = cleanText(link.clone().apply { select(".label").remove() }.text())
            val minor = row.select(".contentRow-minor, time, .u-muted").map { cleanText(it.text()) }
                .filter { it.isNotEmpty() }
            val snippet = row.selectFirst(".contentRow-snippet, .block-rowText, .contentRow-lesser")
                ?.text()?.let { cleanText(it) }?.take(160)?.takeIf { it.isNotEmpty() }
            add(
                SimpleItem(
                    title = rowTitle.ifEmpty { cleanText(link.text()) },
                    url = url,
                    subtitle = minor.joinToString(" · ").takeIf { it.isNotEmpty() },
                    snippet = snippet,
                    icon = abs(row.selectFirst("img")?.attr("src"), BASE),
                    badge = row.selectFirst(".label")?.text()?.let { cleanText(it) }
                )
            )
        }

        content.select(".structItem").forEach { item ->
            val link = item.selectFirst(".structItem-title a[href]") ?: return@forEach
            val url = abs(link.attr("href"), BASE) ?: return@forEach
            val minor = item.selectFirst(".structItem-minor")
            add(
                SimpleItem(
                    title = cleanText(link.clone().apply { select(".label").remove() }.text()),
                    url = url,
                    subtitle = minor?.let { cleanText(it.text()) }?.takeIf { it.isNotEmpty() },
                    snippet = item.selectFirst(".structItem-resourceTagLine, .structItem-snippet")
                        ?.text()?.let { cleanText(it) }?.take(160)?.takeIf { it.isNotEmpty() },
                    meta = minor?.selectFirst("time")?.text()?.let { cleanText(it) },
                    icon = abs(item.selectFirst(".structItem-cell--icon img")?.attr("src"), BASE),
                    badge = item.selectFirst(".label")?.text()?.let { cleanText(it) }
                )
            )
        }

        // 成就 / 勋章页面：站点用 trophy 区块展示，尽量提取名称和说明
        content.select(".trophyList .trophy, .trophy").forEach { item ->
            val nameEl = item.selectFirst(".trophy-name, .trophy-title, h3, h4, strong, .trophy-content a")
            val name = nameEl?.text()?.let { cleanText(it) }.orEmpty()
                .ifEmpty { cleanText(item.text()).take(60) }
            val desc = item.selectFirst(".trophy-description, .trophy-content, p")?.text()
                ?.let { cleanText(it) }?.take(160)
                ?.takeIf { it.isNotEmpty() && it != name }
            val points = item.selectFirst(".trophy-points, .label")?.text()?.let { cleanText(it) }
                ?.takeIf { it.isNotEmpty() }
            if (name.isNotEmpty()) {
                add(SimpleItem(title = name, subtitle = points, snippet = desc, icon = abs(item.selectFirst("img")?.attr("src"), BASE)))
            }
        }

        val pairs = mutableListOf<Pair<String, String>>()
        content.select("dl").forEach { dl ->
            dl.select("dt").forEach { dt ->
                val label = cleanText(dt.text())
                val dd = dt.nextElementSibling()
                if (label.isEmpty() || label.length > 24 || dd == null || dd.tagName() != "dd") return@forEach
                val value = cleanText(dd.clone().apply { select(".formRow-explain, .button").remove() }.text())
                if (value.isNotEmpty() && value.length <= 300) {
                    val pair = label to value
                    if (pair !in pairs) pairs.add(pair)
                }
            }
        }

        val paragraphs = mutableListOf<String>()
        content.select("p, blockquote, .memberAbout, .bbWrapper").forEach { el ->
            val text = cleanText(el.text())
            if (text.length in 2..600 && text !in paragraphs) paragraphs.add(text)
        }
        // 空状态提示（如背包页的 `.block-body.block-row`「没有要显示的项目」）
        if (items.isEmpty() && pairs.isEmpty() && paragraphs.isEmpty()) {
            content.select(".block-body.block-row, .blockMessage, .block-row").forEach { el ->
                val text = cleanText(el.text())
                if (text.length in 2..600 && text !in paragraphs) paragraphs.add(text)
            }
        }

        // 兜底：一些插件页面结构比较特殊，至少把正文里的链接整理成列表
        if (items.isEmpty()) {
            content.select("a[href]").forEach { a ->
                val url = abs(a.attr("href"), BASE) ?: return@forEach
                if (url == BASE || url.startsWith("$BASE/account")) return@forEach
                val text = cleanText(a.clone().apply { select("img, i, svg").remove() }.text())
                if (text.length !in 2..60) return@forEach
                if (url.contains("/search") || url.contains("/login") || url.contains("/logout")) return@forEach
                val nice = url.contains("/threads/") || url.contains("/resources/") ||
                    url.contains("/members/") || url.contains("/award") ||
                    url.contains("/tool-shop") || url.contains("/posts/")
                if (nice) add(SimpleItem(title = text, url = url))
            }
        }

        return SimplePage(
            title = title,
            items = items,
            pairs = pairs.take(40),
            paragraphs = paragraphs.take(60)
        )
    }

    // ------------------------------------------------------------------ 账户详情

    fun parseAccountDetails(html: String): AccountDetails {
        val doc = Jsoup.parse(html, BASE)
        val form = doc.selectFirst("form[action*='/account/account-details']")
            ?: throw ParseError("账户详情页面结构无法识别")
        val action = abs(form.attr("action"), BASE) ?: "$BASE/account/account-details"
        val token = form.selectFirst("input[name=_xfToken]")?.attr("value").orEmpty()

        fun row(label: String): Element? = form.select("dl.formRow").firstOrNull { dl ->
            cleanText(dl.selectFirst("label.formRow-label")?.text()) == label
        }
        fun ddText(label: String): String? {
            val dd = row(label)?.selectFirst("dd") ?: return null
            val clone = dd.clone()
            clone.select("a, .button, .formRow-explain, .inputChoices, img, script").remove()
            return cleanText(clone.text()).takeIf { it.isNotEmpty() }
        }
        fun input(name: String): Element? =
            form.select("input[name], textarea[name]").firstOrNull { it.attr("name") == name }

        val username = ddText("用户名") ?: ""
        val usernameNote = row("用户名")?.selectFirst(".formRow-explain")?.text()
            ?.let { cleanText(it) }?.takeIf { it.isNotEmpty() }
        val phone = ddText("手机号码")
        val phoneChangeUrl = row("手机号码")?.selectFirst("a[href]")?.attr("href")
            ?.let { abs(it, BASE) }
        val email = ddText("邮箱")
        val emailChangeUrl = row("邮箱")?.selectFirst("a[href]")?.attr("href")
            ?.let { abs(it, BASE) }
        val avatar = abs(row("头像")?.selectFirst("img[src]")?.attr("src"), BASE)
            ?: abs(form.selectFirst("img[src*='/data/avatars/']")?.attr("src"), BASE)
        val avatarChangeUrl = row("头像")?.selectFirst("a[href]")?.attr("href")?.let { abs(it, BASE) }
            ?: form.selectFirst("a[href*='/account/avatar']")?.attr("href")?.let { abs(it, BASE) }
            ?: "$BASE/account/avatar"
        val birthday = ddText("出生日期")
        val birthdayNote = row("出生日期")?.selectFirst(".formRow-explain")?.text()
            ?.let { cleanText(it) }?.takeIf { it.isNotEmpty() }

        fun checked(name: String): Boolean = input(name)?.hasAttr("checked") == true

        val customFields = form.select("input[name^=custom_fields]").mapNotNull { el ->
            val inputName = el.attr("name")
            var parent: Element? = el.parent()
            while (parent != null && !(parent.tagName() == "dl" && parent.hasClass("formRow"))) {
                parent = parent.parent()
            }
            val label = parent?.let { dl ->
                cleanText(dl.selectFirst("label.formRow-label")?.text())
            } ?: cleanText(el.attr("placeholder"))
            AccountField(
                name = inputName,
                label = label.ifEmpty { inputName.removePrefix("custom_fields[").removeSuffix("]") },
                value = el.attr("value"),
                isUrl = el.attr("type").equals("url", ignoreCase = true)
            )
        }

        return AccountDetails(
            action = action,
            token = token,
            username = username,
            usernameNote = usernameNote,
            phone = phone,
            phoneChangeUrl = phoneChangeUrl,
            email = email,
            emailChangeUrl = emailChangeUrl,
            avatar = avatar,
            avatarChangeUrl = avatarChangeUrl,
            birthday = birthday,
            birthdayNote = birthdayNote,
            receiveNews = checked("option[receive_admin_email]"),
            activitySummary = checked("enable_activity_summary_email"),
            showBirthday = checked("option[show_dob_date]"),
            showBirthYear = checked("option[show_dob_year]"),
            location = input("profile[location]")?.attr("value").orEmpty(),
            website = input("profile[website]")?.attr("value").orEmpty(),
            about = input("about")?.text()?.let { cleanText(it) }.orEmpty(),
            customFields = customFields
        )
    }

    // ------------------------------------------------------------------ 新建私信

    /** 解析新建私信页面（/direct-messages/add）的表单。找不到时返回 null。 */
    fun parseConversationForm(html: String): ConversationForm? {
        val doc = Jsoup.parse(html, BASE)
        val form = doc.select("form").firstOrNull { f ->
            val action = f.attr("action")
            action.contains("direct-messages/add") || action.contains("conversation/add") ||
                f.selectFirst("input[name=recipients], input[name^=recipients], input[name=to]") != null
        } ?: return null
        if (form.attr("action").contains("/login")) return null
        val inputs = form.select("input[name]")
        val recipientsEl = inputs.firstOrNull {
            it.attr("name").startsWith("recipients") && !it.attr("type").equals("hidden", true)
        } ?: inputs.firstOrNull { it.attr("name") == "to" }
        val titleEl = inputs.firstOrNull { it.attr("name") == "title" }
        val hidden = linkedMapOf<String, String>()
        inputs.filter { it.attr("type").equals("hidden", true) }.forEach { inp ->
            val n = inp.attr("name")
            if (n.isNotBlank()) hidden[n] = inp.attr("value")
        }
        val token = hidden["_xfToken"].orEmpty()
        hidden.remove("_xfToken")
        val hasMessage = form.selectFirst("textarea[name*=message], textarea[name=message_html], .fr-element, [contenteditable=true], .js-editor") != null
        return ConversationForm(
            action = abs(form.attr("action").ifBlank { "/direct-messages/add" }, BASE) ?: "$BASE/direct-messages/add",
            token = token,
            hidden = hidden,
            recipientsName = recipientsEl?.attr("name")?.takeIf { it.isNotBlank() } ?: "recipients",
            recipientsValue = recipientsEl?.attr("value").orEmpty(),
            titleName = titleEl?.attr("name")?.takeIf { it.isNotBlank() } ?: "title",
            hasMessageField = hasMessage,
            upload = attachmentSlot(form, doc, token)
        )
    }

    // ------------------------------------------------------------------ 通用表单（注册 / 找回密码 / 发布资源）

    private const val CAPTCHA_SELECTOR =
        ".captcha, [data-xf-init*=captcha], .g-recaptcha, .h-captcha, .cf-turnstile, iframe[src*=captcha], iframe[src*=turnstile], .turnstile"

    /** 解析 XenForo 通用表单页（注册、找回密码、短信重置、发布资源等），供原生表单页使用。 */
    fun parseGenericForm(html: String, pageUrl: String): GenericForm {
        val doc = Jsoup.parse(html, BASE)
        val title = cleanText(
            doc.selectFirst(".p-title-value")?.text()
                ?: doc.selectFirst(".p-body-header h1")?.text()
                ?: doc.title().substringBefore(" | ")
        ).ifEmpty { "表单" }
        val description = doc.selectFirst(".p-description")?.text()?.let { cleanText(it) }
            ?.takeIf { it.isNotEmpty() }

        fun score(form: Element): Int {
            val action = form.attr("action")
            if (action.contains("/login") || action.contains("/search/search")) return -100
            // 站点底部/弹层的 Cookie 首选项表单不是业务表单，选了它就会一直卡在保存 cookie 首选项
            if (action.contains("/misc/cookies") || form.id() == "cookieConsentConfig") return -100
            val init = form.attr("data-xf-init")
            if (init.contains("cookie-consent") || init.contains("cookieConsent") || init.contains("cookie_consent")) return -100
            var s = 0
            if (action.contains("register")) s += 6
            if (action.contains("lost-password") || action.contains("password")) s += 6
            if (action.contains("/resources/add") || action.contains("payment-password")) s += 8
            if (Regex("""/resources/categories/[^/]+/add""").containsMatchIn(action)) s += 8
            if (action.contains("/moderatorpanel/user/list")) s += 10
            if (action.contains("/moderatorpanel/")) s += 6
            if (form.attr("method").equals("post", true)) s += 2
            if (form.selectFirst("input[type=password], input[name=password]") != null) s += 3
            if (form.selectFirst("input[type=email], input[name=email]") != null) s += 2
            if (form.selectFirst("input[name], textarea[name], select[name]") == null) s -= 10
            return s
        }
        val form = doc.select("form").maxByOrNull { score(it) }?.takeIf { score(it) > 0 }
            ?: throw ParseError("页面中没有可以填写的表单")

        val action = abs(form.attr("action").ifBlank { pageUrl }, BASE) ?: pageUrl
        val hasCaptcha = form.selectFirst(CAPTCHA_SELECTOR) != null
        val hasFileUpload = form.selectFirst("input[type=file]") != null
        val controls = form.select("input[name], textarea[name], select[name]")
        val radioGroups = form.select("input[type=radio][name]").groupBy { it.attr("name") }
        val fields = mutableListOf<FormField>()
        val hidden = linkedMapOf<String, String>()
        val seen = mutableSetOf<String>()

        fun nearestRow(el: Element): Element? {
            var p: Element? = el
            while (p != null && p != form) {
                if (p.tagName() == "dl" && p.hasClass("formRow")) return p
                if (p.hasClass("formRow")) return p
                p = p.parent()
            }
            return null
        }

        fun radioOptionLabel(input: Element): String {
            val parent = input.parent()
            if (parent != null && parent.tagName() == "label") {
                val own = parent.selectFirst(".iconic-label, .inputTypes-label")
                if (own != null) {
                    val text = cleanText(own.text())
                    if (text.isNotEmpty()) return text
                }
                val text = cleanText(parent.clone().apply { select("input, i, svg").remove() }.text())
                if (text.isNotEmpty()) return text
            }
            val id = input.id()
            if (id.isNotBlank()) {
                val byFor = form.selectFirst("label[for=$id]")?.text()?.let { cleanText(it) }
                if (!byFor.isNullOrBlank()) return byFor
            }
            return ""
        }

        for (el in controls) {
            val name = el.attr("name")
            if (name.isBlank()) continue
            val tag = el.tagName()
            val rawType = if (tag == "input") el.attr("type").ifBlank { "text" }.lowercase() else tag
            if (rawType in setOf("hidden", "submit", "button", "reset", "image", "file")) {
                if (rawType == "hidden") hidden[name] = el.attr("value")
                continue
            }
            if (rawType == "checkbox" && name == "_xfToken") continue
            if (!seen.add(name)) continue
            val row = nearestRow(el)
            val rowLabel = cleanText(
                row?.selectFirst("label.formRow-label, dt, .formRow-label")?.text()
                    ?: el.attr("aria-label").ifBlank { el.attr("placeholder") }
            )
            val labelFor = el.id().takeIf { it.isNotBlank() }?.let { id ->
                form.selectFirst("label[for=$id]")?.let { cleanText(it.text()) }
            }
            val label = listOfNotNull(labelFor, rowLabel, el.attr("placeholder")).firstOrNull { it.isNotBlank() }
                ?: name.removePrefix("custom_fields[").removeSuffix("]")
            val required = el.hasAttr("required") || el.attr("aria-required") == "true" ||
                (rawType == "radio" && radioGroups[name].orEmpty().any { it.hasAttr("required") })
            val placeholder = el.attr("placeholder").ifBlank {
                row?.selectFirst(".formRow-explain")?.text()?.let { cleanText(it) }?.take(40).orEmpty()
            }

            when (rawType) {
                "textarea" -> fields.add(
                    FormField(
                        name = name,
                        type = "textarea",
                        label = label,
                        value = el.text(),
                        required = required,
                        placeholder = placeholder
                    )
                )
                "select" -> {
                    val options = el.select("option").mapNotNull { o ->
                        val v = o.attr("value")
                        SelectOption(v, cleanText(o.text()).ifEmpty { v })
                    }.filter { it.value.isNotEmpty() }
                    val selected = el.selectFirst("option[selected]")?.attr("value")
                        ?: options.firstOrNull()?.value.orEmpty()
                    fields.add(
                        FormField(
                            name = name,
                            type = "select",
                            label = label,
                            value = selected,
                            required = required,
                            options = options
                        )
                    )
                }
                "radio" -> {
                    val group = radioGroups[name].orEmpty()
                    val options = group.mapNotNull { input ->
                        val v = input.attr("value")
                        if (v.isEmpty()) null else SelectOption(v, radioOptionLabel(input).ifBlank { v })
                    }.distinctBy { it.value }
                    if (options.isEmpty()) continue
                    val selected = group.firstOrNull { it.hasAttr("checked") }?.attr("value")
                        ?: options.first().value
                    fields.add(
                        FormField(
                            name = name,
                            type = "radio",
                            label = rowLabel.ifBlank { "选项" },
                            value = selected,
                            required = required,
                            options = options
                        )
                    )
                }
                "checkbox" -> {
                    val ownLabel = el.parent()?.takeIf { it.tagName() == "label" }?.let { l ->
                        cleanText(l.clone().apply { select("input").remove() }.text())
                    }
                    fields.add(
                        FormField(
                            name = name,
                            type = "checkbox",
                            label = ownLabel?.takeIf { it.isNotBlank() } ?: label,
                            value = el.attr("value").ifEmpty { "1" },
                            required = required
                        )
                    )
                }
                else -> {
                    val type = when (rawType) {
                        "email", "password", "tel", "number", "url", "date", "search" -> rawType
                        else -> "text"
                    }
                    fields.add(
                        FormField(
                            name = name,
                            type = type,
                            label = label,
                            value = el.attr("value"),
                            required = required,
                            placeholder = placeholder
                        )
                    )
                }
            }
        }

        val submitLabel = cleanText(
            form.selectFirst("button[type=submit], input[type=submit], button:not([type])")?.let { b ->
                if (b.tagName() == "input") b.attr("value") else b.text()
            }.orEmpty()
        ).ifEmpty { "提交" }

        val messageEl = doc.select(
            ".blockMessage--error, .blockMessage--success, .formRow-error, .alert--error, .flashMessage--error, .blockMessage"
        ).firstOrNull { it.closest(".notice") == null }
        val message = cleanText(messageEl?.text().orEmpty()).takeIf { it.isNotEmpty() }

        return GenericForm(
            action = action,
            method = form.attr("method").ifBlank { "post" }.lowercase(),
            title = title,
            description = description,
            fields = fields,
            hidden = hidden,
            submitLabel = submitLabel,
            hasCaptcha = hasCaptcha,
            message = message,
            pageUrl = pageUrl,
            hasFileUpload = hasFileUpload
        )
    }

    /**
     * 解析发布资源的分类选择页（/resources/add/，模板 xfrm_resource_add_chooser）。
     * 每个可发布的子分类是一行 .block-row--clickable，标题链接指向 /resources/categories/<id>/add/。
     */
    fun parseResourceChooser(html: String): ResourceChooser {
        val doc = Jsoup.parse(html, BASE)
        val title = cleanText(
            doc.selectFirst(".p-title-value")?.text()
                ?: doc.title().substringBefore(" | ")
        ).ifEmpty { "发布资源" }
        val links = doc.select(".block--treeEntryChooser a[href]").let { list ->
            if (list.isNotEmpty()) list else doc.select("a[href*='/resources/categories/'][href*='/add']")
        }
        val items = mutableListOf<ResourceChooserItem>()
        val seen = mutableSetOf<String>()
        for (a in links) {
            val url = abs(a.attr("href"), BASE) ?: continue
            if (!Regex("""/resources/categories/[^/]+/add/?$""").containsMatchIn(url)) continue
            val t = cleanText(a.text())
            if (t.isEmpty() || !seen.add(url)) continue
            val row = a.closest(".block-row") ?: a.closest(".contentRow") ?: a.parent()
            val desc = row?.selectFirst(".contentRow-minor")?.text()?.let { cleanText(it) }
                ?.takeIf { it.isNotEmpty() }
            val count = row?.selectFirst(".contentRow-suffix dd")?.text()?.let { cleanText(it) }
                ?.takeIf { it.isNotEmpty() }
            items.add(ResourceChooserItem(title = t, description = desc, count = count, url = url))
        }
        return ResourceChooser(title = title, items = items)
    }

    // ------------------------------------------------------------------ 版主面板 / 审批队列

    fun parseModeratorPanel(html: String): ModeratorPanelData {
        val doc = Jsoup.parse(html, BASE)
        val title = cleanText(doc.selectFirst(".p-title-value")?.text()).ifEmpty { "版主面板" }

        val metrics = doc.select(".iconicLinks-list li a[href]").mapNotNull { a ->
            val value = cleanText(a.selectFirst(".iconicLinks-icon")?.text())
            val label = cleanText(a.selectFirst(".iconicLinks-title")?.text())
            if (label.isEmpty()) return@mapNotNull null
            ModMetric(
                value = value.ifEmpty { "0" },
                label = label,
                url = abs(a.attr("href"), BASE)
            )
        }

        val navGroups = parseModSideNav(doc)

        val content = doc.selectFirst(".p-body-pageContent") ?: doc
        val sections = mutableListOf<ModSection>()
        for (block in content.select("> .block")) {
            val header = cleanText(block.selectFirst(".block-header")?.text())
            if (header.isEmpty()) continue
            // 统计区块使用前端 JS 图表（ct-chart），原生跳过空白图表面板
            if (block.selectFirst(".graphList, .ct-chart") != null && block.selectFirst("table.dataList-table") == null) {
                continue
            }
            val table = block.selectFirst("table.dataList-table")
            if (table != null) {
                val rows = parseModDataTable(table)
                val emptyMsg = block.selectFirst(".block-row, .blockMessage")?.let { cleanText(it.text()) }
                    ?.takeIf { rows.isEmpty() && it.isNotEmpty() }
                sections.add(ModSection(title = header, rows = rows, emptyMessage = emptyMsg))
            } else {
                val noteRows = parseUserNoteArticles(block)
                if (noteRows.isNotEmpty()) {
                    sections.add(ModSection(title = header, rows = noteRows))
                } else {
                    val msg = cleanText(block.selectFirst(".block-body")?.text()).takeIf { it.isNotEmpty() }
                    if (msg != null) {
                        sections.add(ModSection(title = header, rows = emptyList(), emptyMessage = msg))
                    }
                }
            }
        }

        return ModeratorPanelData(
            title = title,
            metrics = metrics,
            navGroups = navGroups,
            sections = sections
        )
    }

    private fun parseModSideNav(doc: Document): List<ModNavGroup> {
        val container = doc.selectFirst(".p-body-sideNavContent .block-container") ?: return emptyList()
        val groups = mutableListOf<ModNavGroup>()
        var currentTitle = "常用"
        var currentItems = mutableListOf<ModNavItem>()

        for (child in container.children()) {
            when {
                child.hasClass("block-header") || child.hasClass("block-minorHeader") -> {
                    if (currentItems.isNotEmpty()) {
                        groups.add(ModNavGroup(currentTitle, currentItems))
                        currentItems = mutableListOf()
                    }
                    val t = cleanText(child.text())
                    currentTitle = if (t == "菜单" || t.isEmpty()) "常用工具" else t
                }
                child.hasClass("block-body") -> {
                    for (a in child.select("a.blockLink[href]")) {
                        val url = abs(a.attr("href"), BASE) ?: continue
                        val label = cleanText(a.text())
                        if (label.isEmpty()) continue
                        currentItems.add(
                            ModNavItem(
                                label = label,
                                url = url,
                                selected = a.hasClass("is-selected")
                            )
                        )
                    }
                }
            }
        }
        if (currentItems.isNotEmpty()) {
            groups.add(ModNavGroup(currentTitle, currentItems))
        }
        return groups
    }

    private fun parseModDataTable(table: Element): List<ModTableRow> {
        val allRows = table.select("tr.dataList-row")
        if (allRows.isEmpty()) return emptyList()
        val headerRow = allRows.firstOrNull { it.hasClass("dataList-row--header") }
            ?: table.selectFirst("thead tr")
        val headers = headerRow?.select("th, td")?.map { cleanText(it.text()) }.orEmpty()
        val dataRows = allRows.filter {
            !it.hasClass("dataList-row--header") && !it.hasClass("dataList-row--subSection")
        }

        return dataRows.mapNotNull { tr ->
            val tds = tr.select("td.dataList-cell")
            if (tds.isEmpty()) return@mapNotNull null

            val mainCell = tds.firstOrNull { it.hasClass("dataList-cell--main") }
                ?: tds.firstOrNull { !it.hasClass("dataList-cell--image") && cleanText(it.text()).isNotEmpty() }
                ?: tds.first()
                ?: return@mapNotNull null
            val firstLink = mainCell.selectFirst(".contentRow-main a[href]")
                ?: mainCell.selectFirst("a.username[href]")
                ?: mainCell.selectFirst("a[href]")
            val primaryText = cleanText(
                mainCell.selectFirst(".dataList-mainRow, .contentRow-main")?.text() ?: mainCell.text()
            )
            if (primaryText.isEmpty()) return@mapNotNull null
            val primaryUrl = firstLink?.attr("href")?.let { abs(it, BASE) }
            val avatar = abs(tr.selectFirst("td.dataList-cell--image img, td.dataList-cell img")?.attr("src"), BASE)

            val cells = mutableListOf<Pair<String, String>>()
            var actionLabel: String? = null
            var actionUrl: String? = null

            for (i in tds.indices) {
                val td = tds[i]
                if (td === mainCell || td.hasClass("dataList-cell--image")) continue
                if (td.hasClass("dataList-cell--action") || td.hasClass("dataList-cell--iconic")) {
                    val actA = td.selectFirst("a[href]")
                    if (actA != null && actionUrl == null) {
                        actionUrl = abs(actA.attr("href"), BASE)
                        actionLabel = cleanText(actA.text()).ifEmpty {
                            cleanText(actA.attr("data-original-title").ifBlank { actA.attr("title") })
                        }.ifEmpty { "操作" }
                    }
                    continue
                }
                val value = cleanText(td.text())
                if (value.isEmpty() || value == "-") continue
                val key = headers.getOrNull(i)?.takeIf { it.isNotEmpty() } ?: "项目"
                cells.add(key to value)
            }

            ModTableRow(
                primary = primaryText,
                primaryUrl = primaryUrl,
                avatar = avatar,
                cells = cells,
                actionLabel = actionLabel,
                actionUrl = actionUrl
            )
        }
    }

    fun parseModeratorSubPage(html: String, pageUrl: String, fallbackTitle: String = "版主页面"): ModeratorSubPageData {
        val doc = Jsoup.parse(html, BASE)
        val title = cleanText(doc.selectFirst(".p-title-value")?.text())
            .ifEmpty { fallbackTitle }
        val content = doc.selectFirst(".p-body-pageContent") ?: doc
        val rows = content.select("table.dataList-table").flatMap { parseModDataTable(it) }
        val noteRows = if (rows.isEmpty()) parseUserNoteArticles(content) else emptyList()
        val sections = if (rows.isEmpty() && noteRows.isEmpty()) parseModStatSections(content) else emptyList()
        val simpleItems = if (rows.isEmpty() && noteRows.isEmpty() && sections.isEmpty()) {
            parseSimplePage(html, title).items
        } else {
            emptyList()
        }
        val emptyMsg = if (rows.isEmpty() && noteRows.isEmpty() && sections.isEmpty() && simpleItems.isEmpty()) {
            cleanText(content.selectFirst(".blockMessage")?.text()).takeIf { it.isNotEmpty() }
                ?: "暂无记录"
        } else null
        return ModeratorSubPageData(
            title = title,
            url = pageUrl,
            rows = if (rows.isNotEmpty()) rows else noteRows,
            sections = sections,
            simpleItems = simpleItems,
            emptyMessage = emptyMsg,
            nextPageUrl = doc.selectFirst("a.pageNav-jump--next")?.attr("href")?.let { abs(it, BASE) },
            prevPageUrl = doc.selectFirst("a.pageNav-jump--prev")?.attr("href")?.let { abs(it, BASE) }
        )
    }

    private fun parseUserNoteArticles(container: Element): List<ModTableRow> {
        val articles = container.select("article.message[data-content^='user-note-'], article.message:has(.noteList)")
        if (articles.isEmpty()) return emptyList()
        return articles.mapNotNull { art ->
            val users = art.select(".noteList .noteUser a.username, .noteList a.username")
            val creator = cleanText(users.getOrNull(0)?.text() ?: art.attr("data-author"))
            val targetEl = users.getOrNull(1)
            val target = cleanText(targetEl?.text())
            val targetUrl = targetEl?.attr("href")?.let { abs(it, BASE) }
                ?: users.getOrNull(0)?.attr("href")?.let { abs(it, BASE) }
            val date = art.selectFirst("time")?.let { cleanText(it.text()) }?.takeIf { it.isNotEmpty() }
            val body = art.selectFirst(".message-body .bbWrapper, .message-body")?.let { cleanText(it.text()) }
                ?.takeIf { it.isNotEmpty() }
            val avatar = abs(art.selectFirst(".message-avatar img")?.attr("src"), BASE)

            val primary = when {
                creator.isNotEmpty() && target.isNotEmpty() -> "$creator → $target"
                target.isNotEmpty() -> target
                creator.isNotEmpty() -> creator
                else -> cleanText(art.selectFirst(".noteList")?.text())
            }
            if (primary.isEmpty() && body.isNullOrBlank()) return@mapNotNull null

            val cells = mutableListOf<Pair<String, String>>()
            if (creator.isNotEmpty()) cells.add("备注人" to creator)
            if (target.isNotEmpty()) cells.add("用户" to target)
            if (!date.isNullOrBlank()) cells.add("时间" to date)
            if (!body.isNullOrBlank()) cells.add("内容" to body)

            ModTableRow(
                primary = primary.ifEmpty { "用户备注" },
                primaryUrl = targetUrl,
                avatar = avatar,
                cells = cells
            )
        }
    }

    private fun parseModStatSections(content: Element): List<ModSection> {
        val sections = mutableListOf<ModSection>()
        val blocks = content.select(".block")
        for (block in blocks) {
            if (block.selectFirst(".p-body-sideNav") != null) continue
            val headerEl = block.selectFirst("> .block-container > .block-header, > .block-header")
            val header = headerEl?.let { cleanText(it.text()) }.orEmpty()
            val secRows = mutableListOf<ModTableRow>()

            val blockRows = block.select(".block-row")
            for (br in blockRows) {
                val pairs = br.select("dl.pairs")
                if (pairs.size == 1 && br.tagName() == "dl") {
                    val k = cleanText(br.selectFirst("dt")?.text())
                    val v = cleanText(br.selectFirst("dd")?.text())
                    if (k.isNotEmpty() || v.isNotEmpty()) {
                        val link = br.selectFirst("a[href]")?.attr("href")?.let { abs(it, BASE) }
                        secRows.add(
                            ModTableRow(
                                primary = k.ifEmpty { v },
                                primaryUrl = link,
                                actionLabel = if (k.isNotEmpty()) v else null
                            )
                        )
                    }
                    continue
                }
                if (pairs.size > 1 || (pairs.size == 1 && br.tagName() != "dl")) {
                    val titleEl = br.children().firstOrNull { !it.hasClass("pairs") && it.tagName() != "dl" }
                    val rowTitle = titleEl?.let { cleanText(it.text()) }?.takeIf { it.isNotEmpty() }
                    if (rowTitle != null) {
                        val cells = pairs.mapNotNull { dl ->
                            val k = cleanText(dl.selectFirst("dt")?.text())
                            val v = cleanText(dl.selectFirst("dd")?.text())
                            if (k.isNotEmpty() && v.isNotEmpty()) k to v else null
                        }
                        val link = titleEl.selectFirst("a[href]")?.attr("href")?.let { abs(it, BASE) }
                        secRows.add(ModTableRow(primary = rowTitle, primaryUrl = link, cells = cells))
                    } else {
                        for (dl in pairs) {
                            val k = cleanText(dl.selectFirst("dt")?.text())
                            val v = cleanText(dl.selectFirst("dd")?.text())
                            if (k.isNotEmpty() || v.isNotEmpty()) {
                                val link = dl.selectFirst("a[href]")?.attr("href")?.let { abs(it, BASE) }
                                secRows.add(
                                    ModTableRow(
                                        primary = k.ifEmpty { v },
                                        primaryUrl = link,
                                        actionLabel = if (k.isNotEmpty()) v else null
                                    )
                                )
                            }
                        }
                    }
                    continue
                }
                val children = br.children()
                if (children.size == 2) {
                    val left = cleanText(children[0].text())
                    val right = cleanText(children[1].text())
                    if (left.isNotEmpty() && right.isNotEmpty()) {
                        val link = br.selectFirst("a[href]")?.attr("href")?.let { abs(it, BASE) }
                        secRows.add(ModTableRow(primary = left, primaryUrl = link, actionLabel = right))
                        continue
                    }
                }
                val text = cleanText(br.text())
                if (text.isNotEmpty()) {
                    val link = br.selectFirst("a[href]")?.attr("href")?.let { abs(it, BASE) }
                    secRows.add(ModTableRow(primary = text, primaryUrl = link))
                }
            }

            if (secRows.isEmpty()) {
                for (dl in block.select("dl.pairs, dl.formRow")) {
                    val k = cleanText(dl.selectFirst("dt")?.text())
                    val v = cleanText(dl.selectFirst("dd")?.text())
                    if (k.isNotEmpty() || v.isNotEmpty()) {
                        val link = dl.selectFirst("a[href]")?.attr("href")?.let { abs(it, BASE) }
                        secRows.add(
                            ModTableRow(
                                primary = k.ifEmpty { v },
                                primaryUrl = link,
                                actionLabel = if (k.isNotEmpty()) v else null
                            )
                        )
                    }
                }
            }

            if (secRows.isNotEmpty()) {
                sections.add(ModSection(title = header.ifEmpty { "统计" }, rows = secRows))
            }
        }
        return sections
    }

    fun parseApprovalQueue(html: String): ApprovalQueueData {
        val doc = Jsoup.parse(html, BASE)
        val title = cleanText(doc.selectFirst(".p-title-value")?.text()).ifEmpty { "审批队列" }
        val content = doc.selectFirst(".p-body-pageContent") ?: doc
        val form = content.selectFirst("form[action*='approval-queue']")
            ?: doc.selectFirst("form[action*='approval-queue']")
        val action = form?.attr("action")?.takeIf { it.isNotBlank() }?.let { abs(it, BASE) }
            ?: "$BASE/approval-queue/"
        val token = form?.selectFirst("input[name=_xfToken]")?.attr("value")
            ?: doc.selectFirst("input[name=_xfToken]")?.attr("value")
            ?: doc.selectFirst("html")?.attr("data-csrf")
            ?: ""
        val hidden = linkedMapOf<String, String>()
        form?.select("input[type=hidden][name]")?.forEach { input ->
            val n = input.attr("name")
            if (n.isNotBlank() && n != "_xfToken") hidden[n] = input.attr("value")
        }

        val items = mutableListOf<ApprovalQueueItem>()
        val scope = form ?: content
        val queueInputs = scope.select("input[type=radio][name^='queue['], select[name^='queue[']")
        val fieldNames = queueInputs.map { it.attr("name") }.filter { it.isNotBlank() }.distinct()

        fun findItemCard(control: Element, fieldName: String): Element {
            val narrow = control.closest(".approvalQueue-item, article.message, .message, .block-row--separated, .block-row")
            if (narrow != null) return narrow
            var cur: Element? = control.parent()
            while (cur != null && cur != scope) {
                val distinctFields = cur.select("input[type=radio][name^='queue['], select[name^='queue[']")
                    .map { it.attr("name") }.distinct()
                if (distinctFields.size > 1) break
                if (cur.hasClass("block") || cur.hasClass("block-container") || cur.hasClass("block-body")) {
                    return cur
                }
                cur = cur.parent()
            }
            return control.parent() ?: scope
        }

        fun radioLabel(radio: Element, value: String): String {
            val fromParent = radio.closest("label")?.let { l ->
                cleanText(l.clone().apply { select("input, .u-srOnly").remove() }.text())
            }?.takeIf { it.isNotBlank() }
            if (fromParent != null) return fromParent
            val id = radio.id().takeIf { it.isNotBlank() }
            val fromFor = id?.let {
                scope.selectFirst("label[for=$it]")?.let { l ->
                    cleanText(l.clone().apply { select("input, .u-srOnly").remove() }.text())
                }?.takeIf { t -> t.isNotBlank() }
            }
            if (fromFor != null) return fromFor
            return when (value) {
                "" -> "不处理"
                "approve" -> "批准"
                "delete" -> "删除"
                "reject" -> "拒绝"
                "spam_clean" -> "清理垃圾信息"
                else -> value
            }
        }

        for (fieldName in fieldNames) {
            val firstControl = scope.selectFirst("[name='$fieldName']") ?: continue
            val card = findItemCard(firstControl, fieldName)

            val actions = if (firstControl.tagName() == "select") {
                firstControl.select("option").map { opt ->
                    val v = opt.attr("value")
                    val lab = cleanText(opt.text()).ifEmpty { radioLabel(opt, v) }
                    SelectOption(v, lab)
                }
            } else {
                card.select("input[type=radio][name='$fieldName']").map { r ->
                    val v = r.attr("value")
                    SelectOption(v, radioLabel(r, v))
                }
            }
            val defaultAction = if (firstControl.tagName() == "select") {
                firstControl.selectFirst("option[selected]")?.attr("value").orEmpty()
            } else {
                card.selectFirst("input[type=radio][name='$fieldName'][checked]")?.attr("value").orEmpty()
            }

            val typeMatch = Regex("""queue\[([^\]]+)]\[([^\]]+)]""").find(fieldName)
            val rawType = typeMatch?.groupValues?.get(1).orEmpty()
            val rawId = typeMatch?.groupValues?.get(2).orEmpty()
            val typeLabel = when (rawType) {
                "thread" -> "主题"
                "post" -> "回复"
                "resource", "xfrm_resource" -> "资源"
                "resource_update", "xfrm_resource_update" -> "资源更新"
                "resource_rating", "xfrm_resource_rating" -> "资源评价"
                "user" -> "用户"
                "profile_post" -> "个人空间"
                "profile_post_comment" -> "空间评论"
                else -> rawType.takeIf { it.isNotEmpty() }
            }

            val titleLink = card.selectFirst(
                ".contentRow-title a[href], .block-header a[href], h3 a[href], " +
                    ".message-attribution a[href*='/threads/'], .message-attribution a[href*='/posts/'], " +
                    ".message-attribution a[href*='/resources/'], .message-attribution a[href*='/members/']"
            ) ?: card.selectFirst(".message-attribution a[href]")
            val authorEl = card.selectFirst(".message-name .username, .contentRow-minor .username, .username")
            val author = authorEl?.let { cleanText(it.text()) }?.takeIf { it.isNotEmpty() }
            val authorUrl = authorEl?.closest("a[href]")?.attr("href")?.let { abs(it, BASE) }
            val date = card.selectFirst("time")?.let { cleanText(it.text()) }?.takeIf { it.isNotEmpty() }
            val snippet = card.selectFirst(".bbWrapper, .message-body, .contentRow-snippet")
                ?.let { cleanText(it.text()) }?.take(240)?.takeIf { it.isNotEmpty() }

            val itemTitle = cleanText(
                titleLink?.text()
                    ?: card.selectFirst(".contentRow-title, .block-header, h3")?.text()
            ).ifEmpty {
                when {
                    rawType == "user" && !author.isNullOrBlank() -> "待审核用户：$author"
                    !snippet.isNullOrBlank() -> snippet.take(40)
                    rawId.isNotBlank() -> "待审核${typeLabel ?: "内容"} #$rawId"
                    else -> "待审核${typeLabel ?: "内容"}"
                }
            }
            val itemUrl = titleLink?.attr("href")?.let { abs(it, BASE) } ?: authorUrl
            val reasonInput = card.selectFirst("input[name^='reason['], textarea[name^='reason[']")
                ?.attr("name")?.takeIf { it.isNotBlank() }

            items.add(
                ApprovalQueueItem(
                    id = fieldName,
                    fieldName = fieldName,
                    title = itemTitle,
                    url = itemUrl,
                    typeLabel = typeLabel,
                    author = author,
                    authorUrl = authorUrl,
                    date = date,
                    snippet = snippet,
                    actions = actions,
                    defaultAction = defaultAction,
                    reasonFieldName = reasonInput
                )
            )
        }

        val emptyMessage = if (items.isEmpty()) {
            cleanText(content.selectFirst(".blockMessage")?.text()).takeIf { it.isNotEmpty() }
                ?: "目前没有内容等待批准。"
        } else null
        val filterUrl = content.selectFirst("[data-href*='approval-queue/filters']")
            ?.attr("data-href")?.let { abs(it, BASE) }

        return ApprovalQueueData(
            title = title,
            action = action,
            token = token,
            hidden = hidden,
            items = items,
            emptyMessage = emptyMessage,
            filterUrl = filterUrl
        )
    }

    const val BASE = "https://www.minebbs.com"
}
