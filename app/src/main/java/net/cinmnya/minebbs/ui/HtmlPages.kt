package net.cinmnya.minebbs.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import net.cinmnya.minebbs.data.ConversationData
import net.cinmnya.minebbs.data.MineBbs
import net.cinmnya.minebbs.data.Post
import net.cinmnya.minebbs.data.ResourceData
import net.cinmnya.minebbs.data.ThreadData
import org.jsoup.Jsoup
import java.net.URLDecoder
import java.net.URLEncoder

private const val IMG_PREVIEW_SCHEME = "minebbs-img://"

private val DIRECT_IMAGE_URL_REGEX = Regex(
    """^https?://.+\.(?:png|jpe?g|webp|gif)(?:\?.*)?$""",
    RegexOption.IGNORE_CASE
)

private fun isEmojiOrAvatarImg(el: org.jsoup.nodes.Element, src: String): Boolean {
    if (el.hasClass("smilie") || el.hasClass("smilie--emoji") || el.hasClass("avatar") || el.hasAttr("data-shortname")) {
        return true
    }
    val lower = src.lowercase()
    return lower.startsWith("data:") ||
        lower.contains("twemoji") ||
        lower.contains("joypixels") ||
        lower.contains("/emoji") ||
        lower.contains("/smilies/")
}

private fun isImageHref(url: String): Boolean {
    val clean = url.substringBefore("#")
    if (DIRECT_IMAGE_URL_REGEX.matches(clean)) return true
    return clean.contains("/attachments/", ignoreCase = true)
}

/** 为正文内非表情/非头像图片挂上自定义预览协议，点击后用原生全屏看图器打开（无需启用 JS）。 */
private fun enhanceImagesForPreview(bodyHtml: String): String {
    if (!bodyHtml.contains("<img", ignoreCase = true)) return bodyHtml
    val doc = Jsoup.parseBodyFragment(bodyHtml, MineBbs.BASE)
    doc.outputSettings().prettyPrint(false)
    for (img in doc.select("img[src]")) {
        val rawSrc = img.attr("src").trim()
        if (rawSrc.isEmpty() || isEmojiOrAvatarImg(img, rawSrc)) continue
        val absSrc = img.absUrl("src").ifBlank { rawSrc }
        if (!absSrc.startsWith("http://") && !absSrc.startsWith("https://")) continue
        val parentLink = img.closest("a[href]")
        if (parentLink != null) {
            val href = parentLink.absUrl("href").ifBlank { parentLink.attr("href").trim() }
            if (isImageHref(href)) {
                parentLink.attr("href", IMG_PREVIEW_SCHEME + URLEncoder.encode(href, "UTF-8"))
            }
        } else {
            val encoded = URLEncoder.encode(absSrc, "UTF-8")
            img.wrap("<a class=\"img-preview\" href=\"$IMG_PREVIEW_SCHEME$encoded\"></a>")
        }
    }
    return doc.body().html()
}

