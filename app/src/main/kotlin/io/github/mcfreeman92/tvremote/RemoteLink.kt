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

    /** True while text typed with [typeText] can reach a text field of the TV. */
    val canType: StateFlow<Boolean>

    /** Types [text] at the cursor of the TV's focused text field. Ignored unless the link is up and [canType]. */
    fun typeText(text: String)
}

/** The Bluetooth link also lets the user pick one of the already paired devices. */
interface BluetoothLink : RemoteLink {
    fun choose(address: String)

    /** Look at the Bluetooth state again (after a permission was granted, the list changed, …). */
    fun refresh()
}
