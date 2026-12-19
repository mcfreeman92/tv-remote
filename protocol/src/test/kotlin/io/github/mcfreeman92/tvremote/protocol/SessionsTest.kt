package io.github.mcfreeman92.tvremote.protocol

import io.github.mcfreeman92.tvremote.protocol.proto.RemoteDirection
import java.security.interfaces.RSAPublicKey
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** The client against a fake TV over real TLS sockets on the loopback interface. */
class SessionsTest {
    private val phone = SelfSignedCertificate.generate("phone")
    private val tv = FakeTv()
    private val host = "127.0.0.1"

    @After
    fun tearDown() = tv.close()

    private fun validCode() = FakeTv.validCode(phone.certificate.publicKey as RSAPublicKey, tv.identity.certificate.publicKey as RSAPublicKey)

    @Test(timeout = 30_000)
    fun pairingSucceedsWithTheCodeShownOnTheTv() {
        val code = validCode()
        val served = tv.servePairing(code)
        val pinned = PairingSession.open(host, phone, port = tv.port).use { session ->
            session.begin("Mi móvil")
            session.finish(code.lowercase())
        }
        served.get(10, TimeUnit.SECONDS)
        assertArrayEquals(tv.serverCertificateDer, pinned)
    }

    @Test(timeout = 30_000)
    fun aTypoIsCaughtWithoutAskingTheTvAndCanBeRetried() {
        val code = validCode()
        val served = tv.servePairing(code)
        PairingSession.open(host, phone, port = tv.port).use { session ->
            session.begin("Mi móvil")
            val wrong = "%02X%s".format((code.substring(0, 2).toInt(16) + 1) and 0xFF, code.substring(2))
            try {
                session.finish(wrong)
                fail("expected InvalidCode")
            } catch (e: TvRemoteException.InvalidCode) {
            }
            session.finish(code) // same session, right code
        }
        served.get(10, TimeUnit.SECONDS)
    }

    @Test(timeout = 30_000)
    fun aBadSecretRefusedByTheTvIsReportedAsInvalidCode() {
        val code = validCode()
        tv.servePairing(code, acceptSecret = false)
        PairingSession.open(host, phone, port = tv.port).use { session ->
            session.begin("Mi móvil")
            try {
                session.finish(code)
                fail("expected InvalidCode")
            } catch (e: TvRemoteException.InvalidCode) {
            }
        }
    }

    @Test(timeout = 30_000)
    fun controlLinkHandshakesAnswersPingsAndSendsKeys() {
        val (log, _) = tv.serveRemote()
        val ready = java.util.concurrent.CountDownLatch(1)
        val session = RemoteSession.open(host, phone, tv.serverCertificateDer, port = tv.port)
        val ended = java.util.concurrent.CompletableFuture<Throwable>()
        Thread {
            try {
                session.run { ready.countDown() }
            } catch (e: Throwable) {
                ended.complete(e)
            }
        }.apply { isDaemon = true }.start()

        assertTrue("TV never became ready", ready.await(10, TimeUnit.SECONDS))
        // Only the features we want AND the TV supports (0x1FF: no app links) are enabled: ping + key + ime + power + volume.
        val enabled = RemoteSession.FEATURE_PING or RemoteSession.FEATURE_KEY or RemoteSession.FEATURE_IME or RemoteSession.FEATURE_POWER or RemoteSession.FEATURE_VOLUME
        assertEquals(enabled, log.configureCode1.get(5, TimeUnit.SECONDS))
        assertEquals(103, log.setActive.get(5, TimeUnit.SECONDS))
        assertEquals(7, log.pong.get(5, TimeUnit.SECONDS)) // the ping value is echoed

        session.sendKey(19)
        session.sendKey(164, RemoteDirection.SHORT)
        assertEquals(19 to RemoteDirection.SHORT_VALUE, log.keys.poll(5, TimeUnit.SECONDS))
        assertEquals(164 to RemoteDirection.SHORT_VALUE, log.keys.poll(5, TimeUnit.SECONDS))

        session.close()
        val reason = ended.get(10, TimeUnit.SECONDS)
        assertTrue("was $reason", reason is TvRemoteException.ConnectionClosed)
    }

    @Test(timeout = 30_000)
    fun theTvLeavingEndsTheLinkWithConnectionClosed() {
        val (log, done) = tv.serveRemote(closeWhenKeyCount = 1)
        val ready = java.util.concurrent.CountDownLatch(1)
        val session = RemoteSession.open(host, phone, tv.serverCertificateDer, port = tv.port)
        val ended = java.util.concurrent.CompletableFuture<Throwable>()
        Thread { try { session.run { ready.countDown() } } catch (e: Throwable) { ended.complete(e) } }.apply { isDaemon = true }.start()
        assertTrue(ready.await(10, TimeUnit.SECONDS))
        log.pong.get(5, TimeUnit.SECONDS) // the TV reads the pong before any key
        session.sendKey(4)
        done.get(10, TimeUnit.SECONDS)
        val reason = ended.get(10, TimeUnit.SECONDS)
        assertTrue("was $reason", reason is TvRemoteException.ConnectionClosed)
    }

