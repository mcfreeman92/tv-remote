package io.github.mcfreeman92.tvremote

import android.app.Application
import android.view.KeyEvent
import androidx.lifecycle.AndroidViewModel
import io.github.mcfreeman92.tvremote.protocol.TextDiff

class RemoteViewModel(app: Application) : AndroidViewModel(app) {
    val controller = RemoteController(app)

    /**
     * The text being typed on the phone went from [old] to [new]: do the same on the TV (Backspaces, then the new part).
     * [numeric] types digits as number keys, which also works on screens that are not text fields (a PIN, a channel).
     */
    fun edit(old: String, new: String, numeric: Boolean) {
        val edit = TextDiff.between(old, new)
        repeat(edit.deletes) { controller.press(KeyEvent.KEYCODE_DEL) }
        if (edit.insert.isEmpty()) return
        if (numeric) {
            for (c in edit.insert) if (c in '0'..'9') controller.press(KeyEvent.KEYCODE_0 + (c - '0'))
        } else {
            controller.typeText(edit.insert)
        }
    }

    fun enter() = controller.press(KeyEvent.KEYCODE_ENTER)

    override fun onCleared() = controller.release()
}
