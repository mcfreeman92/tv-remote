package io.github.mcfreeman92.tvremote.ui

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mcfreeman92.tvremote.R
import io.github.mcfreeman92.tvremote.REMOTE_BUTTONS
import io.github.mcfreeman92.tvremote.RemoteButton
import io.github.mcfreeman92.tvremote.Zone
import io.github.mcfreeman92.tvremote.protocol.KeyRepeater

/** The remote: big buttons that fill the screen, grouped so the thumb reaches them. Disabled unless really connected. */
@Composable
fun RemoteScreen(enabled: Boolean, onKey: (Int) -> Unit, onForget: () -> Unit) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.weight(0.34f).fillMaxWidth()) { ZoneGrid(Zone.Navigation, enabled, onKey) }
        Box(Modifier.weight(1.0f).fillMaxWidth()) { ZoneGrid(Zone.DPad, enabled, onKey) }
        Box(Modifier.weight(0.34f).fillMaxWidth()) { ZoneGrid(Zone.Volume, enabled, onKey) }
        Box(Modifier.weight(0.34f).fillMaxWidth()) { ZoneGrid(Zone.Media, enabled, onKey) }
        TextButton(onClick = onForget, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text(stringResource(R.string.action_forget), color = Palette.TextDim, fontSize = 14.sp)
        }
    }
}

/** Lays out the buttons of one zone by their row and column. */
@Composable
private fun ZoneGrid(zone: Zone, enabled: Boolean, onKey: (Int) -> Unit) {
    val buttons = REMOTE_BUTTONS.filter { it.zone == zone }
    if (buttons.isEmpty()) return
    val rows = buttons.groupBy { it.row }.toSortedMap()
    val columns = buttons.maxOf { it.col } + 1
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for ((_, inRow) in rows) {
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (col in 0 until columns) {
                    val button = inRow.firstOrNull { it.col == col }
                    if (button != null) {
                        PadButton(button, enabled, onKey, Modifier.weight(1f).fillMaxHeight())
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun PadButton(button: RemoteButton, enabled: Boolean, onKey: (Int) -> Unit, modifier: Modifier) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val repeater = remember { KeyRepeater(scope) { onKey(it) } }
    var pressed by remember { mutableStateOf(false) }
    Box(
        modifier
            .alpha(if (enabled) 1f else 0.35f)
            .background(if (pressed) Palette.SurfacePressed else Palette.Surface, RoundedCornerShape(20.dp))
            .border(1.dp, if (pressed) Palette.Accent else Palette.Outline, RoundedCornerShape(20.dp))
            .semantics { contentDescription = button.description }
            .pointerInput(enabled, button) {
                detectTapGestures(
                    onPress = {
                        if (!enabled) return@detectTapGestures
                        pressed = true
                        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        repeater.press(button.keyCode, button.repeats)
                        try {
                            tryAwaitRelease()
                        } finally {
                            repeater.release()
                            pressed = false
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(button.label, color = Palette.Text, fontSize = if (button.label.length > 2) 18.sp else 28.sp, fontWeight = FontWeight.SemiBold)
    }
}
