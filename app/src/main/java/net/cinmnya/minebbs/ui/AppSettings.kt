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
    var appVersion: String = ""
        private set

    fun init(context: Context) {
        val app = context.applicationContext
        val p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        themeMode = p.getInt("theme_mode", 0).coerceIn(0, 2)
        markdownDefault = p.getBoolean("markdown_default", true)
        wifiOnlyImages = p.getBoolean("wifi_only_images", false)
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
}
