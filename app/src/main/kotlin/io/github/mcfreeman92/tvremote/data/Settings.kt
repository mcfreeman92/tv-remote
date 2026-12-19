package io.github.mcfreeman92.tvremote.data

import android.content.Context
import io.github.mcfreeman92.tvremote.Transport

/** The only app setting: which link the user chose. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var transport: Transport
        get() = prefs.getString(TRANSPORT, null)?.let { name -> Transport.entries.firstOrNull { it.name == name } } ?: Transport.WIFI
        set(value) = prefs.edit().putString(TRANSPORT, value.name).apply()

    private companion object {
        const val TRANSPORT = "transport"
    }
}
