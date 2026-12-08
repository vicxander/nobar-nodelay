package com.victordaud.nobarnodelay.player

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.ContentFrame
import com.victordaud.nobarnodelay.R
import org.koin.compose.viewmodel.koinViewModel

/** Gets the ViewModel and collects its state. [PlayerScreen] below only draws what it's given. */
@Composable
fun PlayerRoute(modifier: Modifier = Modifier, viewModel: PlayerViewModel = koinViewModel()) {
    // `by` is property delegation: uiState reads the State's .value. collectAsStateWithLifecycle
    // stops collecting while the app is in the background.
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val player by viewModel.player.collectAsStateWithLifecycle()
    PlayerScreen(
        uiState = uiState,
        player = player,
        onEvent = viewModel::onEvent, // A function reference, like Java's viewModel::onEvent.
        modifier = modifier
    )
}

/**
 * Stateless: it renders [uiState] and reports taps through [onEvent], so previews need no ViewModel.
 *
 * Opts in to [UnstableApi] for [ContentFrame], Media3's Compose video surface (still marked unstable).
 */
@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    uiState: PlayerUiState,
    player: Player?,
    onEvent: (PlayerEvent) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxSize().background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        // ContentFrame draws the video surface, keeps the video's aspect ratio, and shows a
        // black shutter until the first frame is rendered.
        if (player != null) {
            ContentFrame(player = player, modifier = Modifier.fillMaxSize())
        }

        when (uiState) {
            PlayerUiState.Connecting -> CircularProgressIndicator()

            is PlayerUiState.Connected -> {
                if (uiState.isBuffering) CircularProgressIndicator()
                FilledTonalButton(
                    onClick = { onEvent(PlayerEvent.TogglePlayPause) },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(24.dp)
                ) {
                    Text(stringResource(if (uiState.playWhenReady) R.string.pause else R.string.play))
                }
            }

            is PlayerUiState.Error ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.padding(24.dp)
                ) {
                    Text(text = uiState.message, color = Color.White, textAlign = TextAlign.Center)
                    Button(onClick = { onEvent(PlayerEvent.Retry) }) {
                        Text(stringResource(R.string.retry))
                    }
                }
        }
    }
}

@Preview
@Composable
private fun PlayerScreenConnectingPreview() {
    PlayerScreen(uiState = PlayerUiState.Connecting, player = null, onEvent = {})
}

@Preview
@Composable
private fun PlayerScreenErrorPreview() {
    PlayerScreen(
        uiState = PlayerUiState.Error("ERROR_CODE_IO_NETWORK_CONNECTION_FAILED: Unable to connect"),
        player = null,
        onEvent = {}
    )
}
