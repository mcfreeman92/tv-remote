package io.github.mcfreeman92.tvremote.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HidReportsTest {
    /** Walks the descriptor items and returns, per report ID, how many bits its Input items add up to. */
    private fun inputBitsPerReport(descriptor: ByteArray): Map<Int, Int> {
        val bits = LinkedHashMap<Int, Int>()
        var reportId = 0
        var size = 0
        var count = 0
        var depth = 0
        var i = 0
        while (i < descriptor.size) {
            val prefix = descriptor[i].toInt() and 0xFF
            val dataLength = when (prefix and 0x03) { 3 -> 4; else -> prefix and 0x03 }
            val type = (prefix shr 2) and 0x03
            val tag = prefix shr 4
            var value = 0
            for (b in 0 until dataLength) value = value or ((descriptor[i + 1 + b].toInt() and 0xFF) shl (8 * b))
            when (type) {
                0 -> when (tag) { // main
                    0x8 -> bits.merge(reportId, size * count, Int::plus) // Input
                    0xA -> depth++ // Collection
                    0xC -> depth-- // End collection
                }
                1 -> when (tag) { // global
                    0x7 -> size = value // Report Size
                    0x8 -> reportId = value // Report ID
                    0x9 -> count = value // Report Count
                }
            }
            i += 1 + dataLength
        }
        assertEquals("collections must balance", 0, depth)
        return bits
    }

    @Test
    fun `descriptor is well formed and matches the report sizes we send`() {
        val bits = inputBitsPerReport(HidReports.DESCRIPTOR)
        assertEquals(mapOf(HidReports.KEYBOARD_ID to 64, HidReports.CONSUMER_ID to 16), bits)
    }

    @Test
    fun `every button of the remote has a HID key, and reports have the size of the descriptor`() {
        val androidKeyCodes = listOf(19, 20, 21, 22, 23, 4, 3, 24, 25, 164, 85, 87, 88)
        for (code in androidKeyCodes) {
            val key = checkNotNull(HidReports.keyFor(code)) { "no HID key for Android key code $code" }
            val expectedBytes = if (key is HidReports.Key.Keyboard) 8 else 2
            assertEquals(expectedBytes, HidReports.press(key).data.size)
            assertEquals(expectedBytes, HidReports.release(key).data.size)
            assertEquals(HidReports.press(key).id, HidReports.release(key).id)
        }
    }

    @Test
    fun `arrow keys and enter are keyboard usages in the key slot of the report`() {
        val up = HidReports.press(HidReports.keyFor(19)!!)
        assertEquals(HidReports.KEYBOARD_ID, up.id)
        assertArrayEquals(byteArrayOf(0, 0, 0x52, 0, 0, 0, 0, 0), up.data)
        assertArrayEquals(byteArrayOf(0, 0, 0x28, 0, 0, 0, 0, 0), HidReports.press(HidReports.keyFor(23)!!).data)
    }

    @Test
    fun `consumer keys are sent little endian and released with zero`() {
        val back = HidReports.keyFor(4)!!
        assertEquals(HidReports.CONSUMER_ID, HidReports.press(back).id)
        assertArrayEquals(byteArrayOf(0x24, 0x02), HidReports.press(back).data) // AC Back = 0x0224
        assertArrayEquals(byteArrayOf(0x23, 0x02), HidReports.press(HidReports.keyFor(3)!!).data) // AC Home = 0x0223
        assertArrayEquals(byteArrayOf(0xE9.toByte(), 0), HidReports.press(HidReports.keyFor(24)!!).data) // Volume Up
        assertArrayEquals(byteArrayOf(0xB5.toByte(), 0), HidReports.press(HidReports.keyFor(87)!!).data) // Next track
        assertArrayEquals(byteArrayOf(0xB6.toByte(), 0), HidReports.press(HidReports.keyFor(88)!!).data) // Previous track
        assertArrayEquals(byteArrayOf(0, 0), HidReports.release(back).data)
    }

    @Test
    fun `a key the link cannot send is reported as such, never mapped to something else`() {
        assertNull(HidReports.keyFor(26)) // KEYCODE_POWER
    }
}
