package io.github.mcfreeman92.tvremote.protocol

import java.security.interfaces.RSAPublicKey
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SelfSignedCertificateTest {
    private val identity = SelfSignedCertificate.generate("tvremote-test", now = Instant.parse("2026-12-19T00:00:00Z"))
    private val cert = identity.certificate

    @Test
    fun isParsedAndSelfSigned() {
        assertEquals("CN=tvremote-test", cert.subjectX500Principal.name)
        assertEquals(cert.subjectX500Principal, cert.issuerX500Principal)
        cert.verify(cert.publicKey) // throws if the signature is wrong
        assertEquals("SHA256withRSA", cert.sigAlgName)
        assertEquals(3, cert.version)
    }

    @Test
    fun usesA2048BitRsaKeyThatMatchesThePrivateKey() {
        val publicKey = cert.publicKey as RSAPublicKey
        assertEquals(2048, publicKey.modulus.bitLength())
        val signature = java.security.Signature.getInstance("SHA256withRSA")
        signature.initSign(identity.privateKey)
        signature.update(byteArrayOf(1, 2, 3))
        val signed = signature.sign()
        signature.initVerify(publicKey)
        signature.update(byteArrayOf(1, 2, 3))
        assertTrue(signature.verify(signed))
    }

    @Test
    fun hasTheExtensionsTheReferenceImplementationAdds() {
        assertEquals(0, cert.basicConstraints) // CA = true, pathLen = 0
        val names = cert.subjectAlternativeNames!!.map { it[0] as Int to it[1] as String }
        assertEquals(listOf(2 to "tvremote-test"), names) // 2 = dNSName
    }

    @Test
    fun isValidForTenYears() {
        assertNotNull(cert.notBefore)
        assertTrue(cert.notBefore.toInstant().isBefore(Instant.parse("2001-01-01T00:00:00Z")))
        val years = (cert.notAfter.time - Instant.parse("2026-12-19T00:00:00Z").toEpochMilli()) / (365.0 * 24 * 3600 * 1000)
        assertEquals(10.0, years, 0.05)
        cert.checkValidity(java.util.Date.from(Instant.parse("2030-01-01T00:00:00Z")))
    }
}
