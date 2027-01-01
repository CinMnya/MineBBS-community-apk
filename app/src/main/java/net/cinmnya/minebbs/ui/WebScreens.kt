package net.cinmnya.minebbs.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import net.cinmnya.minebbs.data.AuthGate
import net.cinmnya.minebbs.data.MineBbs

/**
 * 安全验证页：内嵌 WebView 打开 minebbs.com，等页面进入正常论坛模板后自动关闭。
 * 用户也可以在网页里手动完成验证，再点右上角「已完成，继续」。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ChallengeScreen(onPassed: () -> Unit) {
    var passed by remember { mutableStateOf(false) }
    val handler = remember { Handler(Looper.getMainLooper()) }
    val webBg = MaterialTheme.colorScheme.background.toArgb()
    DisposableEffect(Unit) {
        onDispose { handler.removeCallbacksAndMessages(null) }
    }
    fun finish() {
        if (!passed) {
            passed = true
            onPassed()
        }
    }
    fun poll(view: WebView) {
        if (passed || !view.isAttachedToWindow) return
        view.evaluateJavascript("(function(){return !!document.querySelector('[data-template]')})()") { v ->
            if (v == "true") {
                handler.postDelayed({ finish() }, 500)
            } else {
                handler.postDelayed({ poll(view) }, 1200)
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
    ) {
        TopBar(
            title = "安全验证",
            actions = {
                TextButton(onClick = { finish() }) { Text("已完成，继续") }
            }
        )
        key("challenge") {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        setBackgroundColor(webBg)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.userAgentString = MineBbs.userAgent
                        settings.loadWithOverviewMode = true
                        settings.useWideViewPort = true
                        val cm = CookieManager.getInstance()
                        cm.setAcceptCookie(true)
                        cm.setAcceptThirdPartyCookies(this, true)
                        webChromeClient = WebChromeClient()
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView, url: String?) {
                                poll(view)
                            }
                        }
                        loadUrl(AuthGate.challengeUrl.value ?: "${MineBbs.BASE}/")
                    }
                },
                onRelease = { it.destroy() }
            )
        }
    }
}

/** 在应用内网页里隐藏站点自带的顶栏和页脚，让它看起来更像原生页面。 */
private const val HIDE_CHROME_JS =
    "(function(){if(document.getElementById('__mb_hide'))return;" +
        "var s=document.createElement('style');s.id='__mb_hide';" +
        "s.textContent='.p-header,.p-nav,.p-navSticky,.p-sectionLinks,.p-footer,.p-footer-inner{display:none!important}" +
        ".p-body{margin-top:0!important;padding-top:8px!important}';" +
        "if(document.head)document.head.appendChild(s);})()"

/**
 * 通用网页容器：登录、发帖回帖、消息中心、下载确认等交互页面都在这里完成，不跳出应用。
 * closeOnLogin = true 时，检测到登录成功会自动返回并刷新原生页面。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebScreen(
    url: String,
    title: String,
    onBack: () -> Unit,
    closeOnLogin: Boolean = false,
    onLoggedIn: () -> Unit = {}
) {
    var pageTitle by remember { mutableStateOf(title) }
    var webRef by remember { mutableStateOf<WebView?>(null) }
    var progress by remember { mutableIntStateOf(0) }
    var loginHandled by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val webBg = MaterialTheme.colorScheme.background.toArgb()

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
    ) {
        TopBar(
            title = pageTitle.ifBlank { "网页" },
            onBack = {
                val wv = webRef
                if (wv != null && wv.canGoBack()) wv.goBack() else onBack()
            },
            actions = {
                OpenWebAction(contentDescription = "用系统浏览器打开") {
                    val target = webRef?.url?.takeIf { it.startsWith("http") } ?: url
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target)))
                    }
                }
            }
        )
        if (progress in 1..99) {
            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )
        }
        key(url) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        setBackgroundColor(webBg)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.userAgentString = MineBbs.userAgent
                        settings.setSupportZoom(true)
                        settings.builtInZoomControls = true
                        settings.displayZoomControls = false
                        settings.loadWithOverviewMode = true
                        settings.useWideViewPort = true
                        val cm = CookieManager.getInstance()
                        cm.setAcceptCookie(true)
                        cm.setAcceptThirdPartyCookies(this, true)
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                progress = newProgress
                            }
                        }
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView, u: String?) {
                                progress = 100
                                val t = view.title
                                if (!t.isNullOrBlank() && !t.contains("安全检测")) {
                                    pageTitle = t
                                }
                                view.evaluateJavascript(HIDE_CHROME_JS, null)
                                // 网页登录时默认勾选「保持登录状态」，避免第二天会话失效
                                if (u.orEmpty().contains("/login")) {
                                    view.evaluateJavascript(
                                        "(function(){var c=document.querySelector('input[name=\"remember\"]');if(c&&!c.checked){c.click();}})()",
                                        null
                                    )
                                }
                                if (closeOnLogin && !loginHandled && MineBbs.isLoggedIn()) {
                                    val current = view.url.orEmpty()
                                    if (!current.contains("/login") && !current.contains("/register")) {
                                        loginHandled = true
                                        view.postDelayed({ onLoggedIn() }, 300)
                                    }
                                }
                            }
                        }
                        setDownloadListener { dlUrl, _, _, _, _ ->
                            try {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(dlUrl)))
                            } catch (_: Exception) {
                            }
                        }
                        webRef = this
                        loadUrl(url)
                    }
                },
                onRelease = {
                    webRef = null
                    it.destroy()
                }
            )
        }
    }
}
