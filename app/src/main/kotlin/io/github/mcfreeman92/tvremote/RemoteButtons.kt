package io.github.mcfreeman92.tvremote

import android.view.KeyEvent

/** Where a button sits on the screen. Buttons of a zone are laid out in a grid by [RemoteButton.row] and [RemoteButton.col]. */
enum class Zone { DPad, Navigation, Volume, Media }

/**
 * One button of the remote. [repeats]: holding it keeps pressing the key.
 * [keyCode] is an Android `KeyEvent.KEYCODE_*`, which is also the number the TV expects.
 */
class RemoteButton(
    val label: String,
    val description: String,
    val keyCode: Int,
    val zone: Zone,
    val row: Int,
    val col: Int,
    val repeats: Boolean = false,
)

/**
 * THE list of buttons of the remote. Add, remove or reorder buttons here and the screen follows.
 * There is no power button on purpose: the target TV box has no real standby and its effect is untested.
 */
val REMOTE_BUTTONS: List<RemoteButton> = listOf(
    RemoteButton("▲", "Arriba", KeyEvent.KEYCODE_DPAD_UP, Zone.DPad, row = 0, col = 1, repeats = true),
    RemoteButton("◀", "Izquierda", KeyEvent.KEYCODE_DPAD_LEFT, Zone.DPad, row = 1, col = 0, repeats = true),
    RemoteButton("OK", "OK", KeyEvent.KEYCODE_DPAD_CENTER, Zone.DPad, row = 1, col = 1),
    RemoteButton("▶", "Derecha", KeyEvent.KEYCODE_DPAD_RIGHT, Zone.DPad, row = 1, col = 2, repeats = true),
    RemoteButton("▼", "Abajo", KeyEvent.KEYCODE_DPAD_DOWN, Zone.DPad, row = 2, col = 1, repeats = true),

    RemoteButton("Atrás", "Atrás", KeyEvent.KEYCODE_BACK, Zone.Navigation, row = 0, col = 0),
    RemoteButton("Inicio", "Inicio", KeyEvent.KEYCODE_HOME, Zone.Navigation, row = 0, col = 1),

    RemoteButton("Vol −", "Bajar volumen", KeyEvent.KEYCODE_VOLUME_DOWN, Zone.Volume, row = 0, col = 0, repeats = true),
    RemoteButton("Silencio", "Silencio", KeyEvent.KEYCODE_VOLUME_MUTE, Zone.Volume, row = 0, col = 1),
    RemoteButton("Vol +", "Subir volumen", KeyEvent.KEYCODE_VOLUME_UP, Zone.Volume, row = 0, col = 2, repeats = true),

    RemoteButton("⏯", "Reproducir o pausar", KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, Zone.Media, row = 0, col = 0),
)
