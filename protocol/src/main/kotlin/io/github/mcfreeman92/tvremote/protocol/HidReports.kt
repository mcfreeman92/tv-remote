package io.github.mcfreeman92.tvremote.protocol

/** One HID input report: [id] is the report ID of the descriptor, [data] the bytes after it. */
class HidReport(val id: Int, val data: ByteArray)

/**
 * What the phone says to the TV over Bluetooth: it presents itself as a HID keyboard plus a "consumer control"
 * (the media and system keys of a remote). The TV's own Android maps those usages to the same `KEYCODE_*` the
 * Wi‑Fi link sends, so a button means the same thing on both links.
 *
 * Pure bytes, no Android: the Bluetooth plumbing lives in the app.
 */
object HidReports {
    const val KEYBOARD_ID = 1
    const val CONSUMER_ID = 2

    /** HID report descriptor: report 1 = 8-byte keyboard (modifiers, reserved, 6 keys); report 2 = one 16-bit consumer usage. */
    val DESCRIPTOR: ByteArray = intArrayOf(
        // Keyboard
        0x05, 0x01, // Usage Page (Generic Desktop)
        0x09, 0x06, // Usage (Keyboard)
        0xA1, 0x01, // Collection (Application)
        0x85, KEYBOARD_ID, //   Report ID
        0x05, 0x07, //   Usage Page (Keyboard)
        0x19, 0xE0, 0x29, 0xE7, //   Usage Min/Max: modifiers
        0x15, 0x00, 0x25, 0x01, //   Logical 0..1
        0x75, 0x01, 0x95, 0x08, //   8 × 1 bit
        0x81, 0x02, //   Input (Data, Variable, Absolute): modifier byte
        0x95, 0x01, 0x75, 0x08, //   1 × 8 bits
        0x81, 0x01, //   Input (Constant): reserved byte
        0x95, 0x06, 0x75, 0x08, //   6 × 8 bits
        0x15, 0x00, 0x25, 0x65, //   Logical 0..101
        0x05, 0x07, 0x19, 0x00, 0x29, 0x65, //   Usage Min/Max: keys
        0x81, 0x00, //   Input (Data, Array): pressed keys
        0xC0, // End Collection
        // Consumer control
        0x05, 0x0C, // Usage Page (Consumer)
        0x09, 0x01, // Usage (Consumer Control)
        0xA1, 0x01, // Collection (Application)
        0x85, CONSUMER_ID, //   Report ID
        0x15, 0x00, 0x26, 0xFF, 0x03, //   Logical 0..0x3FF
        0x19, 0x00, 0x2A, 0xFF, 0x03, //   Usage Min/Max 0..0x3FF
        0x75, 0x10, 0x95, 0x01, //   1 × 16 bits
        0x81, 0x00, //   Input (Data, Array)
        0xC0, // End Collection
    ).let { values -> ByteArray(values.size) { values[it].toByte() } }

    /** A key the TV understands over HID: a usage on the keyboard page or on the consumer page. */
    sealed interface Key {
        val usage: Int

        data class Keyboard(override val usage: Int) : Key
        data class Consumer(override val usage: Int) : Key
    }

    // Android KeyEvent.KEYCODE_* values (a stable public ABI), kept as numbers so this module stays pure JVM.
    private const val KEYCODE_HOME = 3
    private const val KEYCODE_BACK = 4
    private const val KEYCODE_0 = 7
    private const val KEYCODE_ENTER = 66
    private const val KEYCODE_DEL = 67
    private const val KEYCODE_DPAD_UP = 19
    private const val KEYCODE_DPAD_DOWN = 20
    private const val KEYCODE_DPAD_LEFT = 21
    private const val KEYCODE_DPAD_RIGHT = 22
    private const val KEYCODE_DPAD_CENTER = 23
    private const val KEYCODE_VOLUME_UP = 24
    private const val KEYCODE_VOLUME_DOWN = 25
    private const val KEYCODE_MEDIA_PLAY_PAUSE = 85
    private const val KEYCODE_MEDIA_NEXT = 87
    private const val KEYCODE_MEDIA_PREVIOUS = 88
    private const val KEYCODE_VOLUME_MUTE = 164

