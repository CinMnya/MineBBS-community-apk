package net.cinmnya.minebbs

import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebSettings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import net.cinmnya.minebbs.data.AccountStore
import net.cinmnya.minebbs.data.MineBbs
import net.cinmnya.minebbs.ui.AppRoot
import net.cinmnya.minebbs.ui.MineBbsTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        MineBbs.userAgent = WebSettings.getDefaultUserAgent(this)
        AccountStore.init(this)
        // 主线程先把 CookieManager 初始化好（后续网络线程会直接读它）
        CookieManager.getInstance().setAcceptCookie(true)
        setContent {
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
