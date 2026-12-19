package io.github.mcfreeman92.tvremote.ui

import android.bluetooth.BluetoothAdapter
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mcfreeman92.tvremote.Problem
import io.github.mcfreeman92.tvremote.R
import io.github.mcfreeman92.tvremote.UiState
import io.github.mcfreeman92.tvremote.bt.BluetoothAccess

/**
 * Bluetooth, before a TV is chosen: what is missing (permission, Bluetooth off), and the phone's paired devices to
 * pick the TV from. Pairing itself is done by Android (its Bluetooth settings), not here.
 */
@Composable
fun BluetoothSetupScreen(state: UiState.BtSetup, onChoose: (address: String) -> Unit, onRefresh: () -> Unit) {
    val context = LocalContext.current
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onRefresh() }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(stringResource(R.string.bt_title), color = Palette.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold)

        when (state.problem) {
            Problem.BtNoPermission -> {
                Text(stringResource(R.string.bt_permission_why), color = Palette.Text, fontSize = 16.sp)
                Button(
                    onClick = { BluetoothAccess.permission()?.let(askPermission::launch) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) { Text(stringResource(R.string.action_bt_permission)) }
            }
            Problem.BtOff -> Button(
                onClick = { open(context, Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) { Text(stringResource(R.string.action_bt_enable)) }
            Problem.BtUnsupported, Problem.BtBusy -> TextButton(onClick = onRefresh, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.action_retry))
            }
            else -> Guide(context, state, onChoose, onRefresh)
        }
    }
}

@Composable
private fun Guide(context: Context, state: UiState.BtSetup, onChoose: (String) -> Unit, onRefresh: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(stringResource(R.string.bt_how), color = Palette.TextDim, fontSize = 15.sp)
        Step(1, stringResource(R.string.bt_step1))
        Step(2, stringResource(R.string.bt_step2))
        Step(3, stringResource(R.string.bt_step3))

        OutlinedButton(
            onClick = { open(context, Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) { Text(stringResource(R.string.action_bt_settings)) }

        Text(stringResource(R.string.bt_paired), color = Palette.TextDim, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp))
        if (state.devices.isEmpty()) {
            Text(stringResource(R.string.bt_none), color = Palette.TextDim, fontSize = 15.sp)
        }
        state.devices.forEach { device ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .background(Palette.Surface, RoundedCornerShape(16.dp))
                    .border(1.dp, Palette.Outline, RoundedCornerShape(16.dp))
                    .clickable { onChoose(device.address) }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(device.name, color = Palette.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(device.address, color = Palette.TextDim, fontSize = 14.sp)
                }
                Text(stringResource(R.string.action_connect), color = Palette.Accent, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        TextButton(onClick = onRefresh) { Text(stringResource(R.string.action_refresh_list)) }
    }
}

private fun open(context: Context, intent: Intent) {
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        // This phone has no screen for it: the status line keeps saying what is missing.
    }
}
