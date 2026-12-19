package io.github.mcfreeman92.tvremote

import android.app.Application
import android.os.Build
import android.view.KeyEvent
import androidx.lifecycle.AndroidViewModel
import io.github.mcfreeman92.tvremote.bt.BluetoothController
import io.github.mcfreeman92.tvremote.bt.UnsupportedBluetooth
import io.github.mcfreeman92.tvremote.data.Settings
import io.github.mcfreeman92.tvremote.protocol.HidReports
import io.github.mcfreeman92.tvremote.protocol.TextDiff
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Holds both links and talks only to the one the user chose. */
class RemoteViewModel(app: Application) : AndroidViewModel(app) {
    private val settings = Settings(app)

    val wifi = RemoteController(app)

    // Acting as a Bluetooth HID device needs Android 9 (API 28).
    val bluetooth: BluetoothLink = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) BluetoothController(app) else UnsupportedBluetooth()

    private val _transport = MutableStateFlow(settings.transport)
    val transport: StateFlow<Transport> = _transport.asStateFlow()

    private var started = false

    private fun link(transport: Transport): RemoteLink = when (transport) {
        Transport.WIFI -> wifi
        Transport.BLUETOOTH -> bluetooth
    }

    /** The app came to the foreground. */
    fun start() {
        started = true
        link(_transport.value).start()
    }

    /** The app left the foreground. */
    fun stop() {
        started = false
        wifi.stop()
        bluetooth.stop()
    }

    /** The user picked the other way of reaching the TV. */
    fun choose(transport: Transport) {
        if (transport == _transport.value) return
        link(_transport.value).release()
        settings.transport = transport
        _transport.value = transport
        if (started) link(transport).start()
    }

    fun press(keyCode: Int) = link(_transport.value).press(keyCode)

    fun forget() = link(_transport.value).forget()

    /**
     * The text being typed on the phone went from [old] to [new]: do the same on the TV (Backspaces, then the new part).
     * [numeric] types digits as number keys, which also works on screens that are not text fields (a PIN, a channel).
     * Over Bluetooth only what a US keyboard has can be typed, so the rest is left out of both strings.
     */
    fun edit(old: String, new: String, numeric: Boolean) {
        val onlyTypeable = _transport.value == Transport.BLUETOOTH && !numeric
        val edit = if (onlyTypeable) TextDiff.between(old.filter(HidReports::canType), new.filter(HidReports::canType)) else TextDiff.between(old, new)
        repeat(edit.deletes) { press(KeyEvent.KEYCODE_DEL) }
        if (edit.insert.isEmpty()) return
        if (numeric) {
            for (c in edit.insert) if (c in '0'..'9') press(KeyEvent.KEYCODE_0 + (c - '0'))
        } else {
            link(_transport.value).typeText(edit.insert)
        }
    }

    fun enter() = press(KeyEvent.KEYCODE_ENTER)

    override fun onCleared() {
        wifi.release()
        bluetooth.release()
    }
}