    /**
     * Buttons over HID, by Android key code. OK is Enter (what a keyboard has; Android TV treats it as a click);
     * Back, Home, volume and play/pause are the consumer-control usages "AC Back", "AC Home", "Volume Up/Down",
     * "Mute", "Play/Pause" and "Scan Next/Previous Track".
     */
    private val KEYS: Map<Int, Key> = mapOf(
        KEYCODE_DPAD_RIGHT to Key.Keyboard(0x4F),
        KEYCODE_DPAD_LEFT to Key.Keyboard(0x50),
        KEYCODE_DPAD_DOWN to Key.Keyboard(0x51),
        KEYCODE_DPAD_UP to Key.Keyboard(0x52),
        KEYCODE_DPAD_CENTER to Key.Keyboard(0x28),
        KEYCODE_BACK to Key.Consumer(0x224),
        KEYCODE_HOME to Key.Consumer(0x223),
        KEYCODE_VOLUME_UP to Key.Consumer(0xE9),
        KEYCODE_VOLUME_DOWN to Key.Consumer(0xEA),
        KEYCODE_VOLUME_MUTE to Key.Consumer(0xE2),
        KEYCODE_MEDIA_PLAY_PAUSE to Key.Consumer(0xCD),
        KEYCODE_MEDIA_NEXT to Key.Consumer(0xB5), // Scan Next Track
        KEYCODE_MEDIA_PREVIOUS to Key.Consumer(0xB6), // Scan Previous Track
    )

    /** Digits, Enter and Backspace, for the numeric pad. Android key codes 7..16 are 0..9; HID usages 0x1E..0x26 are 1..9, 0x27 is 0. */
    private val TYPING_KEYS: Map<Int, Key> = buildMap {
        for (digit in 0..9) put(KEYCODE_0 + digit, Key.Keyboard(if (digit == 0) 0x27 else 0x1D + digit))
        put(KEYCODE_ENTER, Key.Keyboard(0x28))
        put(KEYCODE_DEL, Key.Keyboard(0x2A))
    }

    /** The HID key for an Android key code, or null if this link cannot send it. */
    fun keyFor(androidKeyCode: Int): Key? = KEYS[androidKeyCode] ?: TYPING_KEYS[androidKeyCode]

    fun press(key: Key): HidReport = when (key) {
        is Key.Keyboard -> HidReport(KEYBOARD_ID, byteArrayOf(0, 0, key.usage.toByte(), 0, 0, 0, 0, 0))
        is Key.Consumer -> HidReport(CONSUMER_ID, byteArrayOf((key.usage and 0xFF).toByte(), (key.usage shr 8).toByte()))
    }

    fun release(key: Key): HidReport = when (key) {
        is Key.Keyboard -> HidReport(KEYBOARD_ID, ByteArray(8))
        is Key.Consumer -> HidReport(CONSUMER_ID, ByteArray(2))
    }

    private const val LEFT_SHIFT = 0x02

    // US keyboard layout: the characters a generic HID keyboard types, as (usage, needs shift).
    private const val UNSHIFTED_SYMBOLS = "-=[]\\;'`,./"
    private const val SHIFTED_SYMBOLS = "_+{}|:\"~<>?"
    private val SYMBOL_USAGES = intArrayOf(0x2D, 0x2E, 0x2F, 0x30, 0x31, 0x33, 0x34, 0x35, 0x36, 0x37, 0x38)
    private const val SHIFTED_DIGITS = "!@#$%^&*()" // shift + 1..9, 0

    private fun usageOf(c: Char): Pair<Int, Boolean>? = when (c) {
        in 'a'..'z' -> (0x04 + (c - 'a')) to false
        in 'A'..'Z' -> (0x04 + (c - 'A')) to true
        in '1'..'9' -> (0x1E + (c - '1')) to false
        '0' -> 0x27 to false
        ' ' -> 0x2C to false
        '\n' -> 0x28 to false
        else -> {
            val shiftedDigit = SHIFTED_DIGITS.indexOf(c)
            val plain = UNSHIFTED_SYMBOLS.indexOf(c)
            val shifted = SHIFTED_SYMBOLS.indexOf(c)
            when {
                shiftedDigit >= 0 -> (0x1E + shiftedDigit) to true // "!" is shift+1 … ")" is shift+0 (usage 0x27)
                plain >= 0 -> SYMBOL_USAGES[plain] to false
                shifted >= 0 -> SYMBOL_USAGES[shifted] to true
                else -> null
            }
        }
    }

    /** True if [c] can be typed over HID (plain US keyboard: no accents, no ñ, no emoji). */
    fun canType(c: Char): Boolean = usageOf(c) != null

    /** The reports that type [c] (key down, key up), or null if a US keyboard has no such key. */
    fun typeChar(c: Char): Pair<HidReport, HidReport>? {
        val (usage, shift) = usageOf(c) ?: return null
        val down = HidReport(KEYBOARD_ID, byteArrayOf(if (shift) LEFT_SHIFT.toByte() else 0, 0, usage.toByte(), 0, 0, 0, 0, 0))
        return down to HidReport(KEYBOARD_ID, ByteArray(8))
    }
}
