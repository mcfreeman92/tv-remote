package io.github.mcfreeman92.tvremote.ui

import androidx.compose.foundation.background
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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mcfreeman92.tvremote.R
import io.github.mcfreeman92.tvremote.RemoteController
import io.github.mcfreeman92.tvremote.UiState

@Composable
fun RemoteApp(controller: RemoteController) {
    val state by controller.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().background(Palette.Background).safeDrawingPadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
        StatusLine(state)
        Spacer(Modifier.size(12.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (val s = state) {
                is UiState.Setup -> SetupScreen(s, onPair = controller::pair, onSearchAgain = controller::searchAgain)
                is UiState.Pairing -> PairingScreen(s, onSubmit = controller::submitCode, onCancel = controller::searchAgain)
                is UiState.Connecting, is UiState.Disconnected, is UiState.Connected ->
                    RemoteScreen(enabled = s is UiState.Connected, onKey = controller::press, onForget = controller::forget)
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
        is UiState.Connecting -> Palette.Warn to stringResource(R.string.status_connecting, state.tv)
        is UiState.Connected -> Palette.Good to stringResource(R.string.status_connected, state.tv)
        is UiState.Disconnected -> Palette.Bad to stringResource(R.string.status_disconnected, state.tv)
    }
    val problem = when (state) {
        is UiState.Setup -> state.problem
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
        if (problem != null) {
            Text(problemText(problem), color = if (state is UiState.Disconnected) Palette.Bad else Palette.Warn, fontSize = 15.sp, modifier = Modifier.padding(start = 22.dp, top = 2.dp))
        }
    }
}

@Composable
internal fun problemText(problem: io.github.mcfreeman92.tvremote.Problem): String = stringResource(
    when (problem) {
        io.github.mcfreeman92.tvremote.Problem.CannotReach -> R.string.problem_cannot_reach
        io.github.mcfreeman92.tvremote.Problem.NoAnswer -> R.string.problem_no_answer
        io.github.mcfreeman92.tvremote.Problem.LinkClosed -> R.string.problem_link_closed
        io.github.mcfreeman92.tvremote.Problem.NotPaired -> R.string.problem_not_paired
        io.github.mcfreeman92.tvremote.Problem.CertificateChanged -> R.string.problem_certificate_changed
        io.github.mcfreeman92.tvremote.Problem.WrongCode -> R.string.problem_wrong_code
        io.github.mcfreeman92.tvremote.Problem.Unexpected -> R.string.problem_unexpected
        io.github.mcfreeman92.tvremote.Problem.NoMdns -> R.string.problem_no_mdns
    },
)
