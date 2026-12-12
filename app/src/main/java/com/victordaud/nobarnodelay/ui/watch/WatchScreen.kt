package com.victordaud.nobarnodelay.ui.watch

import android.graphics.Rect
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toAndroidRect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.ContentFrame
import com.victordaud.nobarnodelay.R
import com.victordaud.nobarnodelay.playback.MediaControllerPlayer
import com.victordaud.nobarnodelay.ui.theme.NoBarNoDelayTheme
import com.victordaud.shared.watch.ChatLine
import com.victordaud.shared.watch.MemberUi
import com.victordaud.shared.watch.PlayerUi
import com.victordaud.shared.watch.RoomStatus
import com.victordaud.shared.watch.RoomUi
import com.victordaud.shared.watch.SyncUi
import com.victordaud.shared.watch.WatchEvent
import com.victordaud.shared.watch.WatchParams
import com.victordaud.shared.watch.WatchUiState
import com.victordaud.shared.watch.WatchViewModel
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

private val REACTIONS = listOf("⚽", "🔥", "😂", "😮", "👏", "❤️")

/**
 * Gets the ViewModel (created with the room parameters) and collects its state. The screen
 * below only draws what it is given, so it can be previewed without a player or a server.
 */
@Composable
fun WatchRoute(
    params: WatchParams,
    isInPictureInPicture: Boolean,
    onWatchingChanged: (Boolean) -> Unit,
    onVideoBoundsChanged: (Rect) -> Unit,
    onLeave: () -> Unit,
    // parametersOf passes the room parameters to the Koin `viewModel { (params) -> ... }` factory.
    viewModel: WatchViewModel<MediaControllerPlayer> = koinViewModel { parametersOf(params) }
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val player by viewModel.player.player.collectAsStateWithLifecycle()

    // Tell the Activity a video is on screen (it enables picture-in-picture) and undo on leave.
    DisposableEffect(Unit) {
        onWatchingChanged(true)
        onDispose { onWatchingChanged(false) }
    }

    WatchScreen(
        state,
        player,
        isInPictureInPicture,
        onEvent = viewModel::onEvent,
        onLeave = onLeave,
        onVideoBoundsChanged = onVideoBoundsChanged
    )
}

@OptIn(UnstableApi::class) // ContentFrame
@Composable
fun WatchScreen(
    state: WatchUiState,
    player: Player?,
    isInPictureInPicture: Boolean,
    onEvent: (WatchEvent) -> Unit,
    onLeave: () -> Unit,
    modifier: Modifier = Modifier,
    onVideoBoundsChanged: (Rect) -> Unit = {}
) {
    // In picture-in-picture the window is tiny: show only the video and the reactions.
    if (isInPictureInPicture) {
        Box(modifier.fillMaxSize().background(Color.Black)) {
            ContentFrame(player = player, modifier = Modifier.fillMaxSize())
            ReactionBursts(state.reactions, Modifier.fillMaxSize())
        }
        return
    }

    Column(modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(VIDEO_ASPECT_RATIO)
                // Report where the video is, in window coordinates, for the PiP animation.
                .onGloballyPositioned { onVideoBoundsChanged(it.boundsInWindow().toAndroidRect()) }
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            ContentFrame(player = player, modifier = Modifier.fillMaxSize())
            PlayerStateOverlay(state.player, onEvent)
            ReactionBursts(state.reactions, Modifier.fillMaxSize())
            if (state.showStats) {
                StatsOverlay(state, Modifier.align(Alignment.TopStart).padding(8.dp))
            }
        }
        RoomBar(state.room, state.sync, onLeave)
        Controls(state, onEvent)
        ChatPanel(state.chat, onSend = { onEvent(WatchEvent.SendChat(it)) }, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun PlayerStateOverlay(player: PlayerUi, onEvent: (WatchEvent) -> Unit) {
    // `when` on a sealed interface is exhaustive: add a new PlayerUi type and this won't compile
    // until it is handled here.
    when (player) {
        PlayerUi.Connecting -> CircularProgressIndicator()
        is PlayerUi.Active -> if (player.isBuffering) CircularProgressIndicator()
        is PlayerUi.Error ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp)) {
                Text(player.message, color = Color.White, textAlign = TextAlign.Center)
                Button(onClick = { onEvent(WatchEvent.Retry) }) { Text(stringResource(R.string.retry)) }
            }
    }
}

