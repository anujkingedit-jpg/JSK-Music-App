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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jskmusic.data.Track
import app.jskmusic.ui.LocalAppContainer
import app.jskmusic.ui.components.BackBar
import app.jskmusic.ui.components.PlayingBars
import app.jskmusic.ui.components.TrackDownloadSlot
import app.jskmusic.ui.components.TrackInfoSheet
import app.jskmusic.ui.components.TrackOverflow
import app.jskmusic.ui.components.TrackRow
import app.jskmusic.ui.components.pressScale
import app.jskmusic.ui.theme.JskColors
import kotlinx.coroutines.delay

/**
 * A browsable category — a home mood shelf or a language — as a full paged
 * screen. The home carousels only carry a couple of dozen preview cards, so this
 * is where "more songs" actually lives: each scroll past the end asks the API for
 * the next page with a rotating query.
 */
@Composable
fun CategoryScreen(
    title: String,
    onBack: () -> Unit
) {
    val container = LocalAppContainer.current
    val player = container.player
    val library = container.library
    val playerState by player.state.collectAsStateWithLifecycle()

    var tracks by remember(title) { mutableStateOf<List<Track>>(emptyList()) }
    var page by remember(title) { mutableIntStateOf(0) }
    var loading by remember(title) { mutableStateOf(true) }
    var loadingMore by remember(title) { mutableStateOf(false) }
    var exhausted by remember(title) { mutableStateOf(false) }
    var failed by remember(title) { mutableStateOf(false) }
    var infoTrack by remember { mutableStateOf<Track?>(null) }

    suspend fun load(next: Int) {
        if (next == 0) loading = true else loadingMore = true
        failed = false
        val fresh = runCatching { container.api.categoryTracks(title, next) }.getOrDefault(emptyList())
        if (fresh.isEmpty()) {
            if (next == 0) failed = true else exhausted = true
        } else {
            // The API happily repeats songs across pages; keep the list unique.
            val merged = (tracks + fresh).distinctBy { it.id }
            tracks = merged
            page = next
            if (merged.size == tracks.size) exhausted = true
        }
        loading = false
        loadingMore = false
    }

    LaunchedEffect(title) {
        tracks = emptyList()
        page = 0
        exhausted = false
        load(0)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(JskColors.Background),
        contentPadding = PaddingValues(bottom = 40.dp)
    ) {
        item { BackBar(onBack) }

        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = JskColors.TextPrimary
                )
                Text(
                    "Endless picks — scroll for more.",
                    style = MaterialTheme.typography.bodySmall,
                    color = JskColors.TextSecondary
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CategoryAction(
                        label = "Play",
                        icon = { Icon(Icons.Rounded.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(18.dp)) },
                        enabled = tracks.isNotEmpty()
                    ) { player.playTracks(tracks, 0) }
                    CategoryAction(
                        label = "Shuffle",
                        icon = { Icon(Icons.Rounded.Shuffle, null, tint = JskColors.TextPrimary, modifier = Modifier.size(16.dp)) },
                        filled = false,
                        enabled = tracks.isNotEmpty()
                    ) { player.playTracks(tracks.shuffled(), 0) }
                }
                Spacer(Modifier.height(8.dp))
            }
        }

        if (loading) {
            item {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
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
                        "Could not load this category.",
                        color = JskColors.TextSecondary,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(10.dp))
                    CategoryAction(label = "Retry") { page = 0; tracks = emptyList() }
                }
            }
        }

        itemsIndexed(tracks, key = { _, item -> item.id }) { index, track ->
            val isCurrent = playerState.current?.id == track.id
            TrackRow(
                modifier = Modifier.animateItem(),
                track = track,
                isCurrent = isCurrent,
                isPlaying = playerState.isPlaying,
                onClick = { player.playAt(tracks, index) },
                onLongClick = { infoTrack = track },
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isCurrent) PlayingBars(isPlaying = playerState.isPlaying)
                        TrackDownloadSlot(track, player)
                        TrackOverflow(track, library, player)
                    }
                }
            )
        }

        // Infinite scroll: when the last row appears, fetch the next page.
        if (!loading && tracks.isNotEmpty() && !exhausted) {
            item(key = "load-more") {
                LaunchedEffect(tracks.size) {
                    delay(120)
                    load(page + 1)
                }
                Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                    if (loadingMore) {
                        CircularProgressIndicator(color = JskColors.Accent, strokeWidth = 2.dp,
                            modifier = Modifier.size(22.dp))
                    } else {
                        Text("More below", color = JskColors.TextSecondary,
                            style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        if (exhausted && tracks.isNotEmpty()) {
            item(key = "end") {
                Text(
                    "That's everything for now.",
                    style = MaterialTheme.typography.labelSmall,
                    color = JskColors.TextSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(24.dp)
                )
            }
        }
    }

    infoTrack?.let { selected ->
        TrackInfoSheet(
            track = selected,
            player = player,
            library = library,
            onDismiss = { infoTrack = null }
        )
    }
}

@Composable
private fun CategoryAction(
    label: String,
    icon: (@Composable () -> Unit)? = null,
    filled: Boolean = true,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(
                when {
                    !enabled -> JskColors.SurfaceHigh.copy(alpha = 0.5f)
                    filled -> JskColors.Accent
                    else -> JskColors.SurfaceHigh
                }
            )
            .pressScale(0.95f) { if (enabled) onClick() }
            .padding(horizontal = 18.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        icon?.invoke()
        if (icon != null) Spacer(Modifier.width(6.dp))
        Text(
            label,
            color = if (filled && enabled) Color.Black else JskColors.TextPrimary,
            style = MaterialTheme.typography.labelLarge
        )
    }
}
