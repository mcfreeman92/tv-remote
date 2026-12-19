package io.github.mcfreeman92.tvremote

import io.github.mcfreeman92.tvremote.net.FoundTv

/** What went wrong, in terms the screen can explain. */
enum class Problem {
    CannotReach, // TCP/TLS failed: TV off, other network, wrong address
    NoAnswer, // connected but silent
    LinkClosed, // the link dropped
    NotPaired, // the TV no longer recognises this phone
    CertificateChanged, // a different device (or a reset TV) answers at that address
    WrongCode,
    Unexpected, // the TV answered something we do not understand
    NoMdns, // discovery is unavailable on this phone or network

    // Bluetooth
    BtUnsupported, // no Bluetooth, Android older than 9, or no HID device profile
    BtOff,
    BtNoPermission,
    BtBusy, // another app holds the phone's HID device role
    BtNoLink, // the TV does not answer over Bluetooth
    BtRejected, // the TV opens the HID link and closes it at once: it does not take the phone for a remote
}

/** How far the Wi‑Fi link got: the secure connection opened, and which setup messages the TV sent. Shown to explain a stall. */
data class LinkProgress(val secure: Boolean = false, val heard: List<String> = emptyList())

data class BtDevice(val address: String, val name: String)

/** Exactly one of these is shown at any time; the remote only looks enabled in [Connected]. */
sealed interface UiState {
    /** Not paired. [searching] while looking for TVs on the network. */
    data class Setup(val found: List<FoundTv>, val searching: Boolean, val problem: Problem? = null) : UiState

    data class Pairing(val tv: String, val phase: Phase, val problem: Problem? = null) : UiState {
        enum class Phase { Starting, AwaitingCode, Verifying }
    }

    /** Bluetooth: no TV chosen yet. [devices] are the phone's already paired Bluetooth devices. */
    data class BtSetup(val devices: List<BtDevice>, val problem: Problem? = null) : UiState

    /** Paired, opening the control link. */
    data class Connecting(val tv: String, val link: LinkProgress = LinkProgress()) : UiState

    /** The TV said it is ready for keys. */
    data class Connected(val tv: String) : UiState

    /** Paired but the link is down; retrying by itself. */
    data class Disconnected(val tv: String, val problem: Problem, val link: LinkProgress = LinkProgress()) : UiState
}
