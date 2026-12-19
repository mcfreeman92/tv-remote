package io.github.mcfreeman92.tvremote.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextDiffTest {
    @Test
    fun typingAddsAtTheEnd() = assertEquals(TextDiff.Edit(0, "a"), TextDiff.between("hol", "hola"))

    @Test
    fun typingMoreThanOneCharacterAtOnce() = assertEquals(TextDiff.Edit(0, "la"), TextDiff.between("ho", "hola"))

    @Test
    fun backspaceDeletesOne() = assertEquals(TextDiff.Edit(1, ""), TextDiff.between("hola", "hol"))

    @Test
    fun anAutocorrectedWordIsDeletedAndRetyped() = assertEquals(TextDiff.Edit(3, "ola"), TextDiff.between("hxla", "hola"))

    @Test
    fun replacingTheTailKeepsTheCommonStart() = assertEquals(TextDiff.Edit(2, "xy"), TextDiff.between("abcd", "abxy"))

    @Test
    fun nothingChangedIsEmpty() = assertTrue(TextDiff.between("same", "same").isEmpty)

    @Test
    fun clearingTheFieldDeletesEverything() = assertEquals(TextDiff.Edit(4, ""), TextDiff.between("hola", ""))

    @Test
    fun anEmojiCountsAsOneBackspace() {
        val smile = "\uD83D\uDE00" // two UTF-16 chars, one character
        assertEquals(TextDiff.Edit(1, ""), TextDiff.between("a$smile", "a"))
        assertEquals(TextDiff.Edit(1, "\uD83D\uDE01"), TextDiff.between("a$smile", "a\uD83D\uDE01"))
    }
}

class HidTypingTest {
    private fun down(c: Char) = HidReports.typeChar(c)!!.first.data

    @Test
    fun lettersUseTheirUsageAndCapitalsAddShift() {
        assertArrayEquals(byteArrayOf(0, 0, 0x04, 0, 0, 0, 0, 0), down('a'))
        assertArrayEquals(byteArrayOf(0, 0, 0x1D, 0, 0, 0, 0, 0), down('z'))
        assertArrayEquals(byteArrayOf(2, 0, 0x04, 0, 0, 0, 0, 0), down('A'))
    }

    @Test
    fun digitsAndTheirShiftedSymbols() {
        assertArrayEquals(byteArrayOf(0, 0, 0x1E, 0, 0, 0, 0, 0), down('1'))
        assertArrayEquals(byteArrayOf(0, 0, 0x27, 0, 0, 0, 0, 0), down('0'))
        assertArrayEquals(byteArrayOf(2, 0, 0x1E, 0, 0, 0, 0, 0), down('!'))
        assertArrayEquals(byteArrayOf(2, 0, 0x27, 0, 0, 0, 0, 0), down(')'))
        assertArrayEquals(byteArrayOf(2, 0, 0x1F, 0, 0, 0, 0, 0), down('@'))
    }

    @Test
    fun spaceAndPunctuation() {
        assertArrayEquals(byteArrayOf(0, 0, 0x2C, 0, 0, 0, 0, 0), down(' '))
        assertArrayEquals(byteArrayOf(0, 0, 0x37, 0, 0, 0, 0, 0), down('.'))
        assertArrayEquals(byteArrayOf(2, 0, 0x38, 0, 0, 0, 0, 0), down('?'))
        assertArrayEquals(byteArrayOf(0, 0, 0x2D, 0, 0, 0, 0, 0), down('-'))
        assertArrayEquals(byteArrayOf(2, 0, 0x2D, 0, 0, 0, 0, 0), down('_'))
        assertArrayEquals(byteArrayOf(0, 0, 0x31, 0, 0, 0, 0, 0), down('\\'))
    }

    @Test
    fun everyKeyIsReleasedWithAnEmptyReport() {
        val (_, up) = HidReports.typeChar('x')!!
        assertEquals(HidReports.KEYBOARD_ID, up.id)
        assertArrayEquals(ByteArray(8), up.data)
    }

    @Test
    fun whatAUsKeyboardCannotTypeIsReportedNotGuessed() {
        for (c in "ñáéü€😀") assertFalse("$c", HidReports.canType(c))
        assertNull(HidReports.typeChar('ñ'))
        assertTrue(HidReports.canType('a') && HidReports.canType('~'))
    }

    @Test
    fun numericPadKeysAndBackspaceAreMapped() {
        // Android KEYCODE_0..9 = 7..16, KEYCODE_ENTER = 66, KEYCODE_DEL = 67
        assertArrayEquals(byteArrayOf(0, 0, 0x27, 0, 0, 0, 0, 0), HidReports.press(HidReports.keyFor(7)!!).data) // 0
        assertArrayEquals(byteArrayOf(0, 0, 0x1E, 0, 0, 0, 0, 0), HidReports.press(HidReports.keyFor(8)!!).data) // 1
        assertArrayEquals(byteArrayOf(0, 0, 0x26, 0, 0, 0, 0, 0), HidReports.press(HidReports.keyFor(16)!!).data) // 9
        assertArrayEquals(byteArrayOf(0, 0, 0x28, 0, 0, 0, 0, 0), HidReports.press(HidReports.keyFor(66)!!).data)
        assertArrayEquals(byteArrayOf(0, 0, 0x2A, 0, 0, 0, 0, 0), HidReports.press(HidReports.keyFor(67)!!).data)
    }
}
