package com.wellsey.rudder

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import com.wellsey.rudder.data.Reach
import com.wellsey.rudder.data.ServiceStore
import com.wellsey.rudder.notify.DownloadAlerts
import com.wellsey.rudder.notify.RequestAlerts
import com.wellsey.rudder.ui.theme.Looks

class RudderApp : Application(), coil.ImageLoaderFactory {
    /** Pictures (posters, backdrops) carry a service's custom headers too, so they load through Cloudflare Access etc. */
    override fun newImageLoader(): coil.ImageLoader = coil.ImageLoader.Builder(this)
        .okHttpClient {
            okhttp3.OkHttpClient.Builder().addInterceptor { chain ->
                val req = chain.request()
                val extra = ServiceStore.headersFor(req.url.toString())
                chain.proceed(if (extra.isEmpty()) req else req.newBuilder().apply { extra.forEach { (k, v) -> header(k, v) } }.build())
            }.build()
        }
        .crossfade(true)
        .build()

    override fun onCreate() {
        super.onCreate()
        ServiceStore.init(this)
        com.wellsey.rudder.data.Ssh.init(this)
        com.wellsey.rudder.notify.Inbox.init(this)
        com.wellsey.rudder.ui.components.ViewPrefs.init(this)
        com.wellsey.rudder.ui.components.Buzz.init(this)
        com.wellsey.rudder.data.DiskCache.init(this)
        com.wellsey.rudder.ui.components.TabletPrefs.init(this)
        com.wellsey.rudder.data.Problems.init(this)
        Looks.init(this)
        com.wellsey.rudder.ui.screens.TabPrefs.init(this)
        com.wellsey.rudder.ui.screens.HomeCards.init(this)
        com.wellsey.rudder.ui.lock.AppLock.init(this)
        RequestAlerts.createChannel(this)
        DownloadAlerts.createChannel(this)
        com.wellsey.rudder.notify.ServerAlerts.createChannel(this)
        RequestAlerts.schedule(this)
        // When you switch between Wi-Fi and mobile data, check again which address to use.
        try {
            getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) = Reach.forgetAll()
                override fun onLost(network: Network) = Reach.forgetAll()
            })
        } catch (_: Exception) {
        }
    }
}
