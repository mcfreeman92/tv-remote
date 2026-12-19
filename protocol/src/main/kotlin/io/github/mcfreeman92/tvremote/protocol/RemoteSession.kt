package io.github.mcfreeman92.tvremote.protocol

import com.google.protobuf.InvalidProtocolBufferException
import io.github.mcfreeman92.tvremote.protocol.proto.RemoteConfigure
import io.github.mcfreeman92.tvremote.protocol.proto.RemoteEditInfo
import io.github.mcfreeman92.tvremote.protocol.proto.RemoteImeBatchEdit
import io.github.mcfreeman92.tvremote.protocol.proto.RemoteImeObject
import io.github.mcfreeman92.tvremote.protocol.proto.RemoteDeviceInfo
import io.github.mcfreeman92.tvremote.protocol.proto.RemoteDirection
import io.github.mcfreeman92.tvremote.protocol.proto.RemoteKeyInject
import io.github.mcfreeman92.tvremote.protocol.proto.RemoteMessage
import io.github.mcfreeman92.tvremote.protocol.proto.RemotePingResponse
import io.github.mcfreeman92.tvremote.protocol.proto.RemoteSetActive
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.IOException
import java.net.SocketTimeoutException
import javax.net.ssl.SSLSocket

/**
 * The persistent control link to a paired TV. [run] blocks reading the TV's messages (it answers the handshake and
 * the pings itself) until the link ends, which it reports by throwing. [sendKey] may be called from any thread.
 */
class RemoteSession private constructor(private val socket: SSLSocket, private val handshakeTimeoutMs: Int) : Closeable {
    private val input = BufferedInputStream(socket.inputStream)
    private val output = BufferedOutputStream(socket.outputStream)
    private val writeLock = Any()

    @Volatile private var closed = false

    /**
     * Serves the link. [onReady] is called once, when the TV says it is ready for keys. [onHeard] names each handshake
     * message the TV sends (`configure`, `set_active`, `start`, `error`, or `other`), so the UI can show how far it got.
     * Always ends with an exception: [TvRemoteException.NotAuthorized] if the TV dropped us before saying anything,
     * [TvRemoteException.TimedOut] if it went silent, [TvRemoteException.ConnectionClosed] otherwise.
     */
    fun run(onHeard: (String) -> Unit = {}, onReady: () -> Unit): Nothing {
        var ready = false
        var heardFromTv = false
        socket.soTimeout = handshakeTimeoutMs
        while (true) {
            val message = try {
                RemoteMessage.parseDelimitedFrom(input)
            } catch (e: SocketTimeoutException) {
                throw TvRemoteException.TimedOut()
            } catch (e: InvalidProtocolBufferException) {
                // protobuf wraps the socket's own errors (a read timeout, a reset, a TLS alert) in this exception, and
                // closing the socket under a blocked read surfaces as a truncated message.
                throw when {
                    closed -> TvRemoteException.ConnectionClosed()
                    e.cause is SocketTimeoutException -> TvRemoteException.TimedOut()
                    e.cause is IOException -> if (!heardFromTv) TvRemoteException.NotAuthorized() else TvRemoteException.ConnectionClosed()
                    else -> TvRemoteException.ProtocolError("Unreadable message from the TV")
                }
            } catch (e: IOException) {
                throw if (closed) TvRemoteException.ConnectionClosed() else if (!heardFromTv) TvRemoteException.NotAuthorized() else TvRemoteException.ConnectionClosed()
            }
            if (message == null) throw if (!heardFromTv && !closed) TvRemoteException.NotAuthorized() else TvRemoteException.ConnectionClosed()
            heardFromTv = true
            if (!ready && !message.hasRemotePingRequest()) {
                onHeard(
                    when {
                        message.hasRemoteConfigure() -> "configure"
                        message.hasRemoteSetActive() -> "set_active"
                        message.hasRemoteStart() -> "start"
                        message.hasRemoteError() -> "error"
                        message.hasRemoteImeKeyInject() || message.hasRemoteImeShowRequest() || message.hasRemoteImeBatchEdit() -> "ime"
                        else -> "other(${firstFieldNumber(message.toByteArray())})"
                    },
                )
            }

            when {
                message.hasRemoteConfigure() -> {
                    features = WANTED_FEATURES and message.remoteConfigure.code1
                    write(
                        RemoteMessage.newBuilder().setRemoteConfigure(
                            RemoteConfigure.newBuilder().setCode1(features).setDeviceInfo(
                                RemoteDeviceInfo.newBuilder()
                                    .setUnknown1(1).setUnknown2("1").setPackageName(PACKAGE_NAME).setAppVersion(APP_VERSION),
                            ),
                        ),
                    )
                }
                message.hasRemoteSetActive() ->
                    write(RemoteMessage.newBuilder().setRemoteSetActive(RemoteSetActive.newBuilder().setActive(features)))
                message.hasRemotePingRequest() ->
                    write(RemoteMessage.newBuilder().setRemotePingResponse(RemotePingResponse.newBuilder().setVal1(message.remotePingRequest.val1)))
                message.hasRemoteStart() -> if (!ready) {
                    ready = true
                    socket.soTimeout = IDLE_TIMEOUT_MS // the TV pings every ~5 s: silence for this long means the link is dead
                    onReady()
                }
                message.hasRemoteImeKeyInject() -> {
                    val inject = message.remoteImeKeyInject
                    if (inject.appInfo.counter != 0) {
                        imeCounter = inject.appInfo.counter
                        hasImeCounter = true
                    }
                    if (inject.textFieldStatus.counterField != 0) {
                        imeFieldCounter = inject.textFieldStatus.counterField
                        hasImeFieldCounter = true
                    }
                    announceTextField()
                }
                message.hasRemoteImeShowRequest() -> {
                    val counter = message.remoteImeShowRequest.remoteTextFieldStatus.counterField
                    if (counter != 0) {
                        imeFieldCounter = counter
                        hasImeFieldCounter = true
                    }
                    announceTextField()
                }
                message.hasRemoteImeBatchEdit() -> {
                    // The counters of the batch edit are only a fallback when the field announced none of its own.
                    if (!hasImeCounter) imeCounter = message.remoteImeBatchEdit.imeCounter
                    if (!hasImeFieldCounter) imeFieldCounter = message.remoteImeBatchEdit.fieldCounter
                    announceTextField()
                }
                message.hasRemoteError() -> if (!ready) throw TvRemoteException.ProtocolError("The TV reported an error while connecting")
            }
        }
    }

