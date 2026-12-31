package net.cinmnya.minebbs

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import net.cinmnya.minebbs.data.MineBbs
import net.cinmnya.minebbs.ui.AppSettings
import okhttp3.OkHttpClient
import java.io.IOException

class App : Application(), SingletonImageLoader.Factory {
    override fun newImageLoader(context: Context): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                // 图片请求同样走共享 Cookie 的 OkHttp，避免被站点的防爬验证拦掉
                add(OkHttpNetworkFetcherFactory(callFactory = { imageClient(context) }))
            }
            .crossfade(true)
            .build()

    /** 图片请求单独加一层判断：开启「仅在 Wi-Fi 下加载图片」且当前是移动网络时直接放弃加载。 */
    private fun imageClient(context: Context): OkHttpClient =
        MineBbs.client.newBuilder().addInterceptor { chain ->
            if (AppSettings.wifiOnlyImages && !isOnWifi(context)) {
                throw IOException("仅在 Wi-Fi 下加载图片")
            }
            chain.proceed(chain.request())
        }.build()

    private fun isOnWifi(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        return cm.allNetworks.any { network ->
            val caps = cm.getNetworkCapabilities(network) ?: return@any false
            (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }
    }
}
