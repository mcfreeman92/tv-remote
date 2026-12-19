package io.github.mcfreeman92.tvremote.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network

/** Tells when the phone's default network (normally the Wi-Fi) appears or goes away. */
class NetworkWatcher(context: Context) {
    private val connectivity = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private var callback: ConnectivityManager.NetworkCallback? = null

    fun start(onAvailable: () -> Unit, onLost: () -> Unit) {
        stop()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = onAvailable()
            override fun onLost(network: Network) = onLost()
        }
        this.callback = callback
        connectivity.registerDefaultNetworkCallback(callback)
    }

    fun stop() {
        callback?.let { runCatching { connectivity.unregisterNetworkCallback(it) } }
        callback = null
    }
}