/**
 * 整页 HTML 渲染：帖子页、资源详情页把「标题 + 正文 + 页脚」都放进一个满屏 WebView，
 * 由 WebView 自己负责滚动。内置正文图片全屏预览能力。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun HtmlPage(
    html: String,
    dark: Boolean,
    modifier: Modifier = Modifier,
    onLink: (String) -> Unit
) {
    val bg = if (dark) 0xFF0A0B0E.toInt() else 0xFFF4F5F7.toInt()
    val latestOnLink by rememberUpdatedState(onLink)
    var previewImage by remember { mutableStateOf<String?>(null) }

    previewImage?.let { imgUrl ->
        ImageViewerDialog(
            imageUrl = imgUrl,
            onDismiss = { previewImage = null }
        )
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = false
                settings.domStorageEnabled = false
                settings.setSupportZoom(false)
                settings.builtInZoomControls = false
                settings.displayZoomControls = false
                settings.loadWithOverviewMode = true
                settings.useWideViewPort = true
                settings.textZoom = 100
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
                setBackgroundColor(bg)
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        val url = request.url.toString()
                        if (url.startsWith(IMG_PREVIEW_SCHEME)) {
                            val decoded = runCatching {
                                URLDecoder.decode(url.removePrefix(IMG_PREVIEW_SCHEME), "UTF-8")
                            }.getOrNull()
                            if (!decoded.isNullOrBlank()) {
                                previewImage = decoded
                            }
                            return true
                        }
                        if (DIRECT_IMAGE_URL_REGEX.matches(url.substringBefore("#"))) {
                            previewImage = url
                            return true
                        }
                        if (url.startsWith("http://") || url.startsWith("https://")) {
                            latestOnLink(url)
                            return true
                        }
                        if (url.startsWith("mailto:") || url.startsWith("tel:")) {
                            try {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            } catch (_: Exception) {
                            }
                            return true
                        }
                        return true
                    }
                }
                tag = html
                loadDataWithBaseURL("${MineBbs.BASE}/", html, "text/html", "utf-8", null)
            }
        },
        update = { webView ->
            webView.setBackgroundColor(bg)
            if (webView.tag != html) {
                webView.tag = html
                webView.loadDataWithBaseURL("${MineBbs.BASE}/", html, "text/html", "utf-8", null)
            }
        },
        onRelease = { it.destroy() }
    )
}

private const val PAGE_CSS = """
*{box-sizing:border-box;-webkit-tap-highlight-color:transparent}
html{margin:0;padding:0}
html.light{--bg:#F4F5F7;--fg:#111317;--muted:#6B7280;--line:#EBECEF;--card:#FFFFFF;--code:#ECEEF2;--link:#1E6BFF;--quote:rgba(30,107,255,.06);--pill-bg:#E8F0FF;--pill-fg:#0E44B8;}
html.dark{--bg:#0A0B0E;--fg:#F0F2F5;--muted:#8C93A3;--line:#1D2028;--card:#14161B;--code:#1E2128;--link:#4F8BFF;--quote:rgba(79,139,255,.12);--pill-bg:#18243E;--pill-fg:#C8DCFF;}
body{margin:0;padding:0;background:var(--bg);color:var(--fg);font-family:-apple-system,"Noto Sans SC",Roboto,"Helvetica Neue",sans-serif;font-size:15.5px;line-height:1.75;overflow-wrap:anywhere;word-break:break-word;-webkit-text-size-adjust:100%;}
a{color:var(--link);text-decoration:none}
img,video{max-width:100%!important;height:auto!important}
img.smilie,.smilie,.smilie--emoji,img[data-shortname],img[src*="twemoji"],img[src*="joypixels"],img[src*="/emoji"],img[src*="/smilies/"]{width:1.25em!important;height:1.25em!important;max-width:1.25em!important;vertical-align:-0.22em;display:inline-block!important;margin:0 .08em}
iframe{max-width:100%}
.bbImageWrapper{display:inline-block;max-width:100%}
.bbImage{max-width:100%;height:auto}
hr{border:none;border-top:1px solid var(--line);margin:14px 0}
ul,ol{padding-left:22px;margin:6px 0}
li{margin:2px 0}
blockquote{margin:8px 0;padding:8px 12px;border-left:3px solid var(--link);background:var(--quote);color:var(--muted);border-radius:0 4px 4px 0}
blockquote .bbCodeBlock{margin:4px 0}
pre{margin:8px 0;padding:10px 12px;overflow-x:auto;font-size:13px;line-height:1.55;background:var(--code);border-radius:6px;-webkit-overflow-scrolling:touch}
code{font-family:"Roboto Mono",ui-monospace,monospace;background:var(--code);padding:1px 4px;border-radius:3px;font-size:13px}
pre code{padding:0;background:transparent}
.bbCodeBlock{margin:8px 0;border:1px solid var(--line);border-radius:6px;overflow:hidden;background:var(--card)}
.bbCodeBlock-title{padding:5px 10px;font-size:12px;color:var(--muted);border-bottom:1px solid var(--line);background:var(--code)}
table{border-collapse:collapse;width:100%;margin:8px 0;font-size:13px;display:block;overflow-x:auto}
th,td{border:1px solid var(--line);padding:5px 7px;text-align:left}
.bbCodeSpoiler-content{padding:6px 10px;border:1px solid var(--line);border-radius:4px;background:var(--card)}
.md-block{margin:2px 0}
.md-block>:first-child{margin-top:0}
.md-block>:last-child{margin-bottom:0}
.md-block h1,.md-block h2,.md-block h3,.md-block h4,.md-block h5,.md-block h6{margin:14px 0 8px;font-weight:700;line-height:1.42}
.md-block h1{font-size:21px}
.md-block h2{font-size:19px}
.md-block h3{font-size:17px}
.md-block h4,.md-block h5,.md-block h6{font-size:15.5px}
.md-block p{margin:8px 0}
.md-block ul,.md-block ol{padding-left:22px}
.md-block img{max-width:100%;height:auto;border-radius:4px}
.head{padding:14px 14px 12px;background:var(--card);border-bottom:1px solid var(--line)}
.head .label{display:inline-block;background:var(--pill-bg);color:var(--pill-fg);font-size:12px;line-height:1.5;padding:1px 7px;border-radius:3px;margin-right:6px;font-weight:500;vertical-align:2px}
.head .muted{font-size:12.5px;color:var(--muted)}
.head h1{margin:8px 0 0;font-size:21px;line-height:1.42;font-weight:700}
.head .headmeta{margin-top:8px;font-size:12.5px;color:var(--muted);display:flex;flex-wrap:wrap;gap:4px 10px;align-items:center}
.author-link{display:inline-flex;align-items:center;gap:6px;color:var(--fg);text-decoration:none;vertical-align:middle}
.author-link .avatar{width:22px;height:22px;border-radius:50%;object-fit:cover;background:var(--code);flex:none}
.author-link .name{font-weight:600;color:var(--fg)}
.meta a.author-link{gap:8px}
.meta a.author-link .avatar{width:30px;height:30px}
.meta a.author-link .author{color:var(--fg);font-weight:600;font-size:13.5px}
.post{padding:12px 14px 14px;background:var(--bg)}
.post+.post{border-top:8px solid var(--line)}
.meta{display:flex;align-items:center;flex-wrap:wrap;gap:5px 8px;margin-bottom:8px;font-size:12.5px;color:var(--muted)}
.meta .avatar{width:30px;height:30px;border-radius:50%;object-fit:cover;background:var(--code);flex:none}
.meta .author{color:var(--fg);font-weight:600;font-size:13.5px}
.meta .tag{background:var(--quote);padding:0 5px;border-radius:3px;font-size:11.5px}
.meta .op{background:var(--pill-bg);color:var(--pill-fg);padding:0 5px;border-radius:3px;font-size:11px;font-weight:500}
.meta .right{margin-left:auto;display:flex;gap:8px;align-items:center}
.reacts{margin-top:10px;font-size:12px;color:var(--muted)}
.modbar{margin-top:10px;padding-top:8px;border-top:1px dashed var(--line);display:flex;flex-wrap:wrap;gap:6px 10px;font-size:12px}
.modbar a{color:var(--muted);background:var(--code);padding:2px 8px;border-radius:4px}
.next{display:block;margin:16px 14px 6px;padding:11px;text-align:center;background:var(--pill-bg);color:var(--pill-fg);border-radius:8px;font-weight:600;font-size:14px}
.res-top{display:flex;gap:12px;align-items:flex-start}
.res-icon{width:56px;height:56px;border-radius:8px;object-fit:cover;background:var(--code);flex:none}
.res-titlewrap{flex:1;min-width:0}
.res-titlewrap h1{margin:4px 0 0}
.tags{margin-top:8px;font-size:12px;color:var(--muted)}
.fields{margin:12px 14px 0;padding:10px 12px;background:var(--card);border:1px solid var(--line);border-radius:8px}
.frow{display:flex;gap:10px;padding:4px 0;font-size:13px}
.fname{width:86px;flex:none;color:var(--muted)}
.fval{flex:1;min-width:0;color:var(--fg);line-height:1.55}
.section{margin:16px 14px 0;font-size:15px;font-weight:700;color:var(--fg)}
.res-body{padding:8px 14px 14px}
.notice{margin:16px 14px;padding:10px 12px;text-align:center;font-size:13px;color:var(--muted);background:var(--card);border:1px solid var(--line);border-radius:8px}
.deleted-banner{margin-top:8px;padding:7px 10px;font-size:12.5px;line-height:1.5;color:#DC2626;background:rgba(220,38,38,.08);border:1px solid rgba(220,38,38,.25);border-radius:8px}
html.dark .deleted-banner{color:#F87171;background:rgba(248,113,113,.12);border-color:rgba(248,113,113,.3)}
.postAttachments{margin-top:10px;padding-top:8px;border-top:1px solid var(--line);display:flex;flex-direction:column;gap:8px}
.attItem{display:flex;flex-wrap:wrap;align-items:center;gap:6px 8px}
.attThumb{display:block;max-width:220px;max-height:220px;border-radius:6px;object-fit:cover}
.attName{font-size:13px;color:var(--link)}
.attMeta{font-size:11.5px;color:var(--muted)}
"""

private const val DEFAULT_AVATAR_SVG =
    "data:image/svg+xml;utf8,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 64 64'%3E%3Crect width='64' height='64' fill='%23CBD5E1'/%3E%3Ccircle cx='32' cy='25' r='11' fill='%23FFFFFF'/%3E%3Cpath d='M12 56c2-11 10-18 20-18s18 7 20 18' fill='%23FFFFFF'/%3E%3C/svg%3E"

private fun avatarOrDefault(avatar: String?): String =
    avatar?.takeIf { it.isNotBlank() } ?: DEFAULT_AVATAR_SVG

private fun shell(dark: Boolean, body: String): String {
    val cls = if (dark) "dark" else "light"
    return "<!DOCTYPE html><html class=\"$cls\"><head><meta charset=\"utf-8\">" +
        "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1, maximum-scale=1\">" +
        "<style>$PAGE_CSS</style></head><body>$body</body></html>"
}

/** 帖子页整页 HTML：标题、主楼与回复、下一页入口和声明都在里面。 */
fun buildThreadPage(data: ThreadData, dark: Boolean): String {
    val sb = StringBuilder()
    sb.append("<header class=\"head\"><div>")
    if (!data.prefix.isNullOrBlank()) {
        sb.append("<span class=\"label\">").append(escapeHtml(data.prefix)).append("</span>")
    }
    if (!data.date.isNullOrBlank()) {
        sb.append("<span class=\"muted\">").append(escapeHtml(data.date)).append("</span>")
    }
    sb.append("</div><h1>").append(escapeHtml(data.title)).append("</h1>")
    val hasAuthor = !data.author.isNullOrBlank()
    val extras = listOfNotNull(
        (data.posts.size - 1).takeIf { it > 0 }?.let { "$it 条回复" },
        data.nextPageUrl?.takeIf { it.isNotBlank() }?.let { "还有下一页" }
    )
    if (hasAuthor || extras.isNotEmpty()) {
        sb.append("<div class=\"headmeta\">")
        if (hasAuthor) {
            appendInlineAuthor(sb, data.author, data.authorAvatar, data.authorUrl)
        }
        if (extras.isNotEmpty()) {
            sb.append("<span>").append(escapeHtml(extras.joinToString(" · "))).append("</span>")
        }
        sb.append("</div>")
    }
    if (!data.deletedNotice.isNullOrBlank()) {
        sb.append("<div class=\"deleted-banner\">已删除 · ").append(escapeHtml(data.deletedNotice)).append("</div>")
    }
    sb.append("</header><main>")

    for (p in data.posts) {
        appendPost(sb, p)
    }
    sb.append("</main>")

    if (!data.nextPageUrl.isNullOrBlank()) {
        sb.append("<a class=\"next\" href=\"").append(escapeHtml(data.nextPageUrl)).append("\">继续阅读下一页</a>")
    }
    return shell(dark, sb.toString())
}

