package net.cinmnya.minebbs

import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebSettings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import net.cinmnya.minebbs.data.AccountStore
import net.cinmnya.minebbs.data.MineBbs
import net.cinmnya.minebbs.ui.AppRoot
import net.cinmnya.minebbs.ui.AppSettings
import net.cinmnya.minebbs.ui.MineBbsTheme
import net.cinmnya.minebbs.ui.useDarkTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        MineBbs.userAgent = WebSettings.getDefaultUserAgent(this)
        AccountStore.init(this)
        AppSettings.init(this)
        // 主线程先把 CookieManager 初始化好（后续网络线程会直接读它）
        CookieManager.getInstance().setAcceptCookie(true)
        setContent {
            val dark = useDarkTheme()
            LaunchedEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(
                        android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.TRANSPARENT
                    ) { dark },
                    navigationBarStyle = SystemBarStyle.auto(
                        android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.TRANSPARENT
                    ) { dark }
                )
            }
            MineBbsTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AppRoot()
                }
            }
        }
    }
}
