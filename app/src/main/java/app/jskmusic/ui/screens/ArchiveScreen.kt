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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import app.jskmusic.ui.components.SectionHeader
import app.jskmusic.ui.components.pressScale
import app.jskmusic.ui.theme.JskColors

/**
 * Internet Archive: public-domain and openly licensed recordings.
 *
 * Presented separately from the mainstream catalogue because it *is* different —
 * concert archives, 78rpm transfers, classical and jazz collections rather than
 * chart music.
 */
@Composable
fun ArchiveScreen(onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val player = container.player

    var shelves by remember { mutableStateOf<Map<String, List<Track>>>(emptyMap()) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }

    var attempt by remember { mutableStateOf(0) }

    LaunchedEffect(attempt) {
        loading = true
        failed = false
        val fetched = container.api.archiveShelves()
        failed = fetched.values.all { it.isEmpty() }
        shelves = fetched
        loading = false
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF2A2318), JskColors.Background), endY = 900f)
            ),
        contentPadding = PaddingValues(bottom = 40.dp)
    ) {
        item { BackBar(onBack) }

        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Internet Archive",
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
                            "PUBLIC DOMAIN",
                            color = JskColors.Accent,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
                Text(
                    "Concert archives, jazz, classical and historical recordings — " +
                        "material that is out of copyright or openly licensed for reuse.",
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

        if (failed && !loading) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "Could not load the Archive.",
                        style = MaterialTheme.typography.titleMedium,
                        color = JskColors.TextPrimary
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Your other sources still work. Settings → Music sources " +
                            "reports the exact reason.",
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

        shelves.forEach { (title, tracks) ->
            if (tracks.isEmpty()) return@forEach
            item(key = "archive-$title") {
                Column(Modifier.padding(top = 16.dp)) {
                    SectionHeader(
                        title,
                        action = "Play",
                        onAction = { player.playTracks(tracks, 0) },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        itemsIndexed(tracks) { index, track ->
                            ArchiveCard(track) { player.playAt(tracks, index) }
                        }
                    }
                }
            }
        }

        item {
            Text(
                "Files are streamed directly from archive.org. Items marked " +
                    "stream-only are skipped so nothing offered here is undownloadable.",
                style = MaterialTheme.typography.labelSmall,
                color = JskColors.TextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(24.dp)
            )
        }
    }
}

@Composable
private fun ArchiveCard(track: Track, onClick: () -> Unit) {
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
