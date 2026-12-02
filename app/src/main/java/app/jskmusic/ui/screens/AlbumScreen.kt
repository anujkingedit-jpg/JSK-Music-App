package app.jskmusic.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jskmusic.data.AlbumDetail
import app.jskmusic.ui.LocalAppContainer
import app.jskmusic.ui.components.BackBar
import app.jskmusic.ui.components.DetailHeader
import app.jskmusic.ui.components.Chip
import app.jskmusic.ui.components.TrackDownloadSlot
import app.jskmusic.ui.components.TrackInfoSheet
import app.jskmusic.ui.components.EmptyState
import app.jskmusic.ui.components.TrackOverflow
import app.jskmusic.ui.components.LikeButton
import app.jskmusic.ui.components.PlaylistSaveDialog
import app.jskmusic.ui.components.SkeletonList
import app.jskmusic.ui.components.TrackRow
import app.jskmusic.ui.theme.JskColors

@Composable
fun AlbumScreen(albumId: String, onBack: () -> Unit, onOpenArtist: (String) -> Unit) {
    val container = LocalAppContainer.current
    val player = container.player
    val library = container.library
    val playerState by player.state.collectAsStateWithLifecycle()

    var album by remember { mutableStateOf<AlbumDetail?>(null) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var infoTrack by remember { mutableStateOf<app.jskmusic.data.Track?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(albumId) {
        loading = true
        error = null
        runCatching { container.api.album(albumId) }
            .onSuccess { album = it }
            .onFailure { error = it.message ?: "Could not load album" }
        loading = false
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(JskColors.Background),
        contentPadding = PaddingValues(bottom = 32.dp)
    ) {
        item { BackBar(onBack) }

        if (loading) {
            item { SkeletonList(rows = 8) }
            return@LazyColumn
        }

        val current = album
        if (current == null) {
            item {
                EmptyState(
                    title = "Album unavailable",
                    message = error ?: "This album could not be found."
                )
            }
            return@LazyColumn
        }

        item {
            DetailHeader(
                title = current.title,
                subtitle = current.subtitle,
                meta = listOfNotNull(
                    "${current.tracks.size} songs",
                    current.tracks.sumOf { it.durationSec }.let { total ->
                        if (total > 0) "${total / 60} min" else null
                    }
                ).joinToString(" • "),
                imageUrl = current.imageUrl,
                gradient = listOf(Color(0xFF22301F), JskColors.Background),
                onPlay = {
                    player.playTracks(current.tracks, 0)
                },
                onShuffle = {
                    player.playTracks(current.tracks.shuffled(), 0)
                },
                onAddToPlaylist = { showSaveDialog = true }
            )
        }

        val artistIds = current.tracks.mapNotNull { it.artistId }.distinct()
        if (artistIds.isNotEmpty()) {
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(artistIds) { artistId ->
                        Chip(label = "Artist: ${current.artistNameFor(artistId)}") {
                            onOpenArtist(artistId)
                        }
                    }
                }
            }
        }

        itemsIndexed(current.tracks) { index, track ->
            TrackRow(
                modifier = Modifier.animateItem(),
                track = track,
                isCurrent = playerState.current?.id == track.id,
                isPlaying = playerState.isPlaying,
                showArtwork = false,
                onClick = { player.playTracks(current.tracks, index) },
                onLongClick = { infoTrack = track },
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LikeButton(track, library)
                        TrackDownloadSlot(track, player)
                        TrackOverflow(track, library, player)
                    }
                }
            )
        }

        item {
            Text(
                text = "Music and metadata by JioSaavn",
                style = MaterialTheme.typography.labelSmall,
                color = JskColors.TextSecondary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp)
            )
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

    val currentAlbum = album
    if (showSaveDialog && currentAlbum != null) {
        PlaylistSaveDialog(
            library = library,
            tracks = currentAlbum.tracks,
            onDismiss = { showSaveDialog = false }
        )
    }
}

/** Best-effort display name for an artist id found in the track list. */
private fun AlbumDetail.artistNameFor(artistId: String): String =
    tracks.firstOrNull { it.artistId == artistId }?.artists
        ?.split(",")
        ?.firstOrNull()
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?: "Artist"
