package io.github.mcfreeman92.tvremote.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mcfreeman92.tvremote.LaunchResult
import io.github.mcfreeman92.tvremote.R
import io.github.mcfreeman92.tvremote.REMOTE_BUTTONS
import io.github.mcfreeman92.tvremote.Slot
import io.github.mcfreeman92.tvremote.TvLinks
import kotlinx.coroutines.delay
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * The remote cannot change the TV's clock, so this shows the phone's (ticking) date and time to copy into the TV's own
 * Settings, offers to open those Settings on the TV, and has a small remote to move around them without leaving.
 */
@Composable
fun DateTimeScreen(enabled: Boolean, onKey: (Int) -> Unit, onOpen: (link: String) -> LaunchResult, onBack: () -> Unit) {
    BackHandler(onBack = onBack)

    var now by remember { mutableStateOf(ZonedDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = ZonedDateTime.now()
            delay(1000 - System.currentTimeMillis() % 1000) // tick on the second
        }
    }
    val locale = Locale.getDefault()
    val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale).format(now)
    val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.MEDIUM).withLocale(locale).format(now)
    var result by remember { mutableStateOf<LaunchResult?>(null) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        TextButton(onClick = onBack) { Text(stringResource(R.string.action_back_to_remote), color = Palette.TextDim, fontSize = 14.sp) }
        Text(stringResource(R.string.clock_title), color = Palette.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.clock_intro), color = Palette.TextDim, fontSize = 15.sp)

        Column(
            Modifier
                .fillMaxWidth()
                .background(Palette.Surface, RoundedCornerShape(16.dp))
                .border(1.dp, Palette.Outline, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(stringResource(R.string.clock_phone), color = Palette.TextDim, fontSize = 13.sp)
            Text(time, color = Palette.Text, fontSize = 40.sp, fontWeight = FontWeight.Bold)
            Text(date, color = Palette.Text, fontSize = 18.sp)
            Text(stringResource(R.string.clock_zone, now.zone.id, now.offset.id), color = Palette.TextDim, fontSize = 14.sp)
        }

        Button(
            onClick = { result = onOpen(TvLinks.DATE_SETTINGS) },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) { Text(stringResource(R.string.action_open_date_settings)) }
        OutlinedButton(
            onClick = { result = onOpen(TvLinks.SETTINGS) },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text(stringResource(R.string.action_open_settings)) }
        result?.let {
            Text(
                stringResource(
                    when (it) {
                        LaunchResult.Sent -> R.string.launch_sent
                        LaunchResult.NotConnected -> R.string.launch_not_connected
                        LaunchResult.TvRefusesLinks -> R.string.launch_refused
                        LaunchResult.NeedsWifi -> R.string.launch_needs_wifi
                    },
                ),
                color = if (it == LaunchResult.Sent) Palette.TextDim else Palette.Warn,
                fontSize = 14.sp,
            )
        }

        Text(stringResource(R.string.clock_mini_remote), color = Palette.TextDim, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
        MiniRemote(enabled, onKey)

        Step(1, stringResource(R.string.clock_step1))
        Step(2, stringResource(R.string.clock_step2))
        Step(3, stringResource(R.string.clock_step3))
        Step(4, stringResource(R.string.clock_step4))
    }
}

/** The keys needed to walk through the TV's settings, in one row. */
@Composable
private fun MiniRemote(enabled: Boolean, onKey: (Int) -> Unit) {
    val buttons = remember { REMOTE_BUTTONS.associateBy { it.slot } }
    Row(Modifier.fillMaxWidth().height(52.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (slot in listOf(Slot.Left, Slot.Up, Slot.Down, Slot.Right, Slot.Center, Slot.Back)) {
            val button = buttons[slot] ?: continue
            KeyBox(button, enabled, onKey, RoundedCornerShape(14.dp), Modifier.weight(if (slot == Slot.Back) 1.6f else 1f).fillMaxHeight()) {
                Text(button.label, color = Palette.Text, fontSize = if (button.label.length > 2) 14.sp else 20.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
