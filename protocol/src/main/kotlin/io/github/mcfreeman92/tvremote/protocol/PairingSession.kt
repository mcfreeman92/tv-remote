package io.github.mcfreeman92.tvremote.protocol

import io.github.mcfreeman92.tvremote.protocol.proto.Configuration
import io.github.mcfreeman92.tvremote.protocol.proto.Options
import io.github.mcfreeman92.tvremote.protocol.proto.OuterMessage
import io.github.mcfreeman92.tvremote.protocol.proto.PairingRequest
import io.github.mcfreeman92.tvremote.protocol.proto.Secret
import com.google.protobuf.ByteString
import com.google.protobuf.InvalidProtocolBufferException
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.IOException
import java.net.SocketTimeoutException
import java.security.cert.CertificateFactory
import java.security.interfaces.RSAPublicKey
import javax.net.ssl.SSLSocket

/**
 * One pairing attempt, blocking: [open], [begin] (the TV then shows a code), [finish] with that code.
 * Not thread safe; run it from a single coroutine on an IO dispatcher.
 */
class PairingSession private constructor(
    private val socket: SSLSocket,
    private val identity: ClientIdentity,
    private val serverCertificate: ByteArray,
) : Closeable {
    private val input = BufferedInputStream(socket.inputStream)
    private val output = BufferedOutputStream(socket.outputStream)

    /** Handshake up to the point where the TV displays the code. */
    fun begin(clientName: String) {
        send { setPairingRequest(PairingRequest.newBuilder().setServiceName(SERVICE_NAME).setClientName(clientName)) }
        receive().also { if (!it.hasPairingRequestAck()) throw unexpected(it) }

        val hex = encoding()
        send { setOptions(Options.newBuilder().setPreferredRole(Options.RoleType.ROLE_TYPE_INPUT).addInputEncodings(hex)) }
        receive().also { if (!it.hasOptions()) throw unexpected(it) }

        send { setConfiguration(Configuration.newBuilder().setEncoding(hex).setClientRole(Options.RoleType.ROLE_TYPE_INPUT)) }
        receive().also { if (!it.hasConfigurationAck()) throw unexpected(it) }
    }

    /**
     * Sends the proof of [code]. Returns the TV certificate (DER) to pin for the control connection.
     * @throws TvRemoteException.InvalidCode for a typo; nothing is sent then, so the user can try again.
     */
    fun finish(code: String): ByteArray {
        val serverKey = CertificateFactory.getInstance("X.509")
            .generateCertificate(serverCertificate.inputStream()).publicKey as? RSAPublicKey
            ?: throw TvRemoteException.ProtocolError("The TV certificate is not RSA")
        val clientKey = identity.certificate.publicKey as RSAPublicKey
        val secret = PairingSecret.compute(clientKey, serverKey, code)

        send { setSecret(Secret.newBuilder().setSecret(ByteString.copyFrom(secret))) }
        val reply = try {
            receive()
        } catch (e: TvRemoteException.PairingRejected) {
            if (e.status == OuterMessage.Status.STATUS_BAD_SECRET.number) throw TvRemoteException.InvalidCode(refusedByTv = true)
            throw e
        }
        if (!reply.hasSecretAck()) throw unexpected(reply)
        return serverCertificate
    }

    override fun close() {
        runCatching { socket.close() }
    }

    private fun encoding() = Options.Encoding.newBuilder()
        .setType(Options.Encoding.EncodingType.ENCODING_TYPE_HEXADECIMAL)
        .setSymbolLength(PairingSecret.CODE_LENGTH)
        .build()

    private fun send(build: OuterMessage.Builder.() -> Unit) {
        val message = OuterMessage.newBuilder()
            .setProtocolVersion(PROTOCOL_VERSION)
            .setStatus(OuterMessage.Status.STATUS_OK)
            .apply(build)
            .build()
        try {
            message.writeDelimitedTo(output)
            output.flush()
        } catch (e: IOException) {
            throw TvRemoteException.ConnectionClosed("Could not send to the TV")
        }
    }

    private fun receive(): OuterMessage {
        val message = try {
            OuterMessage.parseDelimitedFrom(input)
        } catch (e: SocketTimeoutException) {
            throw TvRemoteException.TimedOut()
        } catch (e: InvalidProtocolBufferException) {
            // protobuf wraps the socket's own errors (a read timeout, a reset) in this exception.
            throw when (e.cause) {
                is SocketTimeoutException -> TvRemoteException.TimedOut()
                is IOException -> TvRemoteException.ConnectionClosed()
                else -> TvRemoteException.ProtocolError("Unreadable message from the TV")
            }
        } catch (e: IOException) {
            throw TvRemoteException.ConnectionClosed()
        } ?: throw TvRemoteException.ConnectionClosed()
        if (message.status != OuterMessage.Status.STATUS_OK) throw TvRemoteException.PairingRejected(message.status.number)
        return message
    }

    private fun unexpected(@Suppress("UNUSED_PARAMETER") message: OuterMessage) =
        TvRemoteException.ProtocolError("Unexpected message during pairing")

    companion object {
        private const val PROTOCOL_VERSION = 2
        private const val SERVICE_NAME = "atvremote"

        /** Connects to the pairing service. */
        fun open(
            host: String,
            identity: ClientIdentity,
            port: Int = TvRemote.PAIRING_PORT,
            timeoutMs: Int = 10_000,
        ): PairingSession {
            val trust = ServerTrust(pinned = null)
            val socket = Tls.connect(host, port, identity, trust, timeoutMs)
            val certificate = try {
                socket.session.peerCertificates.first().encoded
            } catch (e: Exception) {
                socket.close()
                throw TvRemoteException.ProtocolError("The TV sent no certificate")
            }
            return PairingSession(socket, identity, certificate)
        }
    }
}
