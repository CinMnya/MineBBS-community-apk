package net.cinmnya.minebbs.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** 客户端本地设置，改动立即生效并写入 SharedPreferences。 */
object AppSettings {
    private const val PREFS = "client_settings"
    private var prefs: SharedPreferences? = null

    /** 0 跟随系统，1 浅色，2 深色。 */
    var themeMode by mutableIntStateOf(0)
        private set
    var markdownDefault by mutableStateOf(true)
        private set
    var wifiOnlyImages by mutableStateOf(false)
        private set
    var predictiveBack by mutableStateOf(true)
        private set
    var searchHistory by mutableStateOf<List<String>>(emptyList())
        private set
    var appVersion: String = ""
        private set

    fun init(context: Context) {
        val app = context.applicationContext
        val p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        themeMode = p.getInt("theme_mode", 0).coerceIn(0, 2)
        markdownDefault = p.getBoolean("markdown_default", true)
        wifiOnlyImages = p.getBoolean("wifi_only_images", false)
        predictiveBack = p.getBoolean("predictive_back", true)
        searchHistory = p.getString("search_history", "")
            .orEmpty()
            .split('\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(12)
        appVersion = runCatching {
            app.packageManager.getPackageInfo(app.packageName, 0).versionName
        }.getOrNull().orEmpty()
    }

    fun changeThemeMode(value: Int) {
        themeMode = value.coerceIn(0, 2)
        prefs?.edit()?.putInt("theme_mode", themeMode)?.apply()
    }

    fun changeMarkdownDefault(value: Boolean) {
        markdownDefault = value
        prefs?.edit()?.putBoolean("markdown_default", value)?.apply()
    }

    fun changeWifiOnlyImages(value: Boolean) {
        wifiOnlyImages = value
        prefs?.edit()?.putBoolean("wifi_only_images", value)?.apply()
    }

    fun changePredictiveBack(value: Boolean) {
        predictiveBack = value
        prefs?.edit()?.putBoolean("predictive_back", value)?.apply()
    }

    fun addSearchHistory(query: String) {
        val clean = query.trim().replace("\n", " ")
        if (clean.isEmpty()) return
        val next = (listOf(clean) + searchHistory.filterNot { it == clean }).take(12)
        searchHistory = next
        prefs?.edit()?.putString("search_history", next.joinToString("\n"))?.apply()
    }

    fun removeSearchHistory(query: String) {
        val next = searchHistory.filterNot { it == query }
        searchHistory = next
        prefs?.edit()?.putString("search_history", next.joinToString("\n"))?.apply()
    }

    fun clearSearchHistory() {
        searchHistory = emptyList()
        prefs?.edit()?.remove("search_history")?.apply()
    }
}
