package io.github.mcfreeman92.tvremote.protocol

/**
 * What to do on the TV so the text of its field goes from [old] to [new] while the user types on the phone: press
 * Backspace [Edit.deletes] times, then insert [Edit.insert]. It only looks for the common start, so an autocorrect that
 * rewrites a word costs a few Backspaces and a retype, and it never needs to read the TV's field.
 */
object TextDiff {
    data class Edit(val deletes: Int, val insert: String) {
        val isEmpty: Boolean get() = deletes == 0 && insert.isEmpty()
    }

    fun between(old: String, new: String): Edit {
        var common = 0
        val limit = minOf(old.length, new.length)
        while (common < limit && old[common] == new[common]) common++
        // Do not cut an emoji or other surrogate pair in half.
        if (common > 0 && common < old.length && Character.isHighSurrogate(old[common - 1])) common--
        return Edit(deletes = old.codePointCount(common, old.length), insert = new.substring(common))
    }
}
