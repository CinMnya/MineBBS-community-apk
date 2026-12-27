package net.cinmnya.minebbs

import net.cinmnya.minebbs.data.ForumParser
import net.cinmnya.minebbs.data.Markdown
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownTest {

    private fun readSample(name: String): String =
        javaClass.classLoader!!.getResourceAsStream("samples/$name")!!
            .bufferedReader(Charsets.UTF_8).use { it.readText() }

    @Test
    fun resourceBodyRendersMdBlockFromRealSample() {
        val data = ForumParser.parseResource(readSample("05-resources-5934.html"))
        val body = data.bodyHtml
        assertFalse("不应残留 [MD] 标签", body.contains("[MD]"))
        assertFalse("不应残留 [/MD] 标签", body.contains("[/MD]"))
        assertTrue("应渲染 Markdown 标题", body.contains("<h2>项目介绍</h2>"))
        assertTrue("应渲染 Markdown 链接", body.contains("href=\"https://github.com/CloudburstMC/Nukkit\""))
        assertTrue("应渲染 Markdown 列表", body.contains("<ol>") || body.contains("<ul>"))
        assertTrue("应渲染 Markdown 代码", body.contains("<code>"))
    }

    @Test
    fun threadBodyRendersMdBlock() {
        val html = "<html data-template=\"thread_view\" data-content-key=\"thread-9\"><body>" +
            "<h1 class=\"p-title-value\">测试</h1>" +
            "<article class=\"message\" data-author=\"作者A\" data-content=\"post-1\">" +
            "<div class=\"message-body\"><div class=\"bbWrapper\">" +
            "开头文字<br />\n[MD]\n## 二级标题\n**加粗** 与 *斜体* 和 ~~删除~~\n" +
            "- 项目一\n- 项目二\n\n| A | B |\n| - | - |\n| 1 | 2 |\n[/MD]\n<br />结尾文字" +
            "</div></div></article></body></html>"
        val data = ForumParser.parseThread(html)
        val body = data.posts.first().bodyHtml
        assertFalse(body.contains("[MD]"))
        assertTrue(body.contains("<h2>二级标题</h2>"))
        assertTrue(body.contains("<strong>加粗</strong>"))
        assertTrue(body.contains("<em>斜体</em>"))
        assertTrue(body.contains("<del>删除</del>"))
        assertTrue(body.contains("<li>项目一</li>"))
        assertTrue(body.contains("<table>"))
        assertTrue(body.contains("开头文字"))
        assertTrue(body.contains("结尾文字"))
    }

    @Test
    fun unclosedMdTagStaysLiteral() {
        val out = Markdown.renderMdBlocks("<div>hi [MD]\n# 标题</div>")
        assertTrue(out.contains("[MD]"))
        assertFalse(out.contains("<h1>"))
    }

    @Test
    fun escapedMdTagBecomesPlainText() {
        val out = Markdown.renderMdBlocks("<div>写法 \\[MD\\]内容\\[/MD\\] 完</div>")
        assertTrue(out.contains("[MD]内容[/MD]"))
    }

    @Test
    fun markdownRawHtmlIsEscapedAndDangerousLinksSanitized() {
        val html = Markdown.render("<script>alert(1)</script>\n\n[点我](javascript:alert(1))")
        assertFalse(html.contains("<script>"))
        assertTrue(html.contains("&lt;script&gt;"))
        assertFalse(html.contains("javascript:alert"))
    }

    @Test
    fun wrapForPostAddsMdTags() {
        val wrapped = Markdown.wrapForPost("# 标题\n\n**粗体**")
        assertTrue(wrapped.startsWith("[MD]\n"))
        assertTrue(wrapped.endsWith("\n[/MD]"))
        assertTrue(wrapped.contains("# 标题"))
    }

    @Test
    fun wrapForPostDoesNotDoubleWrap() {
        val src = "[MD]\n# 标题\n[/MD]"
        assertTrue(Markdown.wrapForPost(src) == src)
    }

    @Test
    fun wrappedPostConvertsToHtmlWithLineBreaks() {
        val html = ForumParser.plainToHtml(Markdown.wrapForPost("# 标题\n**粗体**"))
        assertTrue(html.contains("[MD]"))
        assertTrue(html.contains("[/MD]"))
        assertTrue(html.contains("<br>"))
        assertTrue(html.contains("# 标题"))
    }
}
