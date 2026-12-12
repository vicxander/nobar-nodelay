package com.victordaud.nobarnodelay.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.victordaud.nobarnodelay.R
import com.victordaud.nobarnodelay.di.streamPresets
import com.victordaud.nobarnodelay.ui.theme.NoBarNoDelayTheme
import com.victordaud.shared.home.HomeEvent
import com.victordaud.shared.home.HomeUiState
import com.victordaud.shared.home.HomeViewModel
import com.victordaud.shared.watch.WatchParams
import org.koin.compose.viewmodel.koinViewModel

/** Connects the ViewModel to the stateless [HomeScreen]. */
@Composable
fun HomeRoute(onJoin: (WatchParams) -> Unit, viewModel: HomeViewModel = koinViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    HomeScreen(state, onEvent = viewModel::onEvent, onJoin = onJoin)
}

@Composable
fun HomeScreen(
    state: HomeUiState,
    onEvent: (HomeEvent) -> Unit,
    onJoin: (WatchParams) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier =
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
        Text(stringResource(R.string.tagline), style = MaterialTheme.typography.bodyMedium)

        OutlinedTextField(
            value = state.name,
            onValueChange = { onEvent(HomeEvent.NameChanged(it)) },
            label = { Text(stringResource(R.string.your_name)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = state.roomCode,
                onValueChange = { onEvent(HomeEvent.RoomCodeChanged(it)) },
                label = { Text(stringResource(R.string.room_code)) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = { onEvent(HomeEvent.NewRoomCode) }) { Text(stringResource(R.string.new_code)) }
        }

        StreamPicker(state, onEvent)

        OutlinedTextField(
            value = state.serverUrl,
            onValueChange = { onEvent(HomeEvent.ServerUrlChanged(it)) },
            label = { Text(stringResource(R.string.room_server)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        val target = state.joinTarget
        Button(onClick = { target?.let(onJoin) }, enabled = target != null, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.join_room))
        }
    }
}

@Composable
private fun StreamPicker(state: HomeUiState, onEvent: (HomeEvent) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.stream), style = MaterialTheme.typography.titleMedium)
        // forEachIndexed: like a Java for-loop with an index, but over any collection.
        state.presets.forEachIndexed { index, preset ->
            Row(
                modifier =
                Modifier
                    .fillMaxWidth()
                    .selectable(selected = index == state.selectedPreset, onClick = {
                        onEvent(HomeEvent.PresetSelected(index))
                    }),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(selected = index == state.selectedPreset, onClick = null)
                Column(Modifier.padding(start = 8.dp)) {
                    Text(preset.label, style = MaterialTheme.typography.bodyLarge)
                    Text(preset.description, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (state.presets.getOrNull(state.selectedPreset)?.source == null) {
            OutlinedTextField(
                value = state.customUrl,
                onValueChange = { onEvent(HomeEvent.CustomUrlChanged(it)) },
                label = { Text(stringResource(R.string.stream_url)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun HomeScreenPreview() {
    NoBarNoDelayTheme {
        HomeScreen(
            HomeUiState(
                name = "Vic",
                roomCode = "K7PQ2M",
                serverUrl = "ws://127.0.0.1:8080/ws",
                presets = streamPresets()
            ),
            onEvent = {},
            onJoin = {}
        )
    }
}
