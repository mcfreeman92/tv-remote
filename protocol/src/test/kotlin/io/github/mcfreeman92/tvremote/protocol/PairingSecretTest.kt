package io.github.mcfreeman92.tvremote.protocol

import java.math.BigInteger
import java.security.interfaces.RSAPublicKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class PairingSecretTest {
    /** The JDK refuses RSA keys under 512 bits, so the small known-answer vectors use a bare key object. */
    private fun key(modulus: String, exponent: Long): RSAPublicKey = object : RSAPublicKey {
        override fun getModulus() = BigInteger(modulus, 16)
        override fun getPublicExponent() = BigInteger.valueOf(exponent)
        override fun getAlgorithm() = "RSA"
        override fun getFormat(): String? = null
        override fun getEncoded(): ByteArray? = null
        override fun getParams(): java.security.spec.AlgorithmParameterSpec? = null
    }

    // Small keys with a leading bit set in the modulus: the hash must use minimal unsigned bytes (no 0x00 sign byte).
    private val client = key("C1A2B3C4D5E6F70811223344", 65537)
    private val server = key("9F8E7D6C5B4A39281716", 3)

    @Test
    fun matchesTheReferenceImplementation() {
        // Expected digest computed independently with Python's hashlib following androidtvremote2's pairing.py.
        val secret = PairingSecret.compute(client, server, "51B2C3")
        assertEquals("5102f3010e3a7fe79e4e4154a21786bbd8bd4a7bc698662752ddfea17a7d3413", secret.joinToString("") { "%02x".format(it) })
    }

    @Test
    fun lowerCaseCodeIsAccepted() {
        PairingSecret.compute(client, server, "51b2c3")
    }

    @Test
    fun checksumByteMismatchIsRejectedLocally() {
        try {
            PairingSecret.compute(client, server, "A1B2C3")
            fail("expected InvalidCode")
        } catch (e: TvRemoteException.InvalidCode) {
        }
    }

    @Test
    fun malformedCodesAreRejected() {
        for (bad in listOf("", "51B2C", "51B2C3D", "51B2CG", "51 2C3")) {
            assertFalse(bad, PairingSecret.isValidCodeFormat(bad))
            try {
                PairingSecret.compute(client, server, bad)
                fail("expected InvalidCode for '$bad'")
            } catch (e: TvRemoteException.InvalidCode) {
            }
        }
        assertTrue(PairingSecret.isValidCodeFormat("0aF9c1"))
    }
}
