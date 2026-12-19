package io.github.mcfreeman92.tvremote.data

import android.content.Context

/** The TV chosen for Bluetooth: its Bluetooth address and name. Nothing secret (the bonding keys live in Android). */
class SavedBt(val address: String, val name: String?)

class BtStore(context: Context) {
    private val prefs = context.getSharedPreferences("bluetooth", Context.MODE_PRIVATE)

    fun load(): SavedBt? = prefs.getString(ADDRESS, null)?.let { SavedBt(it, prefs.getString(NAME, null)) }

    fun save(address: String, name: String?) = prefs.edit().putString(ADDRESS, address).putString(NAME, name).apply()

    fun clear() = prefs.edit().clear().apply()

    private companion object {
        const val ADDRESS = "address"
        const val NAME = "name"
    }
}
