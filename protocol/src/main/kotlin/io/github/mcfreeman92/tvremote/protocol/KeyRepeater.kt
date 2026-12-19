package io.github.mcfreeman92.tvremote.protocol

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Turns a held button into repeated presses: one at once, then (for keys that repeat) one every [intervalMs]
 * after [initialDelayMs] until released. Repetition is done here, one SHORT press at a time, so it behaves the
 * same on every TV.
 */
class KeyRepeater(
    private val scope: CoroutineScope,
    private val initialDelayMs: Long = 400,
    private val intervalMs: Long = 100,
    private val send: (keyCode: Int) -> Unit,
) {
    private var job: Job? = null

    fun press(keyCode: Int, repeats: Boolean) {
        release()
        send(keyCode)
        if (repeats) {
            job = scope.launch {
                delay(initialDelayMs)
                while (isActive) {
                    send(keyCode)
                    delay(intervalMs)
                }
            }
        }
    }

    fun release() {
        job?.cancel()
        job = null
    }
}