private fun appendInlineAuthor(sb: StringBuilder, name: String, avatar: String?, url: String?) {
    if (!url.isNullOrBlank()) {
        sb.append("<a class=\"author-link\" href=\"").append(escapeHtml(url)).append("\">")
    } else {
        sb.append("<span class=\"author-link\">")
    }
    sb.append("<img class=\"avatar\" src=\"").append(escapeHtml(avatarOrDefault(avatar))).append("\" alt=\"\">")
    sb.append("<span class=\"name\">").append(escapeHtml(name)).append("</span>")
    if (!url.isNullOrBlank()) sb.append("</a>") else sb.append("</span>")
}

private fun appendPostAuthor(sb: StringBuilder, name: String, avatar: String?, url: String?) {
    if (!url.isNullOrBlank()) {
        sb.append("<a class=\"author-link\" href=\"").append(escapeHtml(url)).append("\">")
    }
    sb.append("<img class=\"avatar\" src=\"").append(escapeHtml(avatarOrDefault(avatar))).append("\" alt=\"\">")
    sb.append("<span class=\"author\">").append(escapeHtml(name)).append("</span>")
    if (!url.isNullOrBlank()) sb.append("</a>")
}

private fun appendPost(sb: StringBuilder, p: Post) {
    sb.append("<section class=\"post\">")
    if (!p.deletedNotice.isNullOrBlank()) {
        sb.append("<div class=\"deleted-banner\" style=\"margin-top:0;margin-bottom:8px\">")
            .append(escapeHtml(p.deletedNotice)).append("</div>")
    }
    sb.append("<div class=\"meta\">")
    appendPostAuthor(sb, p.author, p.avatar, p.authorUrl)
    if (p.isStarter) sb.append("<span class=\"op\">楼主</span>")
    if (!p.userTitle.isNullOrBlank()) {
        sb.append("<span class=\"tag\">").append(escapeHtml(p.userTitle)).append("</span>")
    }
    val right = listOfNotNull(p.floor?.takeIf { it.isNotBlank() }, p.date?.takeIf { it.isNotBlank() })
    if (right.isNotEmpty()) {
        sb.append("<span class=\"right\">")
        right.forEach { sb.append("<span>").append(escapeHtml(it)).append("</span>") }
        sb.append("</span>")
    }
    sb.append("</div><div class=\"body\">").append(enhanceImagesForPreview(p.bodyHtml)).append("</div>")
    if (!p.reactions.isNullOrBlank()) {
        sb.append("<div class=\"reacts\">").append(escapeHtml(p.reactions)).append("</div>")
    }
    if (p.modActions.isNotEmpty()) {
        sb.append("<div class=\"modbar\">")
        for (act in p.modActions) {
            sb.append("<a href=\"").append(escapeHtml(act.url)).append("\">")
                .append(escapeHtml(act.label)).append("</a>")
        }
        sb.append("</div>")
    }
    sb.append("</section>")
}

