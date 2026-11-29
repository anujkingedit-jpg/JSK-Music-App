package app.jskmusic.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.composed
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.MaterialTheme
import app.jskmusic.ui.theme.JskColors

/**
 * A tap target that springs down slightly when pressed. Attach it to any
 * modifier chain to give buttons a tactile, premium feel.
 */
fun Modifier.pressScale(
    pressedScale: Float = 0.94f,
    onClick: () -> Unit
): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "pressScale"
    )
    this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(interactionSource = interaction, indication = null, onClick = onClick)
}

/** Small "LIVE"/"NEW" style badge. */
@Composable
fun Pill(
    text: String,
    color: Color = JskColors.Accent,
    textColor: Color = Color.Black
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color)
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text(
            text = text.uppercase(),
            color = textColor,
            fontSize = 9.sp,
            letterSpacing = 0.6.sp,
            style = MaterialTheme.typography.labelSmall
        )
    }
}

/**
 * Animated equaliser bars shown next to the song that is currently playing.
 * Pure Compose drawing — no images, no GIFs.
 */
@Composable
fun PlayingBars(
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    color: Color = JskColors.Accent,
    barCount: Int = 4,
    height: androidx.compose.ui.unit.Dp = 16.dp
) {
    val transition = rememberInfiniteTransition(label = "playingBars")
    // The duration must never be zero: Compose divides by the spec duration to
    // compute the animation's progress, so `tween(0)` throws
    // ArithmeticException: divide by zero on the very next frame. The original
    // code used 0 while paused, which is exactly when a paused track is shown.
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = barCycleMs(isPlaying), easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase"
    )

    Canvas(modifier = modifier.size(width = (barCount * 4).dp, height = height)) {
        // Guard the divisor: barCount comes from callers and 0 would throw.
        val safeBars = barCount.coerceAtLeast(1)
        val barWidth = size.width / (safeBars * 2f - 1f)
        for (index in 0 until safeBars) {
            // Deterministic per-bar wobble so it reads like a real meter.
            val offset = index * 0.27f
            val wave = kotlin.math.sin((phase * 2 * Math.PI + offset * 2 * Math.PI).toDouble())
            val level = if (isPlaying) (0.35f + 0.65f * kotlin.math.abs(wave).toFloat()) else 0.3f
            val barHeight = size.height * level
            drawRoundRect(
                color = color,
                topLeft = Offset(index * barWidth * 2f, size.height - barHeight),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

/**
 * Cycle length for the playing-bars animation. Always strictly positive —
 * a zero duration makes Compose divide by zero while computing progress, which
 * is what crashed the app whenever a paused track was on screen.
 */
internal fun barCycleMs(isPlaying: Boolean): Int = if (isPlaying) 900 else 4_000


/** Row of static mini bars used while a track is paused/loading. */
@Composable
fun PausedBars(modifier: Modifier = Modifier, color: Color = JskColors.TextSecondary) {
    Row(modifier, verticalAlignment = Alignment.Bottom) {
        repeat(4) { index ->
            val heights = listOf(8, 13, 6, 11)
            Spacer(
                Modifier
                    .width(2.dp)
                    .height(heights[index].dp)
                    .background(color, RoundedCornerShape(1.dp))
            )
            if (index != 3) Spacer(Modifier.width(2.dp))
        }
    }
}

/** Shared spring used for list item entrance animations. */
val listItemEnter = spring<Float>(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = 380f)
