package app.jskmusic.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jskmusic.data.Track
import app.jskmusic.playback.PlayerController
import app.jskmusic.ui.LocalAppContainer
import app.jskmusic.ui.theme.JskColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Animated download control.
 *
 * Idle: a download arrow. Working: an indeterminate ring (the platform gives no
 * byte progress for the CDN fetch, so a spinner would lie about percentage).
 * Done: a check mark that pops in, then settles to "downloaded" state.
 */
@Composable
fun DownloadButton(
    track: Track,
    player: PlayerController,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    onFinished: (Boolean) -> Unit = {}
) {
    val cache = LocalAppContainer.current.cache
    val scope = rememberCoroutineScope()
    val cachedIds by cache.cachedIds.collectAsStateWithLifecycle()
    val downloadingIds by cache.downloading.collectAsStateWithLifecycle()

    val isCached = track.id in cachedIds
    val isDownloading = track.id in downloadingIds

    var justFinished by remember(track.id) { mutableStateOf(false) }
    val pop = remember { Animatable(1f) }

    // An infinite rotation belongs on an InfiniteTransition: Animatable.animateTo
    // is meant for finite animations and never completes with a repeat spec.
    val spin = rememberInfiniteTransition(label = "downloadSpin")
    val rotation by spin.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rotation"
    )

    LaunchedEffect(justFinished) {
        if (justFinished) {
            pop.animateTo(
                targetValue = 1.25f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioHighBouncy)
            )
            pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
            delay(900)
            justFinished = false
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(
                when {
                    justFinished || isCached -> JskColors.Accent.copy(alpha = 0.16f)
                    else -> Color.Transparent
                }
            )
            .clickable(enabled = !isCached && !isDownloading) {
                scope.launch {
                    val ok = player.download(track)
                    if (ok) justFinished = true
                    onFinished(ok)
                }
            }
            .scale(pop.value)
            .padding(6.dp),
        contentAlignment = Alignment.Center
    ) {
        if (isDownloading) {
            Canvas(Modifier.size(size * 0.62f)) {
                val stroke = 2.2.dp.toPx()
                drawArc(
                    color = JskColors.Accent.copy(alpha = 0.25f),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(stroke / 2, stroke / 2),
                    size = Size(this.size.width - stroke, this.size.height - stroke),
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
                drawArc(
                    color = JskColors.Accent,
                    startAngle = rotation,
                    sweepAngle = 90f,
                    useCenter = false,
                    topLeft = Offset(stroke / 2, stroke / 2),
                    size = Size(this.size.width - stroke, this.size.height - stroke),
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            }
        } else {
            AnimatedContent(
                targetState = when {
                    justFinished -> State.FINISHED
                    isCached -> State.CACHED
                    else -> State.IDLE
                },
                transitionSpec = {
                    (fadeIn(tween(150)) + scaleIn(initialScale = 0.4f)) togetherWith
                        (fadeOut(tween(120)) + scaleOut(targetScale = 0.6f))
                },
                label = "downloadState"
            ) { state ->
                when (state) {
                    State.IDLE -> Icon(
                        Icons.Rounded.Download,
                        contentDescription = "Download for offline",
                        tint = JskColors.TextSecondary,
                        modifier = Modifier.size(size * 0.55f)
                    )
                    State.CACHED -> Icon(
                        Icons.Rounded.DownloadDone,
                        contentDescription = "Available offline",
                        tint = JskColors.Accent,
                        modifier = Modifier.size(size * 0.55f)
                    )
                    State.FINISHED -> Icon(
                        Icons.Rounded.Check,
                        contentDescription = "Downloaded",
                        tint = JskColors.Accent,
                        modifier = Modifier.size(size * 0.6f)
                    )
                }
            }
        }
    }
}

private enum class State { IDLE, CACHED, FINISHED }

/** Small wrapper used by list rows so the animation survives recomposition. */
@Composable
fun TrackDownloadSlot(track: Track, player: PlayerController) {
    val cache = LocalAppContainer.current.cache
    val cachedIds by cache.cachedIds.collectAsStateWithLifecycle()
    if (track.id !in cachedIds) {
        DownloadButton(track = track, player = player)
    }
}