@Composable
private fun RoomBar(room: RoomUi, sync: SyncUi?, onLeave: () -> Unit) {
    Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val title =
                when (room.status) {
                    RoomStatus.Connecting -> stringResource(R.string.room_connecting)
                    RoomStatus.Joined -> stringResource(R.string.room_label, room.roomId)
                    RoomStatus.Failed -> room.message.orEmpty()
                }
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = onLeave) { Text("Leave") }
        }
        Text(
            text =
            sync?.let { stringResource(R.string.sync_status, it.errorMs, it.playbackSpeed) }
                ?: stringResource(R.string.not_syncing),
            style = MaterialTheme.typography.bodySmall
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(room.members, key = { it.name + it.isMe }) { member -> MemberChip(member) }
        }
    }
}

@Composable
private fun MemberChip(member: MemberUi) {
    val drift = member.driftMs?.let { " ${if (it >= 0) "+" else ""}$it ms" }.orEmpty()
    val label = member.name + (if (member.isMe) " (${stringResource(R.string.you)})" else "") + drift
    AssistChip(onClick = {}, label = { Text(label) })
}

@Composable
private fun Controls(state: WatchUiState, onEvent: (WatchEvent) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        REACTIONS.forEach { emoji ->
            TextButton(onClick = {
                onEvent(WatchEvent.React(emoji))
            }) { Text(emoji, style = MaterialTheme.typography.titleLarge) }
        }
    }
    Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val playing = (state.player as? PlayerUi.Active)?.playWhenReady == true
        FilledTonalButton(onClick = { onEvent(WatchEvent.TogglePlayPause) }) {
            Text(stringResource(if (playing) R.string.pause else R.string.play))
        }
        FilledTonalButton(onClick = { onEvent(WatchEvent.ToggleStats) }) { Text(stringResource(R.string.stats)) }
    }
}

@Composable
private fun ChatPanel(lines: List<ChatLine>, onSend: (String) -> Unit, modifier: Modifier = Modifier) {
    // rememberSaveable keeps the half-typed message across rotation.
    var draft by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    LaunchedEffect(lines.size) { if (lines.isNotEmpty()) listState.animateScrollToItem(lines.lastIndex) }

    Column(modifier.padding(horizontal = 12.dp)) {
        LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth()) {
            items(lines, key = { it.id }) { line ->
                Text(
                    text = "${line.author}: ${line.text}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (line.isMine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(vertical = 2.dp)
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                placeholder = { Text(stringResource(R.string.chat_hint)) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = {
                    onSend(draft)
                    draft = ""
                },
                enabled = draft.isNotBlank()
            ) { Text(stringResource(R.string.send)) }
        }
    }
}

private const val VIDEO_ASPECT_RATIO = 16f / 9f

@Preview(showBackground = true)
@Composable
private fun WatchScreenPreview() {
    NoBarNoDelayTheme {
        WatchScreen(
            state =
            WatchUiState(
                player = PlayerUi.Active(playWhenReady = true, isBuffering = false, isLive = true),
                room =
                RoomUi(
                    status = RoomStatus.Joined,
                    roomId = "K7PQ2M",
                    members = listOf(MemberUi("Vic", 12, isMe = true), MemberUi("Ana", -35, isMe = false))
                ),
                sync = SyncUi(errorMs = 12, liveOffsetMs = 4_012, playbackSpeed = 1.0f),
                chat = listOf(ChatLine("1", "Ana", "what a save!", isMine = false))
            ),
            player = null,
            isInPictureInPicture = false,
            onEvent = {},
            onLeave = {}
        )
    }
}
