package io.github.mcfreeman92.tvremote.protocol

/** Everything that can go wrong talking to the TV. Messages are for logs; the app maps each type to a user text. */
sealed class TvRemoteException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    /** TCP or TLS could not be established (TV off, wrong IP, no Wi-Fi...). */
    class ConnectionFailed(cause: Throwable) : TvRemoteException("Could not connect: ${cause.javaClass.simpleName}", cause)

    /** The link was open and then closed. */
    class ConnectionClosed(message: String = "Connection closed") : TvRemoteException(message)

    /** The TV stopped answering. */
    class TimedOut : TvRemoteException("The TV did not answer in time")

    /** The TV presented a different certificate than the one stored when pairing. */
    class PinMismatch : TvRemoteException("The TV certificate is not the paired one")

    /** The TV dropped the link before saying anything: it does not recognise our client certificate. */
    class NotAuthorized : TvRemoteException("The TV closed the link before the handshake: not paired?")

    /**
     * The code typed does not match. [refusedByTv] false: caught locally (typo), nothing was sent and the same
     * session can be retried. True: the TV refused it and has closed the session, so pairing must start over.
     */
    class InvalidCode(val refusedByTv: Boolean = false) : TvRemoteException("The pairing code is not valid")

    class PairingRejected(val status: Int) : TvRemoteException("The TV refused pairing (status $status)")

    class ProtocolError(message: String) : TvRemoteException(message)
}
