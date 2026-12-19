package io.github.mcfreeman92.tvremote.net

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import io.github.mcfreeman92.tvremote.protocol.TvRemote
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

data class FoundTv(val name: String, val host: String)

/** Finds TVs that advertise the Android TV Remote service over mDNS. Not every TV does: the app also takes an IP. */
class TvDiscovery(context: Context) {
    private val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager

    /** Emits each TV once it is resolved to an address. Runs until the collector goes away. */
    fun discover(): Flow<FoundTv> = callbackFlow {
        val oneResolveAtATime = Mutex() // NsdManager refuses concurrent resolves on older Android versions
        val listener = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(info: NsdServiceInfo) {
                launch { oneResolveAtATime.withLock { withTimeoutOrNull(RESOLVE_TIMEOUT_MS) { resolve(info) } }?.let { trySend(it) } }
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                close(IllegalStateException("mDNS error $errorCode"))
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onServiceLost(info: NsdServiceInfo) = Unit
        }
        nsd.discoverServices(TvRemote.SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        awaitClose { runCatching { nsd.stopServiceDiscovery(listener) } }
    }

    @Suppress("DEPRECATION") // the replacement needs API 34; this works everywhere we run
    private suspend fun resolve(info: NsdServiceInfo): FoundTv? = suspendCancellableCoroutine { continuation ->
        nsd.resolveService(
            info,
            object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                    if (continuation.isActive) continuation.resume(null)
                }

                override fun onServiceResolved(info: NsdServiceInfo) {
                    val host = info.host?.hostAddress
                    if (continuation.isActive) continuation.resume(host?.let { FoundTv(info.serviceName, it) })
                }
            },
        )
    }

    private companion object {
        const val RESOLVE_TIMEOUT_MS = 5_000L
    }
}
