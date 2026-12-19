package io.github.mcfreeman92.tvremote

import kotlinx.coroutines.flow.StateFlow

/** How the phone reaches the TV. The user picks one; the choice is remembered. */
enum class Transport { WIFI, BLUETOOTH }

/** A way of talking to the TV. Both links tell the screen the truth through [state] and press keys the same way. */
interface RemoteLink {
    val state: StateFlow<UiState>

    /** The app came to the foreground. */
    fun start()

    /** The app left the foreground: stop talking to the TV. */
    fun stop()

    /** Stop right now whatever was in progress (used when the user switches to the other link). */
    fun release()

    /** Presses a key (an Android `KEYCODE_*`) on the TV. Ignored unless the link is really up. */
    fun press(keyCode: Int)

    /** Forgets the chosen TV and goes back to choosing one. */
    fun forget()
}

/** The Bluetooth link also lets the user pick one of the already paired devices. */
interface BluetoothLink : RemoteLink {
    fun choose(address: String)

    /** Look at the Bluetooth state again (after a permission was granted, the list changed, …). */
    fun refresh()
}

/** What happened to a request to open a screen on the TV. The TV never answers: [Sent] only means "we sent it". */
enum class LaunchResult { Sent, NotConnected, TvRefusesLinks, NeedsWifi }

/**
 * Links that open screens of the TV's own Settings. They are `intent:` URIs; whether the TV box accepts them from
 * a remote is not documented, so they live here, in one place, to be changed after trying them on the real TV.
 */
object TvLinks {
    const val DATE_SETTINGS = "intent:#Intent;action=android.settings.DATE_SETTINGS;end"
    const val SETTINGS = "intent:#Intent;action=android.settings.SETTINGS;end"
}
