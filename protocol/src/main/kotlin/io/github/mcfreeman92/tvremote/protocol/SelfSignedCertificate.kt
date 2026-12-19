package io.github.mcfreeman92.tvremote.protocol

import java.io.ByteArrayInputStream
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Builds the client identity the TV pins during pairing: RSA 2048, SHA-256, self-signed, valid for ten years,
 * CA basic constraint and a DNS name, like the reference implementation. Android has no public API to create
 * a certificate, so the few DER structures needed are written by hand (and checked in the tests).
 */
object SelfSignedCertificate {
    fun generate(commonName: String, random: SecureRandom = SecureRandom(), now: Instant = Instant.now()): ClientIdentity {
        require(commonName.isNotEmpty() && commonName.all { it.code in 0x21..0x7E }) { "commonName must be printable ASCII" }
        val keys = KeyPairGenerator.getInstance("RSA").apply { initialize(2048, random) }.generateKeyPair()

        val name = seq(set(seq(OID_COMMON_NAME, tlv(UTF8_STRING, commonName.toByteArray(Charsets.US_ASCII)))))
        val validity = seq(utcTime(NOT_BEFORE), utcTime(now.plusSeconds(TEN_YEARS_S)))
        val extensions = tlv(
            0xA3,
            seq(
                // BasicConstraints { cA = TRUE, pathLenConstraint = 0 }
                seq(OID_BASIC_CONSTRAINTS, tlv(OCTET_STRING, seq(tlv(BOOLEAN, byteArrayOf(0xFF.toByte())), tlv(INTEGER, byteArrayOf(0))))),
                // SubjectAltName { dNSName = commonName }
                seq(OID_SUBJECT_ALT_NAME, tlv(OCTET_STRING, seq(tlv(0x82, commonName.toByteArray(Charsets.US_ASCII))))),
            ),
        )
        val signatureAlgorithm = seq(OID_SHA256_WITH_RSA, tlv(NULL, ByteArray(0)))
        val tbs = seq(
            tlv(0xA0, tlv(INTEGER, byteArrayOf(2))), // version 3
            tlv(INTEGER, BigInteger.valueOf(SERIAL).toByteArray()),
            signatureAlgorithm,
            name,
            validity,
            name,
            keys.public.encoded, // SubjectPublicKeyInfo, already DER
            extensions,
        )
        val signature = Signature.getInstance("SHA256withRSA").run {
            initSign(keys.private)
            update(tbs)
            sign()
        }
        val der = seq(tbs, signatureAlgorithm, tlv(BIT_STRING, byteArrayOf(0) + signature))
        val certificate = CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(der)) as X509Certificate
        return ClientIdentity(keys.private, certificate)
    }

    // ---- DER ---------------------------------------------------------------------------------------

    private const val BOOLEAN = 0x01
    private const val INTEGER = 0x02
    private const val BIT_STRING = 0x03
    private const val OCTET_STRING = 0x04
    private const val NULL = 0x05
    private const val UTF8_STRING = 0x0C
    private const val UTC_TIME = 0x17
    private const val SEQUENCE = 0x30
    private const val SET = 0x31

    private const val SERIAL = 1000L
    private const val TEN_YEARS_S = 10L * 365 * 24 * 3600

    // Far in the past on purpose: a TV box without a battery-backed clock may be wrong until it reaches the network.
    private val NOT_BEFORE = Instant.parse("2000-01-01T00:00:00Z")

    private val OID_SHA256_WITH_RSA = byteArrayOf(0x06, 0x09, 0x2A, 0x86.toByte(), 0x48, 0x86.toByte(), 0xF7.toByte(), 0x0D, 0x01, 0x01, 0x0B)
    private val OID_COMMON_NAME = byteArrayOf(0x06, 0x03, 0x55, 0x04, 0x03)
    private val OID_BASIC_CONSTRAINTS = byteArrayOf(0x06, 0x03, 0x55, 0x1D, 0x13)
    private val OID_SUBJECT_ALT_NAME = byteArrayOf(0x06, 0x03, 0x55, 0x1D, 0x11)

    private val UTC_FORMAT = DateTimeFormatter.ofPattern("yyMMddHHmmss'Z'").withZone(ZoneOffset.UTC)

    private fun utcTime(at: Instant) = tlv(UTC_TIME, UTC_FORMAT.format(at).toByteArray(Charsets.US_ASCII))

    private fun seq(vararg parts: ByteArray) = tlv(SEQUENCE, concat(parts))

    private fun set(vararg parts: ByteArray) = tlv(SET, concat(parts))

    private fun concat(parts: Array<out ByteArray>): ByteArray = parts.fold(ByteArray(0)) { acc, part -> acc + part }

    private fun tlv(tag: Int, content: ByteArray): ByteArray {
        val length = content.size
        val header = when {
            length < 0x80 -> byteArrayOf(tag.toByte(), length.toByte())
            length < 0x100 -> byteArrayOf(tag.toByte(), 0x81.toByte(), length.toByte())
            length < 0x10000 -> byteArrayOf(tag.toByte(), 0x82.toByte(), (length shr 8).toByte(), length.toByte())
            else -> error("DER content too long")
        }
        return header + content
    }
}
