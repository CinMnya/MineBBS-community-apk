package net.cinmnya.minebbs

import net.cinmnya.minebbs.data.Post
import net.cinmnya.minebbs.data.ResourceData
import net.cinmnya.minebbs.data.ThreadData
import net.cinmnya.minebbs.ui.buildResourcePage
import net.cinmnya.minebbs.ui.buildThreadPage
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HtmlPagesTest {

    @Test
    fun threadPageStructure() {
        val data = ThreadData(
            id = "1",
            title = "测试 <标题> & 特殊字符",
            prefix = "教程",
            author = "作者A",
            date = "昨天",
            posts = listOf(
                Post(
                    id = "post-1",
                    author = "作者A",
                    avatar = null,
                    userTitle = "Lv.2",
                    date = "昨天 10:00",
                    floor = "#1",
                    bodyHtml = "<p>正文内容</p>",
                    reactions = null,
                    isStarter = true
                ),
                Post(
                    id = "post-2",
                    author = "作者B",
                    avatar = null,
                    userTitle = null,
                    date = "今天 11:00",
                    floor = "#2",
                    bodyHtml = "<p>回复内容</p>",
                    reactions = "2 人点赞",
                    isStarter = false
                )
            ),
            nextPageUrl = "https://www.minebbs.com/threads/demo/page-2"
        )
        val html = buildThreadPage(data, dark = false)
        assertTrue(html.contains("<h1>测试 &lt;标题&gt; &amp; 特殊字符</h1>"))
        assertTrue(html.contains("教程"))
        assertTrue(html.contains("正文内容"))
        assertTrue(html.contains("回复内容"))
        assertTrue(html.contains("楼主"))
        assertTrue(html.contains("继续阅读下一页"))
        assertTrue(html.contains("page-2"))
        assertFalse("公开版本不应再出现测试期页脚", html.contains("内容来自 MineBBS"))
        assertFalse(html.contains("<script"))
    }

    @Test
    fun resourcePageStructure() {
        val r = ResourceData(
            id = "59",
            title = "测试资源",
            prefix = "内核",
            version = "v1.0",
            icon = "https://www.minebbs.com/icon.png",
            author = "作者A",
            created = "2026-01-01",
            tags = listOf("nukkit", "mot"),
            fields = listOf(net.cinmnya.minebbs.data.ResourceField("支持版本", "1.20")),
            bodyHtml = "<p>资源介绍正文</p>",
            downloadUrl = "https://www.minebbs.com/resources/x.59/download",
            downloadLabel = "下载",
            discussUrl = "https://www.minebbs.com/threads/x.1/"
        )
        val html = buildResourcePage(r, dark = true)
        assertTrue(html.contains("html class=\"dark\""))
        assertTrue(html.contains("<h1>测试资源</h1>"))
        assertTrue(html.contains("v1.0"))
        assertTrue(html.contains("#nukkit"))
        assertTrue(html.contains("支持版本"))
        assertTrue(html.contains("资源介绍正文"))
        assertFalse("公开版本不应再出现测试期页脚", html.contains("内容来自 MineBBS"))
    }
}
