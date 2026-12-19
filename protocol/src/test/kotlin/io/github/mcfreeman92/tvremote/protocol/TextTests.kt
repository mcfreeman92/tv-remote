package io.github.mcfreeman92.tvremote.protocol

import org.junit.Assert.assertEquals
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
