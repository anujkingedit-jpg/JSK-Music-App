package app.jskmusic.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import app.jskmusic.playback.PlayerController
import app.jskmusic.ui.theme.JskColors

/**
 * A small "8D" pill that appears next to every song.
 *
 * Tapping it toggles 8D audio for playback. It is deliberately a global audio
 * switch rather than a per-song setting: 8D is applied to the audio stream, so it
 * affects whatever is playing, and pretending otherwise would be a lie.
 */
@Composable
fun SpatialButton(
    player: PlayerController,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onToast: (String) -> Unit = {}
) {
    val transition = rememberInfiniteTransition(label = "spatialPill")
    val pulse by transition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            // Never zero — a zero-duration spec divides by zero inside Compose.
            animation = tween(durationMillis = 1600),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(if (enabled) JskColors.Accent.copy(alpha = 0.18f) else JskColors.SurfaceHigh)
            .pressScale(0.92f) {
                val on = player.toggleSpatial()
                onToast(if (on) "8D audio on \u2014 best with headphones" else "8D audio off")
            }
            .size(width = 38.dp, height = 26.dp),
        contentAlignment = Alignment.Center
    ) {
        if (enabled) {
            Canvas(Modifier.size(26.dp)) {
                val radius = size.minDimension / 2f * 0.8f
                drawCircle(
                    color = JskColors.Accent.copy(alpha = pulse),
                    radius = radius,
                    style = Stroke(width = 1.2f)
                )
                drawCircle(color = JskColors.Accent, radius = size.minDimension * 0.16f)
                drawCircle(
                    color = JskColors.Accent.copy(alpha = 0.55f),
                    radius = size.minDimension * 0.1f,
                    center = Offset(size.width * 0.78f, size.height * 0.5f)
                )
            }
        } else {
            Text(
                "8D",
                color = JskColors.TextSecondary,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}
