package io.github.mcfreeman92.tvremote.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.remember
import io.github.mcfreeman92.tvremote.R
import io.github.mcfreeman92.tvremote.protocol.HidReports

/**
 * Typing on the phone's own keyboard while it is mirrored on the TV. [numeric] gives a number pad only; otherwise the
 * normal keyboard (letters, with the usual switch to numbers and symbols). What is typed is shown in a label and sent
 * to the TV at the same time, one change at a time. The field only works while the TV can really receive it.
 */
@Composable
fun TypingScreen(
    numeric: Boolean,
    connected: Boolean,
    canType: Boolean,
    bluetooth: Boolean,
    onEdit: (old: String, new: String, numeric: Boolean) -> Unit,
    onKey: (Int) -> Unit,
    onEnter: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    var text by rememberSaveable { mutableStateOf("") }
    val active = connected && canType
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    fun change(new: String) {
        val cleaned = if (numeric) new.filter { it in '0'..'9' } else new.replace("\n", "")
        if (cleaned == text) return
        onEdit(text, cleaned, numeric)
        text = cleaned
    }

    // Open the keyboard as soon as typing can reach the TV.
    LaunchedEffect(active) {
        if (active) {
            focus.requestFocus()
            keyboard?.show()
        }
    }

    val skipped = if (bluetooth && !numeric) text.filterNot(HidReports::canType).toSet().joinToString(" ") else ""

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        TextButton(onClick = onBack) { Text(stringResource(R.string.action_back_to_remote), color = Palette.TextDim, fontSize = 14.sp) }
        Text(
            stringResource(if (numeric) R.string.typing_title_numbers else R.string.typing_title_text),
            color = Palette.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold,
        )
        Text(
            stringResource(
                when {
                    !connected -> R.string.typing_hint_offline
                    !canType -> R.string.typing_hint_wifi_no_field
                    numeric -> R.string.typing_hint_numbers
                    bluetooth -> R.string.typing_hint_bluetooth
                    else -> R.string.typing_hint_ready
                },
            ),
            color = if (active) Palette.TextDim else Palette.Warn,
            fontSize = 15.sp,
        )

        // The label: what has been typed, as it is on the TV.
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 88.dp)
                .background(Palette.Surface, RoundedCornerShape(16.dp))
                .border(1.dp, Palette.Outline, RoundedCornerShape(16.dp))
                .padding(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.typing_sent_label), color = Palette.TextDim, fontSize = 13.sp)
                if (text.isEmpty()) {
                    Text(stringResource(R.string.typing_empty), color = Palette.TextDim, fontSize = 18.sp)
                } else {
                    Text(text, color = Palette.Text, fontSize = if (numeric) 36.sp else 24.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        if (skipped.isNotEmpty()) Text(stringResource(R.string.typing_skipped, skipped), color = Palette.Warn, fontSize = 14.sp)

        OutlinedTextField(
            value = text,
            onValueChange = ::change,
            enabled = active,
            label = { Text(stringResource(if (numeric) R.string.typing_field_numbers else R.string.typing_field_text)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text,
                imeAction = ImeAction.Send,
            ),
            keyboardActions = KeyboardActions(onSend = { onEnter() }),
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
        )

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                // Deletes a character of the label, or (when it is empty) one that was already on the TV.
                onClick = { if (text.isNotEmpty()) change(text.dropLast(1)) else onKey(android.view.KeyEvent.KEYCODE_DEL) },
                enabled = active,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) { Text("⌫", fontSize = 20.sp) }
            OutlinedButton(onClick = onEnter, enabled = active, modifier = Modifier.weight(2f).heightIn(min = 48.dp)) {
                Text("↵  " + stringResource(R.string.action_enter))
            }
            OutlinedButton(onClick = { change("") }, enabled = active && text.isNotEmpty(), modifier = Modifier.weight(2f).heightIn(min = 48.dp)) {
                Text(stringResource(R.string.action_delete_all))
            }
        }
    }
}
