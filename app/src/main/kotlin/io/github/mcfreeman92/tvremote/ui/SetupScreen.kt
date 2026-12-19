package io.github.mcfreeman92.tvremote.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mcfreeman92.tvremote.R
import io.github.mcfreeman92.tvremote.UiState

private val IPV4 = Regex("""^(25[0-5]|2[0-4]\d|1?\d?\d)(\.(25[0-5]|2[0-4]\d|1?\d?\d)){3}$""")

/** First run: a short guide, the TVs found on the network and a manual address as the fallback. */
@Composable
fun SetupScreen(state: UiState.Setup, onPair: (host: String, name: String?) -> Unit, onSearchAgain: () -> Unit) {
    var manualHost by rememberSaveable { mutableStateOf("") }
    val manualValid = IPV4.matches(manualHost.trim())

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(stringResource(R.string.setup_title), color = Palette.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Step(1, stringResource(R.string.setup_step1))
        Step(2, stringResource(R.string.setup_step2))
        Step(3, stringResource(R.string.setup_step3))
        Step(4, stringResource(R.string.setup_step4))

        Text(stringResource(R.string.setup_found), color = Palette.TextDim, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp))
        if (state.found.isEmpty()) {
            Text(
                stringResource(if (state.searching) R.string.setup_none_yet else R.string.setup_none_found),
                color = Palette.TextDim,
                fontSize = 15.sp,
            )
        }
        state.found.forEach { tv ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .background(Palette.Surface, RoundedCornerShape(16.dp))
                    .border(1.dp, Palette.Outline, RoundedCornerShape(16.dp))
                    .clickable { onPair(tv.host, tv.name) }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(tv.name, color = Palette.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(tv.host, color = Palette.TextDim, fontSize = 14.sp)
                }
                Text(stringResource(R.string.action_pair), color = Palette.Accent, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        if (!state.searching) TextButton(onClick = onSearchAgain) { Text(stringResource(R.string.action_search_again)) }

        Text(stringResource(R.string.setup_manual), color = Palette.TextDim, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp))
        OutlinedTextField(
            value = manualHost,
            onValueChange = { manualHost = it.filter { c -> c.isDigit() || c == '.' }.take(15) },
            label = { Text(stringResource(R.string.setup_ip_label)) },
            placeholder = { Text("192.168.x.x") },
            singleLine = true,
            isError = manualHost.isNotEmpty() && !manualValid,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(),
        )
        Button(onClick = { onPair(manualHost.trim(), null) }, enabled = manualValid, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text(stringResource(R.string.action_pair_ip))
        }
        Spacer(Modifier.size(8.dp))
    }
}

@Composable
internal fun Step(number: Int, text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Text("$number", color = Palette.Accent, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 12.dp))
        Text(text, color = Palette.Text, fontSize = 16.sp)
    }
}

/** The step after choosing a TV: type the code the TV shows. */
@Composable
fun PairingScreen(state: UiState.Pairing, onSubmit: (String) -> Unit, onCancel: () -> Unit) {
    var code by rememberSaveable { mutableStateOf("") }
    val awaiting = state.phase == UiState.Pairing.Phase.AwaitingCode

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.pairing_title), color = Palette.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        when (state.phase) {
            UiState.Pairing.Phase.Starting -> Text(stringResource(R.string.pairing_starting), color = Palette.TextDim, fontSize = 16.sp)
            UiState.Pairing.Phase.AwaitingCode -> Text(stringResource(R.string.pairing_look_at_tv), color = Palette.Text, fontSize = 18.sp)
            UiState.Pairing.Phase.Verifying -> Text(stringResource(R.string.pairing_verifying), color = Palette.TextDim, fontSize = 16.sp)
        }
        OutlinedTextField(
            value = code,
            onValueChange = { code = it.filter { c -> c.isDigit() || c.lowercaseChar() in 'a'..'f' }.uppercase().take(6) },
            label = { Text(stringResource(R.string.pairing_code_label)) },
            singleLine = true,
            enabled = awaiting,
            isError = state.problem != null,
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 28.sp, letterSpacing = 6.sp),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, keyboardType = KeyboardType.Ascii),
            modifier = Modifier.fillMaxWidth(),
        )
        Button(onClick = { onSubmit(code) }, enabled = awaiting && code.length == 6, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Text(stringResource(R.string.action_confirm))
        }
        TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.action_cancel)) }
    }
}
