package io.github.mcfreeman92.tvremote.data

import android.content.Context
import android.util.Base64

/**
 * The paired TV. Nothing secret: its last address, the name it advertises on the network (to find it again when
 * the DHCP address changes) and the public certificate it showed when pairing.
 */
class SavedTv(val host: String, val name: String?, val certificate: ByteArray) {
    val label: String get() = name ?: host

    fun withHost(newHost: String) = SavedTv(newHost, name, certificate)
}

class TvStore(context: Context) {
    private val prefs = context.getSharedPreferences("tv", Context.MODE_PRIVATE)

    fun load(): SavedTv? {
        val host = prefs.getString(HOST, null) ?: return null
        val certificate = prefs.getString(CERTIFICATE, null)?.let { Base64.decode(it, Base64.NO_WRAP) } ?: return null
        return SavedTv(host, prefs.getString(NAME, null), certificate)
    }

    fun save(tv: SavedTv) {
        prefs.edit()
            .putString(HOST, tv.host)
            .putString(NAME, tv.name)
            .putString(CERTIFICATE, Base64.encodeToString(tv.certificate, Base64.NO_WRAP))
            .apply()
    }

    fun clear() = prefs.edit().clear().apply()

    private companion object {
        const val HOST = "host"
        const val NAME = "name"
        const val CERTIFICATE = "certificate"
    }
}
