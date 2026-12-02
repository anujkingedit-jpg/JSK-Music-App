package app.jskmusic.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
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
import app.jskmusic.data.PlaylistDetail
import app.jskmusic.ui.LocalAppContainer
import app.jskmusic.ui.components.BackBar
import app.jskmusic.ui.components.DetailHeader
import app.jskmusic.ui.components.EmptyState
import app.jskmusic.ui.components.LikeButton
import app.jskmusic.ui.components.PlaylistSaveDialog
import app.jskmusic.ui.components.SkeletonList
import app.jskmusic.ui.components.TrackDownloadSlot
import app.jskmusic.ui.components.TrackInfoSheet
import app.jskmusic.ui.components.TrackOverflow
import app.jskmusic.ui.components.TrackRow
import app.jskmusic.ui.theme.JskColors

/** A JioSaavn-curated playlist. */
@Composable
fun RemotePlaylistScreen(
    playlistId: String,
    onBack: () -> Unit,
    onOpenArtist: (String) -> Unit
) {
    val container = LocalAppContainer.current
    val player = container.player
    val library = container.library
    val playerState by player.state.collectAsStateWithLifecycle()

    var playlist by remember { mutableStateOf<PlaylistDetail?>(null) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var infoTrack by remember { mutableStateOf<app.jskmusic.data.Track?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(playlistId) {
        loading = true
        error = null
        runCatching { container.api.playlist(playlistId) }
            .onSuccess { playlist = it }
            .onFailure { error = it.message ?: "Could not load playlist" }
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

        val current = playlist
        if (current == null) {
            item {
                EmptyState(
                    icon = Icons.AutoMirrored.Rounded.QueueMusic,
                    title = "Playlist unavailable",
                    message = error ?: "This playlist could not be found."
                )
            }
            return@LazyColumn
        }

        item {
            DetailHeader(
                title = current.title,
                subtitle = current.subtitle,
                meta = "${current.tracks.size} songs",
                imageUrl = current.imageUrl,
                gradient = listOf(Color(0xFF2A2436), JskColors.Background),
                onPlay = { player.playTracks(current.tracks, 0) },
                onShuffle = { player.playTracks(current.tracks.shuffled(), 0) },
                onAddToPlaylist = { showSaveDialog = true }
            )
        }

        itemsIndexed(current.tracks) { index, track ->
            TrackRow(
                modifier = Modifier.animateItem(),
                track = track,
                isCurrent = playerState.current?.id == track.id,
                isPlaying = playerState.isPlaying,
                showArtwork = true,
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
                text = "Curated by JioSaavn",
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

    val currentPlaylist = playlist
    if (showSaveDialog && currentPlaylist != null) {
        PlaylistSaveDialog(
            library = library,
            tracks = currentPlaylist.tracks,
            onDismiss = { showSaveDialog = false }
        )
    }
}

/** A playlist the user created on this device. */
@Composable
fun UserPlaylistScreen(
    playlistId: String,
    onBack: () -> Unit
) {
    val container = LocalAppContainer.current
    val player = container.player
    val library = container.library
    val playerState by player.state.collectAsStateWithLifecycle()

    var playlistName by remember { mutableStateOf("") }
    var tracks by remember { mutableStateOf(emptyList<app.jskmusic.data.Track>()) }
    var infoTrack by remember { mutableStateOf<app.jskmusic.data.Track?>(null) }

    LaunchedEffect(playlistId) {
        library.playlist(playlistId)?.let {
            playlistName = it.name
            tracks = it.tracks
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(JskColors.Background),
        contentPadding = PaddingValues(bottom = 32.dp)
    ) {
        item { BackBar(onBack) }

        item {
            DetailHeader(
                title = playlistName.ifBlank { "Playlist" },
                subtitle = "Your playlist",
                meta = "${tracks.size} songs",
                imageUrl = tracks.firstOrNull()?.imageUrl,
                artSize = 170.dp,
                gradient = listOf(Color(0xFF1F2C3A), JskColors.Background),
                onPlay = {
                    if (tracks.isNotEmpty()) player.playTracks(tracks, 0)
                },
                onShuffle = if (tracks.isNotEmpty()) {
                    { player.playTracks(tracks.shuffled(), 0) }
                } else null
            )
        }

        if (tracks.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.AutoMirrored.Rounded.QueueMusic,
                    title = "Nothing here yet",
                    message = "Long-press a song's ⋮ menu and choose \"Add to playlist\"."
                )
            }
        } else {
            itemsIndexed(tracks) { index, track ->
                TrackRow(
                    modifier = Modifier.animateItem(),
                    track = track,
                    isCurrent = playerState.current?.id == track.id,
                    isPlaying = playerState.isPlaying,
                    onClick = { player.playTracks(tracks, index) },
                    onLongClick = { infoTrack = track },
                    trailing = {
                        TrackOverflow(
                            track = track,
                            library = library,
                            player = player,
                            onRemove = {
                                library.removeFromPlaylist(playlistId, track.id)
                                tracks = library.playlist(playlistId)?.tracks.orEmpty()
                            }
                        )
                    }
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
