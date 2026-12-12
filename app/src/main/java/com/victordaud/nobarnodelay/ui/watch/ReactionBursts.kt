package com.victordaud.nobarnodelay.ui.watch

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.victordaud.shared.watch.VisibleReaction
import kotlin.math.abs

/**
 * Floating emoji: each reaction rises from the bottom-right and fades out. The ViewModel decides
 * *when* a reaction appears (when our player reaches its stream position); this only animates it.
 */
@Composable
fun ReactionBursts(reactions: List<VisibleReaction>, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier) {
        val rise = maxHeight * RISE_FRACTION
        reactions.forEach { reaction ->
            // key(): keeps each reaction's animation state attached to its id as the list changes.
            key(reaction.id) {
                val progress = remember { Animatable(0f) }
                LaunchedEffect(Unit) {
                    progress.animateTo(1f, tween(durationMillis = DURATION_MS, easing = LinearEasing))
                }
                // A stable sideways offset per reaction, so simultaneous ones don't overlap.
                val lane = abs(reaction.id.hashCode()) % LANES
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = -(16 + lane * 28).dp, y = -(16).dp)
                        .graphicsLayer {
                            translationY = -rise.toPx() * progress.value
                            alpha = 1f - progress.value
                        }
                ) {
                    Text(reaction.emoji, style = MaterialTheme.typography.headlineMedium)
                }
            }
        }
    }
}

private const val DURATION_MS = 2_800
private const val RISE_FRACTION = 0.7f
private const val LANES = 4