/** 资源详情页整页 HTML（下载/讨论按钮保留为原生底栏，不放进网页）。 */
fun buildResourcePage(r: ResourceData, dark: Boolean): String {
    val sb = StringBuilder()
    sb.append("<header class=\"head\"><div class=\"res-top\">")
    if (!r.icon.isNullOrBlank()) {
        sb.append("<img class=\"res-icon\" src=\"").append(escapeHtml(r.icon)).append("\" alt=\"\">")
    }
    sb.append("<div class=\"res-titlewrap\"><div>")
    if (!r.prefix.isNullOrBlank()) sb.append("<span class=\"label\">").append(escapeHtml(r.prefix)).append("</span>")
    if (!r.version.isNullOrBlank()) sb.append("<span class=\"muted\">").append(escapeHtml(r.version)).append("</span>")
    sb.append("</div><h1>").append(escapeHtml(r.title)).append("</h1></div></div>")
    val hasAuthor = !r.author.isNullOrBlank()
    if (hasAuthor || !r.created.isNullOrBlank()) {
        sb.append("<div class=\"headmeta\">")
        if (hasAuthor) {
            appendInlineAuthor(sb, r.author, r.authorAvatar, r.authorUrl)
        }
        if (!r.created.isNullOrBlank()) {
            sb.append("<span>").append(escapeHtml(r.created)).append("</span>")
        }
        sb.append("</div>")
    }
    if (r.tags.isNotEmpty()) {
        sb.append("<div class=\"tags\">").append(escapeHtml(r.tags.joinToString("  ") { "#$it" })).append("</div>")
    }
    sb.append("</header>")

    if (r.fields.isNotEmpty()) {
        sb.append("<div class=\"fields\">")
        for (f in r.fields) {
            sb.append("<div class=\"frow\"><span class=\"fname\">").append(escapeHtml(f.name))
                .append("</span><span class=\"fval\">").append(escapeHtml(f.value)).append("</span></div>")
        }
        sb.append("</div>")
    }
    if (r.bodyHtml.isNotBlank()) {
        sb.append("<h2 class=\"section\">介绍</h2>")
        sb.append("<div class=\"res-body\">").append(enhanceImagesForPreview(r.bodyHtml)).append("</div>")
    }
    return shell(dark, sb.toString())
}

