package io.github.mcfreeman92.tvremote.protocol

import io.github.mcfreeman92.tvremote.protocol.proto.Configuration
import io.github.mcfreeman92.tvremote.protocol.proto.ConfigurationAck
import io.github.mcfreeman92.tvremote.protocol.proto.Options
import io.github.mcfreeman92.tvremote.protocol.proto.OuterMessage
import io.github.mcfreeman92.tvremote.protocol.proto.PairingRequestAck
import io.github.mcfreeman92.tvremote.protocol.proto.RemoteAppInfo
import io.github.mcfreeman92.tvremote.protocol.proto.RemoteConfigure
import io.github.mcfreeman92.tvremote.protocol.proto.RemoteImeKeyInject
import io.github.mcfreeman92.tvremote.protocol.proto.RemoteTextFieldStatus
import io.github.mcfreeman92.tvremote.protocol.proto.RemoteMessage
import io.github.mcfreeman92.tvremote.protocol.proto.RemotePingRequest
import io.github.mcfreeman92.tvremote.protocol.proto.RemoteSetActive
import io.github.mcfreeman92.tvremote.protocol.proto.RemoteStart
import io.github.mcfreeman92.tvremote.protocol.proto.SecretAck
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.CompletableFuture
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager

/** A stand-in for the TV: a TLS server that demands a client certificate and speaks both protocols. */
class FakeTv(val identity: ClientIdentity = SelfSignedCertificate.generate("faketv")) : Closeable {
    private val acceptAnyClient = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }
    private val server: SSLServerSocket = SSLContext.getInstance("TLS").apply {
        init(arrayOf(FixedKeyManager(identity)), arrayOf(acceptAnyClient), SecureRandom())
    }.serverSocketFactory.createServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress()).let {
        (it as SSLServerSocket).apply { needClientAuth = true }
    }

    val port: Int get() = server.localPort
    val serverCertificateDer: ByteArray get() = identity.certificate.encoded

    /** Pairing service. [code] is what the TV "shows"; [acceptSecret] false makes it answer BAD_SECRET. */
    fun servePairing(code: String, acceptSecret: Boolean = true): CompletableFuture<Unit> = async {
        accept().use { socket ->
            val input = BufferedInputStream(socket.inputStream)
            val output = BufferedOutputStream(socket.outputStream)
            fun read() = OuterMessage.parseDelimitedFrom(input)!!
            fun send(build: OuterMessage.Builder.() -> Unit) {
                OuterMessage.newBuilder().setProtocolVersion(2).setStatus(OuterMessage.Status.STATUS_OK).apply(build).build().writeDelimitedTo(output)
                output.flush()
            }
            check(read().hasPairingRequest())
            send { setPairingRequestAck(PairingRequestAck.newBuilder().setServerName("faketv")) }
            val options = read().options
            check(options.getInputEncodings(0).symbolLength == 6)
            send { setOptions(Options.newBuilder().addOutputEncodings(options.getInputEncodings(0)).setPreferredRole(Options.RoleType.ROLE_TYPE_OUTPUT)) }
            check(read().hasConfiguration())
            send { setConfigurationAck(ConfigurationAck.getDefaultInstance()) }

            val secret = read().secret.secret
            val clientKey = socket.session.peerCertificates[0].publicKey as java.security.interfaces.RSAPublicKey
            val expected = PairingSecret.compute(clientKey, identity.certificate.publicKey as java.security.interfaces.RSAPublicKey, code)
            if (acceptSecret && secret.toByteArray().contentEquals(expected)) {
                send { setSecretAck(SecretAck.newBuilder().setSecret(secret)) }
            } else {
                OuterMessage.newBuilder().setProtocolVersion(2).setStatus(OuterMessage.Status.STATUS_BAD_SECRET).build().writeDelimitedTo(output)
                output.flush()
            }
        }
    }

    /** What the TV saw on a control connection. */
    class RemoteLog {
        val keys = LinkedBlockingQueue<Pair<Int, Int>>() // key code to direction value
        val texts = LinkedBlockingQueue<Triple<String, Int, Int>>() // inserted text, ime counter, field counter
        val configureCode1 = CompletableFuture<Int>()
        val setActive = CompletableFuture<Int>()
        val pong = CompletableFuture<Int>()
    }

    /** Control service: the usual handshake, one ping, then logs every key until the client leaves. */
    fun serveRemote(supportedFeatures: Int = 0x1FF, pingValue: Int = 7, closeWhenKeyCount: Int = Int.MAX_VALUE, silentForMs: Long = 0, sendVolumeLevelBeforeStart: Boolean = false, announceTextField: Boolean = false): Pair<RemoteLog, CompletableFuture<Unit>> {
        val log = RemoteLog()
        val done = async {
            accept().use { socket ->
                val input = BufferedInputStream(socket.inputStream)
                val output = BufferedOutputStream(socket.outputStream)
                fun send(build: RemoteMessage.Builder.() -> Unit) {
                    RemoteMessage.newBuilder().apply(build).build().writeDelimitedTo(output)
                    output.flush()
                }
                Thread.sleep(silentForMs) // a TV box whose remote service is still starting up
                send { setRemoteConfigure(RemoteConfigure.newBuilder().setCode1(supportedFeatures)) }
                log.configureCode1.complete(RemoteMessage.parseDelimitedFrom(input)!!.remoteConfigure.code1)
                send { setRemoteSetActive(RemoteSetActive.newBuilder().setActive(supportedFeatures)) }
                log.setActive.complete(RemoteMessage.parseDelimitedFrom(input)!!.remoteSetActive.active)
                if (sendVolumeLevelBeforeStart) {
                    // A message this client has no definition for (field 50, remote_set_volume_level), as real TVs send.
                    output.write(byteArrayOf(3, 0x92.toByte(), 0x03, 0x00))
                    output.flush()
                }
                send { setRemoteStart(RemoteStart.newBuilder().setStarted(true)) }
                if (announceTextField) {
                    send {
                        setRemoteImeKeyInject(
                            RemoteImeKeyInject.newBuilder()
                                .setAppInfo(RemoteAppInfo.newBuilder().setCounter(5))
                                .setTextFieldStatus(RemoteTextFieldStatus.newBuilder().setCounterField(9)),
                        )
                    }
                }
                send { setRemotePingRequest(RemotePingRequest.newBuilder().setVal1(pingValue)) }
                log.pong.complete(RemoteMessage.parseDelimitedFrom(input)!!.remotePingResponse.val1)
                var seen = 0
                while (seen < closeWhenKeyCount) {
                    val message = RemoteMessage.parseDelimitedFrom(input) ?: break
                    if (message.hasRemoteImeBatchEdit()) {
                        val edit = message.remoteImeBatchEdit
                        log.texts.add(Triple(edit.getEditInfo(0).textFieldStatus.value, edit.imeCounter, edit.fieldCounter))
                    }
                    if (message.hasRemoteKeyInject()) {
                        log.keys.add(message.remoteKeyInject.keyCodeValue to message.remoteKeyInject.directionValue)
                        seen++
                    }
                }
            }
        }
        return log to done
    }

    /** Accepts the TCP+TLS connection and drops it at once, like a TV that does not know the client. */
    fun serveAndHangUp(): CompletableFuture<Unit> = async { accept().close() }

    private fun accept(): SSLSocket = (server.accept() as SSLSocket).also { it.soTimeout = 10_000; it.startHandshake() }

    private fun async(block: () -> Unit): CompletableFuture<Unit> {
        val future = CompletableFuture<Unit>()
        Thread {
            try {
                block()
                future.complete(Unit)
            } catch (e: Throwable) {
                future.completeExceptionally(e)
            }
        }.apply { isDaemon = true }.start()
        return future
    }

    override fun close() = server.close()

    companion object {
        /** A code that the given keys accept, built the way the TV does: pick two bytes, show the checksum first. */
        fun validCode(client: java.security.interfaces.RSAPublicKey, server: java.security.interfaces.RSAPublicKey, tail: String = "B2C3"): String {
            val digest = PairingSecret.hash(client, server, ByteArray(tail.length / 2) { tail.substring(it * 2, it * 2 + 2).toInt(16).toByte() })
            return "%02X%s".format(digest[0].toInt() and 0xFF, tail)
        }
    }
}
