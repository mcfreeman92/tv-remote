package io.github.mcfreeman92.tvremote.ui

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import io.github.mcfreeman92.tvremote.R
import io.github.mcfreeman92.tvremote.REMOTE_BUTTONS
import io.github.mcfreeman92.tvremote.RemoteButton
import io.github.mcfreeman92.tvremote.Slot
import io.github.mcfreeman92.tvremote.protocol.KeyRepeater
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** The remote, laid out like a conventional one. Everything looks off, and ignores touches, unless really connected. */
@Composable
fun RemoteScreen(enabled: Boolean, forgetText: String, onKey: (Int) -> Unit, onForget: () -> Unit, onText: () -> Unit, onNumbers: () -> Unit) {
    val buttons = remember { REMOTE_BUTTONS.associateBy { it.slot } }
    fun button(slot: Slot) = buttons.getValue(slot)

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth().height(56.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val power = button(Slot.Power)
            KeyBox(power, enabled, onKey, CircleShape, Modifier.size(56.dp)) { IconOnly(power, 26.dp, Palette.Bad) }
            for (slot in listOf(Slot.Back, Slot.Home)) {
                val b = button(slot)
                KeyBox(b, enabled, onKey, RoundedCornerShape(28.dp), Modifier.weight(1f).fillMaxHeight()) { IconAndLabel(b) }
            }
        }

        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val side: Dp = minOf(maxWidth, maxHeight, 300.dp)
            DpadRing(buttons, enabled, onKey, Modifier.size(side))
        }

        Row(Modifier.fillMaxWidth().height(48.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TypingEntry("Aa", stringResource(R.string.action_text), enabled, onText, Modifier.weight(1f))
            TypingEntry("123", stringResource(R.string.action_numbers), enabled, onNumbers, Modifier.weight(1f))
        }

        Row(Modifier.fillMaxWidth().height(176.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            VolumeRocker(button(Slot.VolumeUp), button(Slot.VolumeDown), enabled, onKey, Modifier.width(76.dp).fillMaxHeight())
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    for ((slot, weight) in listOf(Slot.Previous to 1f, Slot.PlayPause to 1.35f, Slot.Next to 1f)) {
                        val b = button(slot)
                        KeyBox(b, enabled, onKey, CircleShape, Modifier.weight(weight).aspectRatio(1f)) { IconOnly(b, if (slot == Slot.PlayPause) 34.dp else 26.dp) }
                    }
                }
                val mute = button(Slot.Mute)
                KeyBox(mute, enabled, onKey, RoundedCornerShape(24.dp), Modifier.fillMaxWidth().height(48.dp)) { IconAndLabel(mute) }
            }
        }

        TextButton(onClick = onForget, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text(forgetText, color = Palette.TextDim, fontSize = 14.sp)
        }
    }
}

