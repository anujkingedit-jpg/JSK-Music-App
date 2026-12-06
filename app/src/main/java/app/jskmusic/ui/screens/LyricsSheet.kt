package app.jskmusic.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.jskmusic.data.Lyrics
import app.jskmusic.data.LyricsApi
import app.jskmusic.data.Track
import app.jskmusic.ui.LocalAppContainer
import app.jskmusic.ui.components.pressScale
import app.jskmusic.ui.theme.JskColors

/**
 * Lyrics from LRCLIB, shown in a sheet over the player.
 *
 * When the database has timings the current line is highlighted and followed
 * automatically; otherwise the text is just readable and scrollable.
 */
@Composable
fun LyricsSheet(
    track: Track,
    positionMs: Long,
    onDismiss: () -> Unit
) {
    val container = LocalAppContainer.current
    var lyrics by remember(track.id) { mutableStateOf<Lyrics?>(null) }
    var loading by remember(track.id) { mutableStateOf(true) }

    LaunchedEffect(track.id) {
        loading = true
        lyrics = container.api.lyrics.find(
            title = track.title,
            artist = track.artists,
            durationSec = track.durationSec
        )
        loading = false
    }

    LyricsSheetScaffold(track = track, onDismiss = onDismiss) {
        when {
            loading -> Box(
                Modifier.fillMaxWidth().height(200.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = JskColors.Accent, strokeWidth = 2.5.dp)
            }

            lyrics == null || lyrics?.lines.isNullOrEmpty() -> Column(
                Modifier.fillMaxWidth().padding(vertical = 40.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "No lyrics for this one",
                    style = MaterialTheme.typography.titleMedium,
                    color = JskColors.TextPrimary
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "LRCLIB covers a lot, but not everything. The song still plays.",
                    style = MaterialTheme.typography.bodySmall,
                    color = JskColors.TextSecondary,
                    textAlign = TextAlign.Center
                )
            }

            else -> {
                val timed = lyrics!!.timed
                val activeIndex = if (lyrics!!.synced) {
                    timed.indexOfLast { it.timeMs <= positionMs }
                } else {
                    -1
                }
                val listState = rememberLazyListState()

                // Follow along, but stay 3 lines from the top so the next lines
                // are always visible rather than the current one sitting centred.
                LaunchedEffect(activeIndex) {
                    if (activeIndex >= 0) {
                        listState.animateScrollToItem(maxOf(0, activeIndex - 3))
                    }
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxHeight(0.78f),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp
                    )
                ) {
                    itemsIndexed(lyrics!!.lines) { index, line ->
                        val isActive = index == activeIndex
                        Text(
                            text = line,
                            style = if (isActive) MaterialTheme.typography.titleMedium
                            else MaterialTheme.typography.bodyLarge,
                            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isActive) JskColors.Accent else JskColors.TextSecondary,
                            modifier = Modifier.padding(vertical = 7.dp)
                        )
                    }
                }
            }
        }
    }
}

/** Shared sheet chrome so the lyrics panel matches the rest of the app. */
@Composable
private fun LyricsSheetScaffold(
    track: Track,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    Box(
        Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.86f)
            .background(
                JskColors.SurfaceHighest,
                RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
            )
    ) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .fillMaxWidth(0.18f)
                    .height(4.dp)
                    .background(JskColors.TextSecondary.copy(alpha = 0.35f), RoundedCornerShape(50))
            )
            Spacer(Modifier.height(14.dp))
            Text(
                "LYRICS",
                style = MaterialTheme.typography.labelSmall,
                color = JskColors.TextSecondary
            )
            Text(
                track.title,
                style = MaterialTheme.typography.titleMedium,
                color = JskColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                track.artists,
                style = MaterialTheme.typography.bodySmall,
                color = JskColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(10.dp))
            content()
            Spacer(Modifier.height(4.dp))
            Text(
                "Close",
                style = MaterialTheme.typography.labelLarge,
                color = JskColors.Accent,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .pressScale(0.96f, onDismiss)
                    .padding(vertical = 10.dp)
            )
        }
    }
}
