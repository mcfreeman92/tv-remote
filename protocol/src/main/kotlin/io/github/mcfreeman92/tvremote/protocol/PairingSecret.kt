package io.github.mcfreeman92.tvremote.protocol

import java.math.BigInteger
import java.security.MessageDigest
import java.security.interfaces.RSAPublicKey

/**
 * The proof of the code typed by the user: SHA-256 over both public keys (modulus and exponent as minimal
 * big-endian bytes) followed by the last two bytes of the six-hex-digit code. The first byte of the code is a
 * checksum: it must equal the first byte of the hash, which lets us reject a typo without asking the TV.
 */
object PairingSecret {
    const val CODE_LENGTH = 6

    fun isValidCodeFormat(code: String) = code.length == CODE_LENGTH && code.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }

    /** @throws TvRemoteException.InvalidCode if the code is malformed or its checksum byte does not match. */
    fun compute(client: RSAPublicKey, server: RSAPublicKey, code: String): ByteArray {
        if (!isValidCodeFormat(code)) throw TvRemoteException.InvalidCode()
        val digest = hash(client, server, hex(code.substring(2)))
        if (digest[0] != hex(code.substring(0, 2))[0]) throw TvRemoteException.InvalidCode()
        return digest
    }

    /** The hash for a given tail (the last two bytes of the code). The TV picks the tail and shows its checksum byte first. */
    internal fun hash(client: RSAPublicKey, server: RSAPublicKey, tail: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").apply {
            update(unsigned(client.modulus))
            update(unsigned(client.publicExponent))
            update(unsigned(server.modulus))
            update(unsigned(server.publicExponent))
            update(tail)
        }.digest()

    private fun unsigned(n: BigInteger): ByteArray {
        val bytes = n.toByteArray()
        return if (bytes.size > 1 && bytes[0] == 0.toByte()) bytes.copyOfRange(1, bytes.size) else bytes
    }

    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}
