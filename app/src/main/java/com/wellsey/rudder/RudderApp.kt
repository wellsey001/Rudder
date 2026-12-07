package com.wellsey.rudder

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import com.wellsey.rudder.data.Reach
import com.wellsey.rudder.data.ServiceStore
import com.wellsey.rudder.notify.InstantPush
import com.wellsey.rudder.notify.RequestAlerts
import com.wellsey.rudder.ui.theme.Looks

class RudderApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ServiceStore.init(this)
        Looks.init(this)
        InstantPush.init(this)
        RequestAlerts.createChannel(this)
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
