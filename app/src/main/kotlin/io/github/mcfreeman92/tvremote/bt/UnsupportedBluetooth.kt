package io.github.mcfreeman92.tvremote.bt

import io.github.mcfreeman92.tvremote.BluetoothLink
import io.github.mcfreeman92.tvremote.Problem
import io.github.mcfreeman92.tvremote.UiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Stands in for the Bluetooth link on Android older than 9, which has no way to act as a HID device. */
class UnsupportedBluetooth : BluetoothLink {
    override val state: StateFlow<UiState> = MutableStateFlow(UiState.BtSetup(emptyList(), Problem.BtUnsupported))

    override val canType: StateFlow<Boolean> = MutableStateFlow(false)

    override fun typeText(text: String) = Unit
    override fun start() = Unit
    override fun stop() = Unit
    override fun release() = Unit
    override fun press(keyCode: Int) = Unit
    override fun forget() = Unit
    override fun choose(address: String) = Unit
    override fun refresh() = Unit
}
