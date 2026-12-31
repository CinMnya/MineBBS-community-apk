package net.cinmnya.minebbs.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject

data class UpdateResult(
    val ok: Boolean,
    val newer: Boolean = false,
    val version: String? = null,
    val notes: String? = null,
    val downloadUrl: String? = null,
    val pageUrl: String? = null,
    val message: String? = null
)

/** 更新检查：读取 GitHub Release 的最新版本，不需要服务器和登录。 */
object UpdateChecker {
    private const val LATEST_URL =
        "https://api.github.com/repos/CinMnya/MineBBS-community-apk/releases/latest"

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

    suspend fun check(currentVersion: String): UpdateResult = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(LATEST_URL)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "MineBBS-Community-Android/$currentVersion")
            .build()
        try {
            MineBbs.client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = when (resp.code) {
                        403, 429 -> "检查太频繁或受到网络限制（HTTP ${resp.code}），请稍后再试"
                        else -> "检查更新失败（HTTP ${resp.code}）"
                    }
                    return@withContext UpdateResult(false, message = msg)
                }
                val json = runCatching { JSONObject(body) }.getOrNull()
                    ?: return@withContext UpdateResult(false, message = "更新信息格式不对，请稍后再试")
                val tag = json.optString("tag_name").trim()
                val version = tag.removePrefix("v").removePrefix("V")
                if (version.isBlank()) return@withContext UpdateResult(false, message = "没有找到版本信息")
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
                UpdateResult(
                    ok = true,
                    newer = isNewerVersion(version, currentVersion),
                    version = version,
                    notes = json.optString("body").trim().takeIf { it.isNotEmpty() },
                    downloadUrl = apkUrl,
                    pageUrl = json.optString("html_url").takeIf { it.isNotBlank() }
                )
            }
        } catch (e: Exception) {
            UpdateResult(false, message = "无法连接到更新服务器，请检查网络后重试")
        }
    }
}
