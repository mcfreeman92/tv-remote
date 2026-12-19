package io.github.mcfreeman92.tvremote

import android.app.Application
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import io.github.mcfreeman92.tvremote.bt.BluetoothController
import io.github.mcfreeman92.tvremote.bt.UnsupportedBluetooth
import io.github.mcfreeman92.tvremote.data.Settings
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

    /** Opens a screen of the TV's Settings. Only the Wi‑Fi link can: Bluetooth only sends keys. */
    fun openOnTv(link: String): LaunchResult =
        if (_transport.value == Transport.WIFI) wifi.openOnTv(link) else LaunchResult.NeedsWifi

    override fun onCleared() {
        wifi.release()
        bluetooth.release()
    }
}