/** Opens the typing page: a text symbol and a name. Looks off, and does nothing, unless really connected. */
@Composable
private fun TypingEntry(symbol: String, label: String, enabled: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val shape = RoundedCornerShape(24.dp)
    Row(
        modifier
            .alpha(if (enabled) 1f else 0.35f)
            .clip(shape)
            .background(Palette.Surface)
            .border(1.dp, Palette.Outline, shape)
            .clickable(enabled = enabled, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(symbol, color = Palette.Accent, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(10.dp))
        Text(label, color = Palette.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

// ---- Round buttons and pills ------------------------------------------------------------------------------

/**
 * A button that presses [button]'s key when touched and, if it repeats, keeps pressing while held. [content] draws
 * its inside; [bordered] false lets a parent (the volume rocker) draw the outline instead.
 */
@Composable
private fun KeyBox(
    button: RemoteButton,
    enabled: Boolean,
    onKey: (Int) -> Unit,
    shape: Shape,
    modifier: Modifier,
    bordered: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val repeater = remember { KeyRepeater(scope) { onKey(it) } }
    var pressed by remember { mutableStateOf(false) }
    Box(
        modifier
            .alpha(if (enabled) 1f else 0.35f)
            .clip(shape)
            .background(if (pressed) Palette.SurfacePressed else Palette.Surface)
            .then(if (bordered) Modifier.border(1.dp, if (pressed) Palette.Accent else Palette.Outline, shape) else Modifier)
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
        content = content,
    )
}

@Composable
private fun IconOnly(button: RemoteButton, size: Dp, tint: Color = Palette.Text) {
    button.icon?.let { Icon(painterResource(it), contentDescription = null, tint = tint, modifier = Modifier.size(size)) }
}

@Composable
private fun IconAndLabel(button: RemoteButton) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        IconOnly(button, 24.dp)
        Text(button.label, color = Palette.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

// ---- Volume rocker --------------------------------------------------------------------------------------------

/** A vertical pill with + on top and − below, like the rocker of a real remote. */
@Composable
private fun VolumeRocker(up: RemoteButton, down: RemoteButton, enabled: Boolean, onKey: (Int) -> Unit, modifier: Modifier) {
    val shape = RoundedCornerShape(38.dp)
    Column(modifier.clip(shape).border(1.dp, Palette.Outline, shape)) {
        KeyBox(up, enabled, onKey, RoundedCornerShape(0.dp), Modifier.weight(1f).fillMaxWidth(), bordered = false) { IconOnly(up, 30.dp) }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.Outline))
        KeyBox(down, enabled, onKey, RoundedCornerShape(0.dp), Modifier.weight(1f).fillMaxWidth(), bordered = false) { IconOnly(down, 30.dp) }
    }
}

// ---- D-pad ring -----------------------------------------------------------------------------------------------

private const val CENTER_RATIO = 0.36f // the OK disc, as a fraction of the ring's radius

/** Which part of a ring of [size] a touch at [at] hits: the OK disc in the middle or one of four quarters. */
private fun slotAt(at: Offset, size: Size): Slot? {
    val radius = minOf(size.width, size.height) / 2f
    val dx = at.x - size.width / 2f
    val dy = at.y - size.height / 2f
    val distance = hypot(dx, dy)
    if (distance > radius) return null
    if (distance <= radius * CENTER_RATIO) return Slot.Center
    val degrees = Math.toDegrees(atan2(dy, dx).toDouble()) // 0 = right, 90 = down
    return when {
        degrees >= -135 && degrees < -45 -> Slot.Up
        degrees >= -45 && degrees < 45 -> Slot.Right
        degrees >= 45 && degrees < 135 -> Slot.Down
        else -> Slot.Left
    }
}

/** The four arrows and the OK disc as one round control. Touches are mapped to a quarter by angle. */
@Composable
private fun DpadRing(buttons: Map<Slot, RemoteButton>, enabled: Boolean, onKey: (Int) -> Unit, modifier: Modifier) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val repeater = remember { KeyRepeater(scope) { onKey(it) } }
    var pressed by remember { mutableStateOf<Slot?>(null) }

    Box(modifier.alpha(if (enabled) 1f else 0.35f), contentAlignment = Alignment.Center) {
        Canvas(
            Modifier
                .fillMaxSize()
                .semantics { contentDescription = "Cruceta: arriba, abajo, izquierda, derecha y OK" }
                .pointerInput(enabled, buttons) {
                    detectTapGestures(
                        onPress = { at ->
                            if (!enabled) return@detectTapGestures
                            val slot = slotAt(at, Size(size.width.toFloat(), size.height.toFloat())) ?: return@detectTapGestures
                            val button = buttons[slot] ?: return@detectTapGestures
                            pressed = slot
                            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            repeater.press(button.keyCode, button.repeats)
                            try {
                                tryAwaitRelease()
                            } finally {
                                repeater.release()
                                pressed = null
                            }
                        },
                    )
                },
        ) { drawRing(pressed) }
        Text("OK", color = Palette.Text, fontSize = 28.sp, fontWeight = FontWeight.Bold)
    }
}

private fun DrawScope.drawRing(pressed: Slot?) {
    val radius = minOf(size.width, size.height) / 2f
    val center = Offset(size.width / 2f, size.height / 2f)
    val inner = radius * CENTER_RATIO
    val line = 2.dp.toPx()

    drawCircle(Palette.Surface, radius, center)
    // The pressed quarter, lit.
    val start = when (pressed) {
        Slot.Up -> -135f
        Slot.Right -> -45f
        Slot.Down -> 45f
        Slot.Left -> 135f
        else -> null
    }
    if (start != null) {
        val quarter = Path().apply {
            arcTo(Rect(center, radius), start, 90f, true)
            arcTo(Rect(center, inner), start + 90f, -90f, false)
            close()
        }
        drawPath(quarter, Palette.SurfacePressed)
    }
    drawCircle(Palette.Outline, radius - line / 2, center, style = Stroke(line))
    // The two diagonals that split the ring in four.
    for (angle in listOf(-135.0, -45.0, 45.0, 135.0)) {
        val rad = Math.toRadians(angle)
        val dir = Offset(cos(rad).toFloat(), sin(rad).toFloat())
        drawLine(Palette.Outline, center + dir * inner, center + dir * (radius - line), line)
    }
    // Arrows (chevrons) at 70 % of the radius.
    val reach = radius * 0.70f
    val arm = radius * 0.11f
    for ((slot, angle) in listOf(Slot.Up to -90.0, Slot.Right to 0.0, Slot.Down to 90.0, Slot.Left to 180.0)) {
        val rad = Math.toRadians(angle)
        val dir = Offset(cos(rad).toFloat(), sin(rad).toFloat())
        val side = Offset(-dir.y, dir.x)
        val tip = center + dir * (reach + arm)
        val chevron = Path().apply {
            moveTo(tip.x - dir.x * arm * 1.6f + side.x * arm * 1.6f, tip.y - dir.y * arm * 1.6f + side.y * arm * 1.6f)
            lineTo(tip.x, tip.y)
            lineTo(tip.x - dir.x * arm * 1.6f - side.x * arm * 1.6f, tip.y - dir.y * arm * 1.6f - side.y * arm * 1.6f)
        }
        drawPath(chevron, Palette.Text, style = Stroke(5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    // OK disc.
    drawCircle(Palette.Background, inner + 5.dp.toPx(), center)
    drawCircle(if (pressed == Slot.Center) Palette.Accent.copy(alpha = 0.35f) else Palette.SurfacePressed, inner, center)
    drawCircle(Palette.Accent, inner, center, style = Stroke(2.dp.toPx()))
}