    @Volatile private var features = 0

    @Volatile private var imeCounter = 0
    @Volatile private var imeFieldCounter = 0
    @Volatile private var hasImeCounter = false
    @Volatile private var hasImeFieldCounter = false

    /** True once the TV has said a text field has focus (it needs the keyboard feature, which this client enables). */
    @Volatile var textFieldHeard = false
        private set

    /** Called (on the reading thread) every time the TV announces a text field. */
    @Volatile var onTextField: (() -> Unit)? = null

    private fun announceTextField() {
        textFieldHeard = true
        onTextField?.invoke()
    }

    /**
     * Inserts [text] at the cursor of the TV's focused text field. The TV does not answer: it ignores the text if no
     * field has focus. Call it only after [textFieldHeard] is true.
     */
    fun sendText(text: String) {
        if (text.isEmpty()) return
        val edit = RemoteEditInfo.newBuilder()
            .setInsert(1)
            .setTextFieldStatus(RemoteImeObject.newBuilder().setStart(text.length).setEnd(text.length).setValue(text))
        write(
            RemoteMessage.newBuilder().setRemoteImeBatchEdit(
                RemoteImeBatchEdit.newBuilder().setImeCounter(imeCounter).setFieldCounter(imeFieldCounter).addEditInfo(edit),
            ),
        )
    }

    /** Presses and releases [keyCode] (an Android `KeyEvent.KEYCODE_*`). */
    fun sendKey(keyCode: Int, direction: RemoteDirection = RemoteDirection.SHORT) {
        write(
            RemoteMessage.newBuilder().setRemoteKeyInject(
                RemoteKeyInject.newBuilder().setKeyCodeValue(keyCode).setDirection(direction),
            ),
        )
    }

    private fun write(message: RemoteMessage.Builder) {
        try {
            synchronized(writeLock) {
                message.build().writeDelimitedTo(output)
                output.flush()
            }
        } catch (e: IOException) {
            close()
            throw TvRemoteException.ConnectionClosed("Could not send to the TV")
        }
    }

    override fun close() {
        closed = true
        runCatching { socket.close() }
    }

    companion object {
        const val FEATURE_PING = 1
        const val FEATURE_KEY = 2
        const val FEATURE_IME = 4
        const val FEATURE_POWER = 32
        const val FEATURE_VOLUME = 64
        const val FEATURE_APP_LINK = 512

        /**
         * The features the reference client enables by default (minus voice, which this remote does not use). IME is what
         * makes the TV announce its focused text fields, so text can be typed from the phone. POWER and APP_LINK are only *enabled* here, never used: the TV reports its on/off state
         * (the `start` message that makes the link ready) as part of them. There is still no power button.
         */
        private const val WANTED_FEATURES = FEATURE_PING or FEATURE_KEY or FEATURE_IME or FEATURE_POWER or FEATURE_VOLUME or FEATURE_APP_LINK

        /** The field number of the first field of a serialized message (for naming a message we have no definition for). */
        private fun firstFieldNumber(bytes: ByteArray): Long {
            var tag = 0L
            var shift = 0
            for (b in bytes) {
                tag = tag or ((b.toLong() and 0x7F) shl shift)
                if (b.toInt() and 0x80 == 0) return tag shr 3
                shift += 7
                if (shift > 35) break
            }
            return -1
        }
        private const val PACKAGE_NAME = "atvremote"
        private const val APP_VERSION = "1.0.0"

        /**
         * How long the TV may stay silent while the link is being set up. Generous on purpose: a TV box starts its remote
         * service on the first connection and that can take many seconds (the reference client waits without limit).
         */
        const val HANDSHAKE_TIMEOUT_MS = 30_000
        private const val IDLE_TIMEOUT_MS = 16_000

        /** Connects to the control service, accepting only the certificate stored when pairing. */
        fun open(
            host: String,
            identity: ClientIdentity,
            pinnedServerCertificate: ByteArray,
            port: Int = TvRemote.REMOTE_PORT,
            timeoutMs: Int = 5_000,
            handshakeTimeoutMs: Int = HANDSHAKE_TIMEOUT_MS,
        ): RemoteSession = RemoteSession(Tls.connect(host, port, identity, ServerTrust(pinnedServerCertificate), timeoutMs), handshakeTimeoutMs)
    }
}
