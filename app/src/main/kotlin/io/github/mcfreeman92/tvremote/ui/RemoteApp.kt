package io.github.mcfreeman92.tvremote.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mcfreeman92.tvremote.Problem
import io.github.mcfreeman92.tvremote.R
import io.github.mcfreeman92.tvremote.RemoteViewModel
import io.github.mcfreeman92.tvremote.Transport
import io.github.mcfreeman92.tvremote.UiState

/** Which full-screen page is open over the remote. */
enum class Screen { Remote, Text, Numbers }

@Composable
fun RemoteApp(viewModel: RemoteViewModel) {
    val transport by viewModel.transport.collectAsStateWithLifecycle()
    val wifiState by viewModel.wifi.state.collectAsStateWithLifecycle()
    val bluetoothState by viewModel.bluetooth.state.collectAsStateWithLifecycle()
    val state = if (transport == Transport.WIFI) wifiState else bluetoothState
    val wifi = viewModel.wifi
    val wifiCanType by wifi.canType.collectAsStateWithLifecycle()
    val bluetoothCanType by viewModel.bluetooth.canType.collectAsStateWithLifecycle()
    var screen by rememberSaveable { mutableStateOf(Screen.Remote) }
    val onRemote = state is UiState.Connecting || state is UiState.Disconnected || state is UiState.Connected
    LaunchedEffect(onRemote) { if (!onRemote) screen = Screen.Remote } // typing pages only make sense over a chosen TV

    Column(Modifier.fillMaxSize().background(Palette.Background).safeDrawingPadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
        StatusLine(state)
        Spacer(Modifier.size(8.dp))
        TransportSelector(transport, onChoose = viewModel::choose)
        Spacer(Modifier.size(12.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (val s = state) {
                is UiState.Setup -> SetupScreen(s, onPair = wifi::pair, onSearchAgain = wifi::searchAgain)
                is UiState.Pairing -> PairingScreen(s, onSubmit = wifi::submitCode, onCancel = wifi::searchAgain)
                is UiState.BtSetup -> BluetoothSetupScreen(s, onChoose = viewModel.bluetooth::choose, onRefresh = viewModel.bluetooth::refresh)
                is UiState.Connecting, is UiState.Disconnected, is UiState.Connected ->
                    if (screen == Screen.Remote) {
                        RemoteScreen(
                            enabled = s is UiState.Connected,
                            forgetText = stringResource(if (transport == Transport.WIFI) R.string.action_forget else R.string.action_forget_bt),
                            onKey = viewModel::press,
                            onForget = viewModel::forget,
                            onText = { screen = Screen.Text },
                            onNumbers = { screen = Screen.Numbers },
                        )
                    } else {
                        TypingScreen(
                            numeric = screen == Screen.Numbers,
                            connected = s is UiState.Connected,
                            canType = if (transport == Transport.WIFI) wifiCanType else bluetoothCanType,
                            bluetooth = transport == Transport.BLUETOOTH,
                            onEdit = viewModel::edit,
                            onKey = viewModel::press,
                            onEnter = viewModel::enter,
                            onBack = { screen = Screen.Remote },
                        )
                    }
            }
        }
    }
}

/** Wi‑Fi or Bluetooth: how this phone reaches the TV. */
@Composable
private fun TransportSelector(selected: Transport, onChoose: (Transport) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((transport, label) in listOf(Transport.WIFI to R.string.transport_wifi, Transport.BLUETOOTH to R.string.transport_bluetooth)) {
            val on = transport == selected
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .background(if (on) Palette.SurfacePressed else Palette.Surface, RoundedCornerShape(14.dp))
                    .border(1.dp, if (on) Palette.Accent else Palette.Outline, RoundedCornerShape(14.dp))
                    .clickable { onChoose(transport) },
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(label), color = if (on) Palette.Text else Palette.TextDim, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** One line that always says the truth about the link. */
@Composable
private fun StatusLine(state: UiState) {
    val (color, text) = when (state) {
        is UiState.Setup -> when {
            state.searching -> Palette.Accent to stringResource(R.string.status_searching)
            else -> Palette.Warn to stringResource(R.string.status_unpaired)
        }
        is UiState.Pairing -> Palette.Accent to stringResource(R.string.status_pairing, state.tv)
        is UiState.BtSetup -> Palette.Warn to stringResource(R.string.status_bt_choose)
        is UiState.Connecting -> Palette.Warn to stringResource(R.string.status_connecting, state.tv)
        is UiState.Connected -> Palette.Good to stringResource(R.string.status_connected, state.tv)
        is UiState.Disconnected -> Palette.Bad to stringResource(R.string.status_disconnected, state.tv)
    }
    val problem = when (state) {
        is UiState.Setup -> state.problem
        is UiState.BtSetup -> state.problem
        is UiState.Pairing -> state.problem
        is UiState.Disconnected -> state.problem
        else -> null
    }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp).background(color, CircleShape))
            Spacer(Modifier.width(10.dp))
            Text(text, color = Palette.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
        val link = when (state) {
            is UiState.Connecting -> state.link
            is UiState.Disconnected -> state.link
            else -> null
        }
        if (link != null) {
            val heard = link.heard.joinToString(", ")
            Text(
                when {
                    !link.secure -> stringResource(R.string.progress_opening)
                    heard.isEmpty() -> stringResource(R.string.progress_waiting_tv)
                    else -> stringResource(R.string.progress_heard, heard)
                },
                color = Palette.TextDim, fontSize = 13.sp, modifier = Modifier.padding(start = 22.dp, top = 2.dp),
            )
        }
        if (problem != null) {
            Text(problemText(problem), color = if (state is UiState.Disconnected) Palette.Bad else Palette.Warn, fontSize = 15.sp, modifier = Modifier.padding(start = 22.dp, top = 2.dp))
        }
    }
}

@Composable
internal fun problemText(problem: Problem): String = stringResource(
    when (problem) {
        Problem.CannotReach -> R.string.problem_cannot_reach
        Problem.NoAnswer -> R.string.problem_no_answer
        Problem.LinkClosed -> R.string.problem_link_closed
        Problem.NotPaired -> R.string.problem_not_paired
        Problem.CertificateChanged -> R.string.problem_certificate_changed
        Problem.WrongCode -> R.string.problem_wrong_code
        Problem.Unexpected -> R.string.problem_unexpected
        Problem.NoMdns -> R.string.problem_no_mdns
        Problem.BtUnsupported -> R.string.problem_bt_unsupported
        Problem.BtOff -> R.string.problem_bt_off
        Problem.BtNoPermission -> R.string.problem_bt_no_permission
        Problem.BtBusy -> R.string.problem_bt_busy
        Problem.BtNoLink -> R.string.problem_bt_no_link
        Problem.BtRejected -> R.string.problem_bt_rejected
    },
)