    @Test(timeout = 30_000)
    fun aDifferentTvCertificateIsRefused() {
        tv.serveRemote()
        val someoneElse = SelfSignedCertificate.generate("impostor").certificate.encoded
        try {
            RemoteSession.open(host, phone, someoneElse, port = tv.port)
            fail("expected PinMismatch")
        } catch (e: TvRemoteException.PinMismatch) {
        }
    }

    @Test(timeout = 30_000)
    fun aTvThatDropsUsRightAfterTlsMeansWeAreNotPaired() {
        tv.serveAndHangUp()
        val session = RemoteSession.open(host, phone, tv.serverCertificateDer, port = tv.port)
        try {
            session.run { fail("must not become ready") }
        } catch (e: TvRemoteException.NotAuthorized) {
        }
    }

    @Test(timeout = 30_000)
    fun nothingListeningIsAConnectionFailure() {
        val port = tv.port
        tv.close()
        try {
            RemoteSession.open(host, phone, tv.serverCertificateDer, port = port, timeoutMs = 2_000)
            fail("expected ConnectionFailed")
        } catch (e: TvRemoteException.ConnectionFailed) {
        }
    }

    @Test(timeout = 30_000)
    fun aSlowTvIsWaitedForAndTheStepsItSendsAreReported() {
        tv.serveRemote(silentForMs = 1_500)
        val heard = java.util.concurrent.CopyOnWriteArrayList<String>()
        val ready = java.util.concurrent.CountDownLatch(1)
        val session = RemoteSession.open(host, phone, tv.serverCertificateDer, port = tv.port, handshakeTimeoutMs = 5_000)
        Thread {
            try {
                session.run(onHeard = { heard.add(it) }, onReady = { ready.countDown() })
            } catch (_: TvRemoteException) {
            }
        }.apply { isDaemon = true }.start()

        assertTrue("a TV slower than 1.5 s must not be given up on", ready.await(10, TimeUnit.SECONDS))
        assertEquals(listOf("configure", "set_active", "start"), heard.toList())
        session.close()
    }

    @Test(timeout = 30_000)
    fun aTvThatNeverSaysAnythingEndsAsTimedOutAfterTheHandshakeTimeout() {
        tv.serveRemote(silentForMs = 20_000)
        val heard = java.util.concurrent.CopyOnWriteArrayList<String>()
        val session = RemoteSession.open(host, phone, tv.serverCertificateDer, port = tv.port, handshakeTimeoutMs = 1_000)
        try {
            session.run(onHeard = { heard.add(it) }, onReady = { fail("must not become ready") })
        } catch (e: TvRemoteException.TimedOut) {
        }
        assertTrue(heard.isEmpty())
        session.close()
    }

    @Test(timeout = 30_000)
    fun aMessageWeHaveNoDefinitionForIsNamedByItsFieldNumber() {
        tv.serveRemote(sendVolumeLevelBeforeStart = true)
        val heard = java.util.concurrent.CopyOnWriteArrayList<String>()
        val ready = java.util.concurrent.CountDownLatch(1)
        val session = RemoteSession.open(host, phone, tv.serverCertificateDer, port = tv.port)
        Thread {
            try {
                session.run(onHeard = { heard.add(it) }, onReady = { ready.countDown() })
            } catch (_: TvRemoteException) {
            }
        }.apply { isDaemon = true }.start()

        assertTrue(ready.await(10, TimeUnit.SECONDS))
        assertEquals(listOf("configure", "set_active", "other(50)", "start"), heard.toList())
        session.close()
    }

    @Test(timeout = 30_000)
    fun textIsInsertedWithTheCountersTheTvAnnounced() {
        val (log, _) = tv.serveRemote(announceTextField = true)
        val ready = java.util.concurrent.CountDownLatch(1)
        val field = java.util.concurrent.CountDownLatch(1)
        val session = RemoteSession.open(host, phone, tv.serverCertificateDer, port = tv.port)
        session.onTextField = { field.countDown() }
        Thread {
            try {
                session.run { ready.countDown() }
            } catch (_: TvRemoteException) {
            }
        }.apply { isDaemon = true }.start()

        assertTrue(ready.await(10, TimeUnit.SECONDS))
        assertTrue("the TV announced a text field", field.await(10, TimeUnit.SECONDS))
        assertTrue(session.textFieldHeard)
        log.pong.get(5, TimeUnit.SECONDS) // the fake TV reads one message as the pong: do not let the text overtake it
        session.sendText("hola ñ")
        assertEquals(Triple("hola ñ", 5, 9), log.texts.poll(5, TimeUnit.SECONDS))
        session.close()
    }

    @Test(timeout = 30_000)
    fun noTextFieldIsClaimedUntilTheTvAnnouncesOne() {
        tv.serveRemote()
        val ready = java.util.concurrent.CountDownLatch(1)
        val session = RemoteSession.open(host, phone, tv.serverCertificateDer, port = tv.port)
        Thread {
            try {
                session.run { ready.countDown() }
            } catch (_: TvRemoteException) {
            }
        }.apply { isDaemon = true }.start()
        assertTrue(ready.await(10, TimeUnit.SECONDS))
        assertTrue(!session.textFieldHeard)
        session.close()
    }
}
