package net.cinmnya.minebbs

import android.app.Application
import android.content.Context
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import net.cinmnya.minebbs.data.MineBbs

class App : Application(), SingletonImageLoader.Factory {
    override fun newImageLoader(context: Context): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                // 图片请求同样走共享 Cookie 的 OkHttp，避免被站点的防爬验证拦掉
                add(OkHttpNetworkFetcherFactory(callFactory = { MineBbs.client }))
            }
            .crossfade(true)
            .build()
}
