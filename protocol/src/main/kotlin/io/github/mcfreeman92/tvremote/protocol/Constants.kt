package io.github.mcfreeman92.tvremote.protocol

object TvRemote {
    /** Port of the pairing service on the TV. */
    const val PAIRING_PORT = 6467

    /** Port of the control service on the TV. */
    const val REMOTE_PORT = 6466

    /** mDNS / NSD service type the TV advertises. */
    const val SERVICE_TYPE = "_androidtvremote2._tcp"
}
