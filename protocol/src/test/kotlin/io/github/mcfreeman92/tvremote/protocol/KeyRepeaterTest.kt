package io.github.mcfreeman92.tvremote.protocol

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class KeyRepeaterTest {
    private val sent = mutableListOf<Int>()

    private fun TestScope.repeater() = KeyRepeater(this, initialDelayMs = 400, intervalMs = 100) { sent += it }

    @Test
    fun aTapSendsOnePress() = kotlinx.coroutines.test.runTest(StandardTestDispatcher()) {
        val repeater = repeater()
        repeater.press(19, repeats = true)
        advanceTimeBy(300)
        repeater.release()
        advanceTimeBy(2_000)
        assertEquals(listOf(19), sent)
    }

    @Test
    fun holdingRepeatsAfterTheInitialDelayUntilReleased() = kotlinx.coroutines.test.runTest(StandardTestDispatcher()) {
        val repeater = repeater()
        repeater.press(24, repeats = true)
        runCurrent()
        advanceTimeBy(401) // initial delay passed: first repeat
        runCurrent()
        assertEquals(2, sent.size)
        advanceTimeBy(300)
        runCurrent()
        assertEquals(5, sent.size)
        repeater.release()
        advanceTimeBy(1_000)
        assertEquals(5, sent.size)
        assertEquals(setOf(24), sent.toSet())
    }

    @Test
    fun keysThatDoNotRepeatSendOnlyOnce() = kotlinx.coroutines.test.runTest(StandardTestDispatcher()) {
        val repeater = repeater()
        repeater.press(4, repeats = false)
        advanceTimeBy(5_000)
        repeater.release()
        assertEquals(listOf(4), sent)
    }

    @Test
    fun pressingAnotherKeyStopsTheFirstRepeat() = kotlinx.coroutines.test.runTest(StandardTestDispatcher()) {
        val repeater = repeater()
        repeater.press(19, repeats = true)
        advanceTimeBy(1_000)
        repeater.press(20, repeats = false)
        val before = sent.size // includes the immediate press of 20
        advanceTimeBy(1_000)
        assertEquals(before, sent.size)
        assertEquals(20, sent.last())
        assertEquals(1, sent.count { it == 20 })
    }
}