/** 私信会话整页 HTML：标题、全部消息和关闭提示。 */
fun buildConversationPage(data: ConversationData, dark: Boolean): String {
    val sb = StringBuilder()
    sb.append("<header class=\"head\"><h1>").append(escapeHtml(data.title)).append("</h1>")
    val bits = listOfNotNull(
        data.participants?.takeIf { it.isNotBlank() }?.let { "参与者 $it 人" },
        "${data.messages.size} 条消息"
    )
    sb.append("<div class=\"headmeta\"><span>").append(escapeHtml(bits.joinToString(" · "))).append("</span></div></header><main>")
    for (m in data.messages) {
        sb.append("<section class=\"post\"><div class=\"meta\">")
        appendPostAuthor(sb, m.author, m.avatar, m.authorUrl)
        if (m.isMine) sb.append("<span class=\"op\">我</span>")
        if (!m.userTitle.isNullOrBlank()) {
            sb.append("<span class=\"tag\">").append(escapeHtml(m.userTitle)).append("</span>")
        }
        if (!m.date.isNullOrBlank()) {
            sb.append("<span class=\"right\"><span>").append(escapeHtml(m.date)).append("</span></span>")
        }
        sb.append("</div><div class=\"body\">").append(enhanceImagesForPreview(m.bodyHtml)).append("</div></section>")
    }
    if (data.closed) {
        sb.append("<div class=\"notice\">此私信已对新回复关闭</div>")
    }
    sb.append("</main>")
    return shell(dark, sb.toString())
}
