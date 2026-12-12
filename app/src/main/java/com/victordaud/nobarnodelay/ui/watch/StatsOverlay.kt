package com.victordaud.nobarnodelay.ui.watch

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.victordaud.shared.watch.WatchUiState
import java.util.Locale

/** "Stats for nerds": the QoE and sync numbers, drawn over the video. */
@Composable
fun StatsOverlay(state: WatchUiState, modifier: Modifier = Modifier) {
    Column(
        modifier
            .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
            .padding(8.dp)
    ) {
        statsLines(state).forEach { (label, value) ->
            Text(
                text = label.padEnd(LABEL_WIDTH) + value,
                color = Color.White,
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

/** Label/value pairs for the overlay. `to` builds a Pair. */
internal fun statsLines(state: WatchUiState): List<Pair<String, String>> {
    val qoe = state.qoe
    val sync = state.sync
    val room = state.room
    return listOf(
        "startup" to qoe?.startupMs.or { "$it ms" },
        "rebuffers" to qoe.or { "${it.rebufferCount} (${percent(it.rebufferRatio)})" },
        "video" to
            qoe.or {
                "${it.videoHeight.or { h -> "${h}p" }} @ ${it.videoBitrate.or { b -> "${b / BITS_PER_KBIT} kbps" }}"
            },
        "abr switches" to qoe?.bitrateSwitches.or { "$it" },
        "dropped" to qoe?.droppedFrames.or { "$it" },
        "live offset" to sync.or { "${it.liveOffsetMs} ms (target ${room.targetLiveOffsetMs})" },
        "drift" to sync.or { "${it.errorMs} ms @ ${"%.3f".format(Locale.US, it.playbackSpeed)}x" },
        "clock offset" to room.clockOffsetMs.or { "$it ms (rtt ${room.rttMs} ms)" }
    )
}

/**
 * A generic extension function on any nullable type: formats the value, or shows a dash when it
 * is null. `T?` means "a T or null"; inside the lambda the value is a non-null T.
 */
private inline fun <T> T?.or(format: (T) -> String): String = if (this == null) DASH else format(this)

private fun percent(ratio: Double) = "%.1f%%".format(Locale.US, ratio * PERCENT)

private const val DASH = "–"
private const val LABEL_WIDTH = 13
private const val BITS_PER_KBIT = 1_000
private const val PERCENT = 100
