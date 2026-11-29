package app.jskmusic.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jskmusic.data.AlbumSummary
import app.jskmusic.data.ArtistDetail
import app.jskmusic.data.Track
import app.jskmusic.ui.LocalAppContainer
import app.jskmusic.ui.components.BackBar
import app.jskmusic.ui.components.DetailHeader
import app.jskmusic.ui.components.EmptyState
import app.jskmusic.ui.components.LikeButton
import app.jskmusic.ui.components.PlaylistSaveDialog
import app.jskmusic.ui.components.MediaCard
import app.jskmusic.ui.components.SectionHeader
import app.jskmusic.ui.components.SkeletonList
import app.jskmusic.ui.components.TrackRow
import app.jskmusic.ui.components.formatFollowers
import app.jskmusic.ui.theme.JskColors

@Composable
fun ArtistScreen(artistId: String, onBack: () -> Unit, onOpenAlbum: (String) -> Unit) {
    val container = LocalAppContainer.current
    val player = container.player
    val library = container.library
    val playerState by player.state.collectAsStateWithLifecycle()

    var artist by remember { mutableStateOf<ArtistDetail?>(null) }
    var songs by remember { mutableStateOf<List<Track>>(emptyList()) }
    var albums by remember { mutableStateOf<List<AlbumSummary>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var bioExpanded by remember { mutableStateOf(false) }
    var showSaveDialog by remember { mutableStateOf(false) }

    LaunchedEffect(artistId) {
        loading = true
        error = null
        runCatching { container.api.artist(artistId) }
            .onSuccess { detail ->
                artist = detail
                songs = detail.topTracks
            }
            .onFailure { error = it.message ?: "Could not load artist" }

        // Songs and albums are separate calls and are allowed to fail quietly.
        runCatching { container.api.artistSongs(artistId) }
            .onSuccess { fetched -> if (fetched.isNotEmpty()) songs = fetched }
        runCatching { container.api.artistAlbums(artistId) }
            .onSuccess { albums = it }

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

        val current = artist
        if (current == null) {
            item {
                EmptyState(
                    title = "Artist unavailable",
                    message = error ?: "This artist could not be found."
                )
            }
            return@LazyColumn
        }

        item {
            DetailHeader(
                title = current.name,
                subtitle = "",
                meta = formatFollowers(current.followers),
                imageUrl = current.imageUrl,
                artSize = 176.dp,
                circular = true,
                gradient = listOf(Color(0xFF2B2B33), JskColors.Background),
                onPlay = {
                    if (songs.isNotEmpty()) player.playTracks(songs, 0)
                },
                onShuffle = if (songs.isNotEmpty()) {
                    { player.playTracks(songs.shuffled(), 0) }
                } else null,
                onAddToPlaylist = if (songs.isNotEmpty()) {
                    { showSaveDialog = true }
                } else null
            )
        }

        if (current.verified) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.Verified,
                        contentDescription = null,
                        tint = JskColors.Accent,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "Verified artist",
                        style = MaterialTheme.typography.labelMedium,
                        color = JskColors.TextSecondary
                    )
                }
            }
        }

        if (current.bio.isNotBlank()) {
            item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(
                        text = current.bio,
                        style = MaterialTheme.typography.bodyMedium,
                        color = JskColors.TextSecondary,
                        maxLines = if (bioExpanded) Int.MAX_VALUE else 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    TextButton(
                        onClick = { bioExpanded = !bioExpanded },
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Text(
                            if (bioExpanded) "Show less" else "Read more",
                            color = JskColors.TextPrimary,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }

        if (songs.isNotEmpty()) {
            item {
                SectionHeader(
                    "Popular",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
            itemsIndexed(songs.take(20)) { index, track ->
                TrackRow(
                    track = track,
                    isCurrent = playerState.current?.id == track.id,
                    isPlaying = playerState.isPlaying,
                    onClick = { player.playTracks(songs, index) },
                    trailing = { LikeButton(track, library) }
                )
            }
        }

        if (albums.isNotEmpty()) {
            item {
                Column(Modifier.padding(top = 16.dp)) {
                    SectionHeader(
                        "Albums",
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(albums) { album ->
                            MediaCard(
                                title = album.title,
                                subtitle = album.year ?: album.subtitle,
                                imageUrl = album.imageUrl,
                                onClick = { onOpenAlbum(album.id) }
                            )
                        }
                    }
                }
            }
        }

        if (songs.isEmpty() && albums.isEmpty()) {
            item {
                Column {
                    EmptyState(
                        title = "No songs yet",
                        message = "This artist has no playable tracks right now."
                    )
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }

    if (showSaveDialog && songs.isNotEmpty()) {
        PlaylistSaveDialog(
            library = library,
            tracks = songs,
            onDismiss = { showSaveDialog = false }
        )
    }
}
