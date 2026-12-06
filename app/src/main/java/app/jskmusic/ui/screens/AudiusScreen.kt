package app.jskmusic.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.jskmusic.data.Track
import app.jskmusic.ui.LocalAppContainer
import app.jskmusic.ui.components.BackBar
import app.jskmusic.ui.components.CoverArt
import app.jskmusic.ui.components.PlayingBars
import app.jskmusic.ui.components.SectionHeader
import app.jskmusic.ui.components.TrackDownloadSlot
import app.jskmusic.ui.components.TrackRow
import app.jskmusic.ui.components.pressScale
import app.jskmusic.ui.theme.JskColors

/**
 * Browse the Audius catalogue.
 *
 * Audius is a genuinely open music network: artists upload their own work and the
 * API is public, so this is a legitimate second source rather than another
 * unofficial mirror of a commercial catalogue.
 */
@Composable
fun AudiusScreen(onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val player = container.player

    var trending by remember { mutableStateOf<List<Track>>(emptyList()) }
    var shelves by remember { mutableStateOf<Map<String, List<Track>>>(emptyMap()) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }

    var attempt by remember { mutableStateOf(0) }

    LaunchedEffect(attempt) {
        loading = true
        failed = false
        val hot = container.api.audiusTrending(limit = 30)
        if (hot.isEmpty()) failed = true else trending = hot
        shelves = container.api.audiusShelves()
        loading = false
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF241436), JskColors.Background),
                    endY = 900f
                )
            ),
        contentPadding = PaddingValues(bottom = 40.dp)
    ) {
        item { BackBar(onBack) }

        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Audius",
                        style = MaterialTheme.typography.headlineMedium,
                        color = JskColors.TextPrimary
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(JskColors.Accent.copy(alpha = 0.16f))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            "OPEN",
                            color = JskColors.Accent,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
                Text(
                    "Independent, artist-uploaded music from an open catalogue — " +
                        "no account, no key, no limits.",
                    style = MaterialTheme.typography.bodySmall,
                    color = JskColors.TextSecondary
                )
            }
        }

        if (loading) {
            item {
                Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = JskColors.Accent, strokeWidth = 2.5.dp)
                }
            }
        }

        if (failed) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "Could not reach Audius.",
                        style = MaterialTheme.typography.titleMedium,
                        color = JskColors.TextPrimary
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Everything else in the app still works. Settings → Music " +
                            "sources reports the exact reason.",
                        style = MaterialTheme.typography.bodySmall,
                        color = JskColors.TextSecondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Try again",
                        style = MaterialTheme.typography.labelLarge,
                        color = JskColors.Accent,
                        modifier = Modifier.pressScale(0.96f) { attempt++ }.padding(8.dp)
                    )
                }
            }
        }

        if (trending.isNotEmpty()) {
            item {
                SectionHeader(
                    "Trending on Audius",
                    action = "Shuffle",
                    onAction = { player.playTracks(trending.shuffled(), 0) },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    itemsIndexed(trending) { index, track ->
                        AudiusCard(track) { player.playAt(trending, index) }
                    }
                }
            }

            item {
                SectionHeader(
                    "All trending",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
            itemsIndexed(trending, key = { _, t -> t.id }) { index, track ->
                TrackRow(
                    modifier = Modifier.animateItem(),
                    track = track,
                    isCurrent = false,
                    isPlaying = false,
                    onClick = { player.playAt(trending, index) },
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TrackDownloadSlot(track, player)
                        }
                    }
                )
            }
        }

        shelves.forEach { (title, tracks) ->
            if (tracks.isEmpty()) return@forEach
            item(key = "audius-$title") {
                Column(Modifier.padding(top = 18.dp)) {
                    SectionHeader(
                        title,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        itemsIndexed(tracks) { index, track ->
                            AudiusCard(track) { player.playAt(tracks, index) }
                        }
                    }
                }
            }
        }

        item {
            Text(
                "Music on Audius is uploaded by its artists. Play counts and likes " +
                    "belong to them.",
                style = MaterialTheme.typography.labelSmall,
                color = JskColors.TextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(24.dp)
            )
        }
    }
}

@Composable
private fun AudiusCard(track: Track, onClick: () -> Unit) {
    Column(Modifier.width(132.dp)) {
        CoverArt(
            url = track.imageUrl,
            size = 132.dp,
            corner = 10.dp,
            modifier = Modifier.pressScale(0.93f, onClick)
        )
        Spacer(Modifier.height(6.dp))
        Text(
            track.title,
            style = MaterialTheme.typography.bodyMedium,
            color = JskColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            track.artists,
            style = MaterialTheme.typography.labelSmall,
            color = JskColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
