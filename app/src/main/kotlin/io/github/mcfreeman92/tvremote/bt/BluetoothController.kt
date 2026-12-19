package io.github.mcfreeman92.tvremote.bt

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import io.github.mcfreeman92.tvremote.BluetoothLink
import io.github.mcfreeman92.tvremote.BtDevice
import io.github.mcfreeman92.tvremote.Problem
import io.github.mcfreeman92.tvremote.UiState
import io.github.mcfreeman92.tvremote.data.BtStore
import io.github.mcfreeman92.tvremote.protocol.HidReports
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

/**
 * The Bluetooth link. The phone registers as a HID device (a keyboard plus media keys) and the TV, which is the HID
 * host, takes its key presses as it would from any remote. There is no handshake of ours to speak of: **connected means
 * Android reports the HID connection to the TV as up**, and nothing else is ever shown as connected.
 *
 * It only lives while the app is on screen: leaving gives the HID role back to the system.
 *
 * Everything below runs on one thread ([executor]); the Bluetooth callbacks are delivered there too.
 */
@RequiresApi(Build.VERSION_CODES.P)
@SuppressLint("MissingPermission") // every Bluetooth call is behind evaluate(), which checks the permission first
class BluetoothController(context: Context) : BluetoothLink {
    private val appContext = context.applicationContext
    private val store = BtStore(appContext)
    private val adapter: BluetoothAdapter? = appContext.getSystemService(BluetoothManager::class.java)?.adapter

    private val executor = Executors.newSingleThreadExecutor { task -> Thread(task, "bt-remote").apply { isDaemon = true } }
    private val scope = CoroutineScope(SupervisorJob() + executor.asCoroutineDispatcher())

    private val _state = MutableStateFlow<UiState>(UiState.BtSetup(emptyList()))
    override val state: StateFlow<UiState> = _state.asStateFlow()

    private sealed interface Out {
        data class Key(val code: Int) : Out
        data class Text(val text: String) : Out
    }

    private val keys = Channel<Out>(KEY_BUFFER, BufferOverflow.DROP_OLDEST)

    /** Over Bluetooth the keyboard is always there once the link is up. */
    override val canType: StateFlow<Boolean> = MutableStateFlow(true)

    // Only touched on `executor`.
    private var started = false
    private var proxy: BluetoothHidDevice? = null
    private var asking = false // a profile proxy was requested and has not arrived yet
    private var registered = false
    private var callback: HidCallback? = null
    private var target: BluetoothDevice? = null
    private var retry: Job? = null
    private var sender: Job? = null
    private var stable: Job? = null // the link is only believed after it has stayed up for a moment
    private var quickDrops = 0 // times the TV closed the link before it was believed

    // ---- Lifecycle -----------------------------------------------------------------------------------

    override fun start() = executor.execute {
        started = true
        registerReceiver()
        // Whatever was shown last time is not true any more.
        val saved = store.load()
        _state.value = if (saved != null) UiState.Connecting(saved.name ?: saved.address) else UiState.BtSetup(emptyList())
        evaluate()
    }

    /**
     * While the user is still choosing a TV the phone stays registered as a HID device even if the app is left: pairing
     * happens in Android's own Bluetooth settings, and the TV only learns that this phone is a remote if the phone
     * already announces it when they bond. Once a TV is chosen, leaving the app gives the role back.
     */
    override fun stop() = executor.execute {
        val choosing = _state.value.let { it is UiState.BtSetup && it.problem == null }
        if (registered && choosing) park() else shutDown()
    }

    private fun park() {
        started = false
        runCatching { appContext.unregisterReceiver(receiver) }
        retry?.cancel()
        stable?.cancel()
        stopSender()
    }

    override fun release() = executor.execute { shutDown() }

