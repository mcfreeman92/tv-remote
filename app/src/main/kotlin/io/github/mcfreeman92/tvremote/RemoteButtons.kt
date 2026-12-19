package io.github.mcfreeman92.tvremote

import android.view.KeyEvent
import androidx.annotation.DrawableRes

/** Where a button sits on the remote. The screen draws each slot in its own place (the D-pad ring, the volume rocker…). */
enum class Slot { Up, Down, Left, Right, Center, Power, Back, Home, VolumeUp, VolumeDown, Mute, Previous, PlayPause, Next }

/**
 * One button of the remote. [repeats]: holding it keeps pressing the key.
 * [keyCode] is an Android `KeyEvent.KEYCODE_*`, which is also the number the TV expects.
 */
class RemoteButton(
    val slot: Slot,
    val label: String,
    val description: String,
    val keyCode: Int,
    @DrawableRes val icon: Int? = null,
    val repeats: Boolean = false,
)

/**
 * THE list of buttons of the remote: which key each slot of the screen presses. Change a key here and the screen
 * follows (a slot missing from the list is simply not drawn as pressable).
 * Power sends KEYCODE_POWER, the same single key the Google TV app sends: the TV decides whether it turns on or off.
 */
val REMOTE_BUTTONS: List<RemoteButton> = listOf(
    RemoteButton(Slot.Up, "▲", "Arriba", KeyEvent.KEYCODE_DPAD_UP, repeats = true),
    RemoteButton(Slot.Left, "◀", "Izquierda", KeyEvent.KEYCODE_DPAD_LEFT, repeats = true),
    RemoteButton(Slot.Center, "OK", "OK", KeyEvent.KEYCODE_DPAD_CENTER),
    RemoteButton(Slot.Right, "▶", "Derecha", KeyEvent.KEYCODE_DPAD_RIGHT, repeats = true),
    RemoteButton(Slot.Down, "▼", "Abajo", KeyEvent.KEYCODE_DPAD_DOWN, repeats = true),

    RemoteButton(Slot.Power, "Encender / apagar", "Encender o apagar", KeyEvent.KEYCODE_POWER, R.drawable.ic_power),
    RemoteButton(Slot.Back, "Atrás", "Atrás", KeyEvent.KEYCODE_BACK, R.drawable.ic_back),
    RemoteButton(Slot.Home, "Inicio", "Inicio", KeyEvent.KEYCODE_HOME, R.drawable.ic_home),

    RemoteButton(Slot.VolumeUp, "Vol +", "Subir volumen", KeyEvent.KEYCODE_VOLUME_UP, R.drawable.ic_plus, repeats = true),
    RemoteButton(Slot.VolumeDown, "Vol −", "Bajar volumen", KeyEvent.KEYCODE_VOLUME_DOWN, R.drawable.ic_minus, repeats = true),
    RemoteButton(Slot.Mute, "Silencio", "Silencio", KeyEvent.KEYCODE_VOLUME_MUTE, R.drawable.ic_mute),

    RemoteButton(Slot.Previous, "Anterior", "Salto atrás", KeyEvent.KEYCODE_MEDIA_PREVIOUS, R.drawable.ic_skip_previous),
    RemoteButton(Slot.PlayPause, "Play / Pausa", "Reproducir o pausar", KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, R.drawable.ic_play_pause),
    RemoteButton(Slot.Next, "Siguiente", "Salto adelante", KeyEvent.KEYCODE_MEDIA_NEXT, R.drawable.ic_skip_next),
)
