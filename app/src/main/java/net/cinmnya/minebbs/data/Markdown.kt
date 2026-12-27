package net.cinmnya.minebbs.data

import org.commonmark.Extension
import org.commonmark.ext.autolink.AutolinkExtension
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.parser.Parser
import org.commonmark.renderer.html.HtmlRenderer
import org.jsoup.Jsoup

/**
 * MineBBS 的 Markdown 支持由站点的 xf-markdown 脚本提供：
 * 帖子原文用 [MD]...[/MD] 包住，前端再用 markdown-it 把里面的内容渲染成 HTML。
 * 客户端的正文页禁用了 JS，因此这里用同一套规则在本地完成渲染；
 * 发帖时也按同样的规则给正文套上 [MD] 标签。
 */
object Markdown {

    private val extensions: List<Extension> = listOf(
        TablesExtension.create(),
        StrikethroughExtension.create(),
        AutolinkExtension.create()
    )

    private val parser: Parser = Parser.builder()
        .extensions(extensions)
        .build()

    private val renderer: HtmlRenderer = HtmlRenderer.builder()
        .extensions(extensions)
        // 与站点的 markdown-it({linkify:true}) 一致：不解释内嵌 HTML，过滤危险链接
        .escapeHtml(true)
        .sanitizeUrls(true)
        .build()

    private const val OPEN = "\uE000"
    private const val CLOSE = "\uE001"

    /** 渲染一段 Markdown 源文为 HTML。 */
    fun render(source: String): String {
        if (source.isBlank()) return ""
        return renderer.render(parser.parse(source.replace("\r\n", "\n").trim('\n')))
    }

    /**
     * 把帖子 HTML 里的 [MD]...[/MD] 块替换为渲染后的 HTML，
     * 其余部分原样保留；被转义的 \[MD\]、\[/MD\] 会还原成普通文字。
     */
    fun renderMdBlocks(html: String): String {
        if (!html.contains("[MD]") && !html.contains("\\[MD\\]")) return html
        val safe = html
            .replace("\\[MD\\]", OPEN)
            .replace("\\[/MD\\]", CLOSE)
        val parts = safe.split("[MD]")
        if (parts.size == 1) return restoreHtml(parts[0])

        val sb = StringBuilder()
        sb.append(restoreHtml(parts[0]))
        for (i in 1 until parts.size) {
            val chunk = parts[i]
            val end = chunk.indexOf("[/MD]")
            if (end < 0) {
                // 没有闭合标签：与站点脚本一致，不按 Markdown 渲染
                sb.append("[MD]").append(restoreHtml(chunk))
                continue
            }
            val rawMd = chunk.substring(0, end)
            val rest = chunk.substring(end + 5)
            sb.append("<div class=\"md-block\">")
            sb.append(render(htmlToText(rawMd)))
            sb.append("</div>")
            sb.append(restoreHtml(rest))
        }
        return sb.toString()
    }

    /**
     * 发帖/回帖时把用户输入的 Markdown 源文包进 [MD] 标签。
     * 如果用户已经自己写了完整的 [MD]...[/MD]，则不再重复包裹。
     */
    fun wrapForPost(source: String): String {
        val text = source.replace("\r\n", "\n")
        if (text.isBlank()) return source
        if (text.contains("[MD]") && text.contains("[/MD]")) return text
        return "[MD]\n" + text.trim('\n') + "\n[/MD]"
    }

    /** 非 Markdown 区块里，把占位符还原成方括号文字。 */
    private fun restoreHtml(s: String): String =
        s.replace(OPEN, "[MD]").replace(CLOSE, "[/MD]")

    /** 把 [MD]...[/MD] 之间的 HTML 片段还原成纯文本（保留换行与实体解码）。 */
    private fun htmlToText(fragment: String): String {
        val withBreaks = Regex("(?i)<br\\s*/?>").replace(fragment, "\n")
        val body = Jsoup.parseBodyFragment(withBreaks).body()
        val text = body.wholeText()
        // 占位符位于 Markdown 源文里：转义方括号，避免被当成链接语法。
        return text
            .replace(OPEN, "\\[MD\\]")
            .replace(CLOSE, "\\[/MD\\]")
    }
}