    private fun shutDown() {
        started = false
        runCatching { appContext.unregisterReceiver(receiver) }
        retry?.cancel()
        stable?.cancel()
        stopSender()
        target = null
        val hid = proxy
        if (hid != null) {
            if (registered) runCatching { hid.unregisterApp() }
            runCatching { adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, hid) }
        }
        dropProxy()
    }

    private fun dropProxy() {
        proxy = null
        asking = false
        registered = false
        callback = null
    }

    // ---- Commands from the UI --------------------------------------------------------------------------

    override fun press(keyCode: Int) {
        if (_state.value is UiState.Connected) keys.trySend(Out.Key(keyCode))
    }

    override fun typeText(text: String) {
        if (_state.value is UiState.Connected) keys.trySend(Out.Text(text))
    }

    override fun choose(address: String) = executor.execute {
        val device = runCatching { adapter?.getRemoteDevice(address) }.getOrNull() ?: return@execute
        store.save(device.address, device.name)
        quickDrops = 0
        if (registered) beginConnect(device) else evaluate()
    }

    override fun refresh() = executor.execute { if (started) evaluate() }

    override fun forget() = executor.execute {
        val device = target
        store.clear()
        target = null
        retry?.cancel()
        stable?.cancel()
        stopSender()
        if (device != null) runCatching { proxy?.disconnect(device) }
        setup(null)
    }

    // ---- Getting ready ----------------------------------------------------------------------------------

    /** Checks, in order, everything that must be true before a TV can be connected, and does the next missing step. */
    private fun evaluate() {
        if (!started) return
        val adapter = adapter ?: return setup(Problem.BtUnsupported)
        if (!BluetoothAccess.granted(appContext)) return setup(Problem.BtNoPermission)
        if (!adapter.isEnabled) return setup(Problem.BtOff)
        val hid = proxy
        when {
            hid == null -> if (!asking) {
                asking = true
                if (!adapter.getProfileProxy(appContext, profileListener, BluetoothProfile.HID_DEVICE)) {
                    asking = false
                    setup(Problem.BtUnsupported)
                }
            }
            !registered -> if (callback == null) register(hid)
            else -> proceed()
        }
    }

    private fun register(hid: BluetoothHidDevice) {
        val sdp = BluetoothHidDeviceAppSdpSettings(
            "Control TV",
            "Mando para la tele",
            "Control TV",
            BluetoothHidDevice.SUBCLASS1_KEYBOARD,
            HidReports.DESCRIPTOR,
        )
        val hidCallback = HidCallback()
        callback = hidCallback
        if (!hid.registerApp(sdp, null, null, executor, hidCallback)) {
            callback = null
            setup(Problem.BtBusy)
        }
    }

    /** The HID role is ours: reconnect to the saved TV, adopt a connection the TV already opened, or ask the user to pick. */
    private fun proceed() {
        val hid = proxy ?: return
        val adapter = adapter ?: return
        val connected = hid.connectedDevices.firstOrNull()
        val saved = store.load()
        val device = connected ?: saved?.let { s ->
            runCatching { adapter.getRemoteDevice(s.address) }.getOrNull()?.takeIf { it.bondState == BluetoothDevice.BOND_BONDED }
        }
        if (device == null) {
            if (saved != null) store.clear() // it was un-paired in the system settings
            return setup(null)
        }
        if (connected != null) onConnected(connected) else beginConnect(device)
    }

    private fun beginConnect(device: BluetoothDevice) {
        val hid = proxy ?: return
        target = device
        stopSender()
        _state.value = UiState.Connecting(labelOf(device))
        if (!hid.connect(device)) _state.value = UiState.Disconnected(labelOf(device), Problem.BtNoLink)
        startRetry()
    }

    /** Back to choosing a TV (or explaining what is missing). */
    private fun setup(problem: Problem?) {
        retry?.cancel()
        stopSender()
        _state.value = UiState.BtSetup(pairedDevices(), problem)
    }

    private fun pairedDevices(): List<BtDevice> {
        val adapter = adapter ?: return emptyList()
        if (!BluetoothAccess.granted(appContext) || !adapter.isEnabled) return emptyList()
        return adapter.bondedDevices.orEmpty()
            .map { BtDevice(it.address, labelOf(it)) }
            .sortedBy { it.name.lowercase() }
    }

    private fun labelOf(device: BluetoothDevice): String = device.name?.takeIf { it.isNotBlank() } ?: device.address

    // ---- Connection -------------------------------------------------------------------------------------------

    /**
     * Android says the HID link is up. A TV that does not take the phone for a remote opens it and closes it again at
     * once, so "connected" is only shown after the link has stayed up for [STABLE_MS].
     */
    private fun onConnected(device: BluetoothDevice) {
        target = device
        store.save(device.address, device.name)
        retry?.cancel()
        stable?.cancel()
        _state.value = UiState.Connecting(labelOf(device))
        stable = scope.launch {
            delay(STABLE_MS)
            quickDrops = 0
            _state.value = UiState.Connected(labelOf(device))
            startSender(device)
        }
    }

    /** The TV keeps closing the link right after opening it: stop retrying and say what to do. */
    private fun rejectedByTv(device: BluetoothDevice) {
        store.clear()
        target = null
        quickDrops = 0
        runCatching { proxy?.disconnect(device) }
        setup(Problem.BtRejected)
    }

    /** While the TV is not connected, ask again every few seconds (it may have been off, or out of range). */
    private fun startRetry() {
        if (retry?.isActive == true) return
        retry = scope.launch {
            var backoff = FIRST_RETRY_MS
            while (isActive) {
                delay(backoff)
                val device = target ?: break
                if (_state.value is UiState.Disconnected) proxy?.connect(device)
                backoff = (backoff * 2).coerceAtMost(MAX_RETRY_MS)
            }
        }
    }

    private fun startSender(device: BluetoothDevice) {
        stopSender()
        while (keys.tryReceive().isSuccess) Unit // nothing pressed before this link may leak into it
        sender = scope.launch {
            for (out in keys) {
                val hid = proxy ?: break
                // Press and release are sent back to back, with no suspension in between: a cancel can never leave a key down.
                when (out) {
                    is Out.Key -> {
                        val key = HidReports.keyFor(out.code) ?: continue
                        val down = HidReports.press(key)
                        val up = HidReports.release(key)
                        hid.sendReport(device, down.id, down.data)
                        hid.sendReport(device, up.id, up.data)
                    }
                    is Out.Text -> for (c in out.text) {
                        val (down, up) = HidReports.typeChar(c) ?: continue // a US keyboard has no such key: skipped
                        hid.sendReport(device, down.id, down.data)
                        hid.sendReport(device, up.id, up.data)
                    }
                }
            }
        }
    }

    private fun stopSender() {
        sender?.cancel()
        sender = null
    }

    private val profileListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, service: BluetoothProfile) {
            executor.execute {
                asking = false
                if (!started) {
                    runCatching { adapter?.closeProfileProxy(profile, service) }
                    return@execute
                }
                proxy = service as BluetoothHidDevice
                evaluate()
            }
        }

        override fun onServiceDisconnected(profile: Int) {
            executor.execute {
                dropProxy()
                if (started) {
                    stopSender()
                    evaluate()
                }
            }
        }
    }

    /** One per registration: events of an older registration (after leaving and coming back) are ignored. */
    private inner class HidCallback : BluetoothHidDevice.Callback() {
        private val current get() = this === callback

        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
            if (!current) return
            this@BluetoothController.registered = registered
            if (!started) return
            if (registered) proceed() else setup(Problem.BtBusy)
        }

        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
            if (!current || !started) return
            when (state) {
                BluetoothProfile.STATE_CONNECTED -> onConnected(device)
                BluetoothProfile.STATE_CONNECTING -> if (device == target || _state.value is UiState.BtSetup) {
                    target = device
                    _state.value = UiState.Connecting(labelOf(device))
                }
                BluetoothProfile.STATE_DISCONNECTED -> if (device == target) {
                    val closedBeforeBelieved = stable?.isActive == true
                    stable?.cancel()
                    stopSender()
                    if (closedBeforeBelieved && ++quickDrops >= MAX_QUICK_DROPS) return rejectedByTv(device)
                    _state.value = UiState.Disconnected(labelOf(device), Problem.BtNoLink)
                    startRetry()
                }
            }
        }

        // The descriptor has no output or feature reports, so there is nothing to answer to the host with.
        override fun onGetReport(device: BluetoothDevice, type: Byte, id: Byte, bufferSize: Int) {
            proxy?.reportError(device, BluetoothHidDevice.ERROR_RSP_UNSUPPORTED_REQ)
        }

        override fun onSetReport(device: BluetoothDevice, type: Byte, id: Byte, data: ByteArray) {
            proxy?.reportError(device, BluetoothHidDevice.ERROR_RSP_UNSUPPORTED_REQ)
        }

        /** The TV removed this phone from its accessories. */
        override fun onVirtualCableUnplug(device: BluetoothDevice) {
            if (!current || !started || device != target) return
            store.clear()
            target = null
            setup(Problem.NotPaired)
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val action = intent.action
            val adapterState = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
            executor.execute {
                if (!started) return@execute
                when (action) {
                    BluetoothAdapter.ACTION_STATE_CHANGED -> when (adapterState) {
                        BluetoothAdapter.STATE_ON -> evaluate()
                        BluetoothAdapter.STATE_TURNING_OFF, BluetoothAdapter.STATE_OFF -> {
                            dropProxy()
                            setup(Problem.BtOff)
                        }
                    }
                    // The TV was just paired from the system settings: show it in the list.
                    BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                        val current = _state.value
                        if (current is UiState.BtSetup && current.problem == null) _state.value = UiState.BtSetup(pairedDevices())
                    }
                }
            }
        }
    }

    private fun registerReceiver() {
        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
        }
        // System broadcasts: delivered even to a receiver that no other app can reach.
        ContextCompat.registerReceiver(appContext, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    private companion object {
        const val KEY_BUFFER = 64
        const val STABLE_MS = 2_000L
        const val MAX_QUICK_DROPS = 3
        const val FIRST_RETRY_MS = 2_000L
        const val MAX_RETRY_MS = 10_000L
    }
}
