package io.github.mcfreeman92.tvremote.protocol

import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.security.Principal
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509TrustManager

/** Always offers our one identity, whatever issuers the peer lists (ours is self-signed, so none would match). */
internal class FixedKeyManager(private val identity: ClientIdentity) : X509ExtendedKeyManager() {
    override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?) = arrayOf(ALIAS)
    override fun chooseClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?) = ALIAS
    override fun chooseEngineClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, engine: SSLEngine?) = ALIAS
    override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?) = arrayOf(ALIAS)
    override fun chooseServerAlias(keyType: String?, issuers: Array<out Principal>?, socket: Socket?) = ALIAS
    override fun chooseEngineServerAlias(keyType: String?, issuers: Array<out Principal>?, engine: SSLEngine?) = ALIAS
    override fun getCertificateChain(alias: String?): Array<X509Certificate> = arrayOf(identity.certificate)
    override fun getPrivateKey(alias: String?): PrivateKey = identity.privateKey

    private companion object {
        const val ALIAS = "tvremote"
    }
}

/**
 * Trust on first use. While pairing ([pinned] = null) it records the TV's certificate: the pairing code is derived
 * from it, so a man in the middle would produce a code that does not match. Afterwards only that exact certificate
 * is accepted.
 */
internal class ServerTrust(private val pinned: ByteArray?) : X509TrustManager {
    @Volatile var mismatch = false
        private set

    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        val leaf = chain?.firstOrNull()?.encoded ?: throw CertificateException("The TV sent no certificate")
        if (pinned != null && !MessageDigest.isEqual(pinned, leaf)) {
            mismatch = true
            throw CertificateException("The TV certificate is not the paired one")
        }
    }

    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = throw CertificateException("Not a server")

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}

internal object Tls {
    /** Opens a TCP connection and completes the TLS handshake presenting [identity]. */
    fun connect(host: String, port: Int, identity: ClientIdentity, trust: ServerTrust, timeoutMs: Int): SSLSocket {
        val context = SSLContext.getInstance("TLS").apply {
            init(arrayOf(FixedKeyManager(identity)), arrayOf(trust), SecureRandom())
        }
        val plain = Socket()
        try {
            plain.connect(InetSocketAddress(host, port), timeoutMs)
            plain.soTimeout = timeoutMs
            val socket = context.socketFactory.createSocket(plain, host, port, true) as SSLSocket
            try {
                socket.startHandshake()
            } catch (e: IOException) {
                runCatching { socket.close() }
                if (trust.mismatch) throw TvRemoteException.PinMismatch()
                throw TvRemoteException.ConnectionFailed(e)
            }
            return socket
        } catch (e: TvRemoteException) {
            throw e
        } catch (e: SocketTimeoutException) {
            runCatching { plain.close() }
            throw TvRemoteException.TimedOut()
        } catch (e: IOException) {
            runCatching { plain.close() }
            throw TvRemoteException.ConnectionFailed(e)
        }
    }
}
