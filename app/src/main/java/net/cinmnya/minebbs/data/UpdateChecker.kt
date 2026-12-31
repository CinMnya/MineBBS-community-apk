package net.cinmnya.minebbs.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

data class UpdateResult(
    val ok: Boolean,
    val newer: Boolean = false,
    val version: String? = null,
    val notes: String? = null,
    val downloadUrl: String? = null,
    val pageUrl: String? = null,
    val message: String? = null,
    val size: Long? = null,
    val sha256: String? = null,
    val urls: List<String> = emptyList()
)

/**
 * 更新检查：先读 Cloudflare Pages 上的 latest.json，读不到再查 GitHub Release。
 * 两个源同时发请求，谁先给出有效结果就用谁，弱网下也不用干等一个超时。
 */
object UpdateChecker {
    /** Cloudflare Pages 项目地址，发布时把 latest.json 和 APK 一起放上去。 */
    const val PAGES_BASE = "https://minebbs-community.pages.dev"

    private const val REPO = "CinMnya/MineBBS-community-apk"
    private const val GITHUB_LATEST = "https://api.github.com/repos/$REPO/releases/latest"
    private const val GITHUB_TAG = "https://github.com/$REPO/releases/tag"
    private const val GITHUB_DOWNLOAD = "https://github.com/$REPO/releases/download"

    private val client = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .callTimeout(9, TimeUnit.SECONDS)
        .build()

    fun pagesManifestUrl(): String = "$PAGES_BASE/latest.json"

    /** 比较版本号，latest 比 current 新时返回 true。 */
    fun isNewerVersion(latest: String, current: String): Boolean {
        val a = versionParts(latest)
        val b = versionParts(current)
        val n = maxOf(a.size, b.size)
        for (i in 0 until n) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    private fun versionParts(v: String): List<Int> =
        v.trim().removePrefix("v").removePrefix("V")
            .split(Regex("[^0-9]+"))
            .filter { it.isNotEmpty() }
            .map { it.toIntOrNull() ?: 0 }

    /**
     * 解析 Cloudflare Pages 上的 latest.json：
     * {"version":"0.10.0","notes":"...","apk":"MineBBS-Community-v0.10.0.apk","size":123,"sha256":"..."}
     */
    internal fun parsePagesManifest(
        body: String,
        currentVersion: String,
        baseUrl: String = PAGES_BASE
    ): UpdateResult? {
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return null
        val version = json.optString("version").trim().removePrefix("v").removePrefix("V")
        if (version.isBlank()) return null
        val apk = json.optString("apk").trim()
        val primary = when {
            apk.startsWith("http://") || apk.startsWith("https://") -> apk
            apk.isNotBlank() -> baseUrl.trimEnd('/') + "/" + apk.trimStart('/')
            else -> null
        }
        val size = json.optLong("size", -1L).takeIf { it > 0 }
        val sha = json.optString("sha256").trim().takeIf { it.isNotEmpty() }
        val page = json.optString("page").trim().takeIf { it.startsWith("http") }
        return UpdateResult(
            ok = true,
            newer = isNewerVersion(version, currentVersion),
            version = version,
            notes = json.optString("notes").trim().takeIf { it.isNotEmpty() },
            downloadUrl = primary,
            pageUrl = page ?: "$GITHUB_TAG/v$version",
            size = size,
            sha256 = sha,
            urls = buildUrls(version, primary),
        )
    }

    /** 解析 GitHub Release 接口返回的 JSON。 */
    internal fun parseGithubRelease(body: String, currentVersion: String): UpdateResult? {
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return null
        val tag = json.optString("tag_name").trim()
        val version = tag.removePrefix("v").removePrefix("V")
        if (version.isBlank()) return null
        var apkUrl: String? = null
        val assets = json.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val a = assets.optJSONObject(i) ?: continue
                if (a.optString("name").endsWith(".apk", ignoreCase = true)) {
                    apkUrl = a.optString("browser_download_url").takeIf { it.isNotBlank() }
                    if (apkUrl != null) break
                }
            }
        }
        val size = assets?.let { arr ->
            (0 until arr.length())
                .mapNotNull { arr.optJSONObject(it) }
                .firstOrNull { it.optString("name").endsWith(".apk", ignoreCase = true) }
                ?.optLong("size", -1L)
                ?.takeIf { it > 0 }
        }
        return UpdateResult(
            ok = true,
            newer = isNewerVersion(version, currentVersion),
            version = version,
            notes = json.optString("body").trim().takeIf { it.isNotEmpty() },
            downloadUrl = apkUrl,
            pageUrl = json.optString("html_url").takeIf { it.isNotBlank() },
            size = size,
            urls = buildUrls(version, apkUrl),
        )
    }

    private fun buildUrls(version: String, primary: String?): List<String> {
        val github = "$GITHUB_DOWNLOAD/v$version/MineBBS-Community-v$version.apk"
        val pages = "$PAGES_BASE/MineBBS-Community-v$version.apk"
        return listOfNotNull(primary, pages, github)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
    }

    suspend fun check(currentVersion: String): UpdateResult = withContext(Dispatchers.IO) {
        coroutineScope {
            val pages = async { runCatching { fetchPages(currentVersion) } }
            val github = async { runCatching { fetchGithub(currentVersion) } }

            val pagesResult = pages.await()
            if (pagesResult.isSuccess) {
                github.cancel()
                return@coroutineScope pagesResult.getOrThrow()
            }
            val githubResult = github.await()
            if (githubResult.isSuccess) {
                return@coroutineScope githubResult.getOrThrow()
            }
            val a = describe(pagesResult.exceptionOrNull())
            val b = describe(githubResult.exceptionOrNull())
            UpdateResult(false, message = "检查更新失败（Cloudflare：$a；GitHub：$b）")
        }
    }

    private fun fetchPages(currentVersion: String): UpdateResult {
        val body = get(pagesManifestUrl(), currentVersion)
        return parsePagesManifest(body, currentVersion)
            ?: throw IllegalStateException("更新信息格式不对")
    }

    private fun fetchGithub(currentVersion: String): UpdateResult {
        val req = Request.Builder()
            .url(GITHUB_LATEST)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "MineBBS-Community-Android/$currentVersion")
            .build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val msg = when (resp.code) {
                    403, 429 -> "请求太频繁或受限（HTTP ${resp.code}）"
                    404 -> "还没有发布版本"
                    else -> "HTTP ${resp.code}"
                }
                throw IllegalStateException(msg)
            }
            return parseGithubRelease(body, currentVersion)
                ?: throw IllegalStateException("更新信息格式不对")
        }
    }

    private fun get(url: String, currentVersion: String): String {
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Cache-Control", "no-cache")
            .header("User-Agent", "MineBBS-Community-Android/$currentVersion")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException(if (resp.code == 404) "还没有发布版本" else "HTTP ${resp.code}")
            }
            val body = resp.body?.string().orEmpty()
            if (body.isBlank()) throw IllegalStateException("返回内容为空")
            return body
        }
    }

    private fun describe(e: Throwable?): String = when (e) {
        is SocketTimeoutException -> "连接超时"
        is UnknownHostException -> "域名解析失败"
        is ConnectException -> "无法连接"
        is SSLException -> "安全连接失败"
        else -> e?.message?.takeIf { it.isNotBlank() } ?: "网络异常"
    }
}
