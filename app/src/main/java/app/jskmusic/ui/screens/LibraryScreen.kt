package app.jskmusic.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jskmusic.ui.LocalAppContainer
import app.jskmusic.ui.components.CoverArt
import app.jskmusic.ui.components.EmptyState
import app.jskmusic.ui.components.LikeButton
import app.jskmusic.ui.components.SectionHeader
import app.jskmusic.ui.components.TrackOverflow
import app.jskmusic.ui.components.TrackRow
import app.jskmusic.ui.theme.JskColors

private enum class LibraryTab(val label: String) {
    LIKED("Liked"), PLAYLISTS("Playlists"), RECENT("Recent"), OFFLINE("Offline")
}

@Composable
fun LibraryScreen(onOpenUserPlaylist: (String) -> Unit) {
    val container = LocalAppContainer.current
    val player = container.player
    val library = container.library
    val playerState by player.state.collectAsStateWithLifecycle()

    var tab by remember { mutableStateOf(LibraryTab.LIKED) }
    var liked by remember { mutableStateOf(library.likedTracks()) }
    var recent by remember { mutableStateOf(library.recentTracks()) }
    var playlists by remember { mutableStateOf(library.playlists()) }
    var showCreate by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }

    val cache = container.cache
    val cachedIds by cache.cachedIds.collectAsStateWithLifecycle()
    // Everything that ever played is in "recent", so that is also our pool of
    // downloadable tracks — filter it down to the ones sitting on disk.
    val offlineTracks = recent.filter { it.id in cachedIds }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF14232B), JskColors.Background),
                    endY = 700f
                )
            ),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Your Library",
                    style = MaterialTheme.typography.headlineMedium,
                    color = JskColors.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(50))
                        .background(JskColors.SurfaceHigh)
                        .clickable { showCreate = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Add, "New playlist", tint = JskColors.TextPrimary)
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LibraryTab.entries.forEach { entry ->
                    val selected = entry == tab
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) JskColors.Accent else JskColors.SurfaceHigh)
                            .clickable {
                                tab = entry
                                // Re-read the store when switching tabs so counts stay current.
                                liked = library.likedTracks()
                                recent = library.recentTracks()
                                playlists = library.playlists()
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            entry.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) Color.Black else JskColors.TextPrimary
                        )
                    }
                }
            }
        }

        when (tab) {
            LibraryTab.LIKED -> {
                if (liked.isEmpty()) {
                    item {
                        EmptyState(
                            icon = Icons.Rounded.Favorite,
                            title = "No favourites yet",
                            message = "Tap the heart on any song to keep it here."
                        )
                    }
                } else {
                    item {
                        MiniPlayRow(
                            title = "Liked songs",
                            count = liked.size,
                            icon = { Icon(Icons.Rounded.Favorite, null, tint = JskColors.Accent) },
                            onPlay = { player.playTracks(liked, 0) }
                        )
                    }
                    itemsIndexed(liked, key = { _, track -> "liked-${track.id}" }) { index, track ->
                        TrackRow(
                            track = track,
                            isCurrent = playerState.current?.id == track.id,
                            isPlaying = playerState.isPlaying,
                            onClick = { player.playTracks(liked, index) },
                            trailing = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    LikeButton(track, library)
                                    TrackOverflow(track, library, player)
                                }
                            }
                        )
                    }
                }
            }

            LibraryTab.PLAYLISTS -> {
                if (playlists.isEmpty()) {
                    item {
                        EmptyState(
                            icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                            title = "No playlists yet",
                            message = "Create one with the + button, then add songs from any ⋮ menu."
                        )
                    }
                } else {
                    items(playlists, key = { "playlist-${it.id}" }) { playlist ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenUserPlaylist(playlist.id) }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CoverArt(
                                url = playlist.tracks.firstOrNull()?.imageUrl,
                                size = 56.dp,
                                corner = 8.dp
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    playlist.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = JskColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "${playlist.tracks.size} songs",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = JskColors.TextSecondary
                                )
                            }
                            if (playlist.tracks.isNotEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(50))
                                        .clickable { player.playTracks(playlist.tracks, 0) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Rounded.PlayArrow,
                                        "Play",
                                        tint = JskColors.Accent,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            LibraryTab.OFFLINE -> {
                if (offlineTracks.isEmpty()) {
                    item {
                        EmptyState(
                            icon = Icons.Rounded.DownloadDone,
                            title = "No offline songs yet",
                            message = "Songs you play are saved automatically. " +
                                "You can also use ⋮ → Download for offline."
                        )
                    }
                } else {
                    item {
                        MiniPlayRow(
                            title = "Available offline",
                            count = offlineTracks.size,
                            icon = { Icon(Icons.Rounded.DownloadDone, null, tint = JskColors.Accent) },
                            onPlay = { player.playTracks(offlineTracks, 0) }
                        )
                        Spacer(Modifier.height(4.dp))
                    }
                    itemsIndexed(offlineTracks) { index, track ->
                        TrackRow(
                            track = track,
                            isCurrent = playerState.current?.id == track.id,
                            isPlaying = playerState.isPlaying,
                            onClick = { player.playTracks(offlineTracks, index) },
                            trailing = { TrackOverflow(track, library, player) }
                        )
                    }
                }
            }

            LibraryTab.RECENT -> {
                if (recent.isEmpty()) {
                    item {
                        EmptyState(
                            icon = Icons.Rounded.History,
                            title = "Nothing played yet",
                            message = "Songs you play will show up here."
                        )
                    }
                } else {
                    item {
                        MiniPlayRow(
                            title = "Recently played",
                            count = recent.size,
                            icon = { Icon(Icons.Rounded.History, null, tint = JskColors.TextSecondary) },
                            onPlay = { player.playTracks(recent, 0) }
                        )
                        Spacer(Modifier.height(4.dp))
                    }
                    itemsIndexed(recent, key = { _, track -> "recent-${track.id}" }) { index, track ->
                        TrackRow(
                            track = track,
                            isCurrent = playerState.current?.id == track.id,
                            isPlaying = playerState.isPlaying,
                            onClick = { player.playTracks(recent, index) },
                            trailing = { TrackOverflow(track, library, player) }
                        )
                    }
                }
            }
        }

        item {
            Text(
                text = "JSK Music · no account needed · every feature free",
                style = MaterialTheme.typography.labelSmall,
                color = JskColors.TextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp)
            )
        }
    }

    if (showCreate) {
        AlertDialog(
            onDismissRequest = { showCreate = false },
            containerColor = JskColors.SurfaceHighest,
            title = { Text("New playlist", color = JskColors.TextPrimary) },
            text = {
                BasicTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    textStyle = TextStyle(color = JskColors.TextPrimary, fontSize = 15.sp),
                    cursorBrush = SolidColor(JskColors.Accent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(JskColors.SurfaceHigh)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    library.createPlaylist(newName)
                    newName = ""
                    playlists = library.playlists()
                    showCreate = false
                    tab = LibraryTab.PLAYLISTS
                }) { Text("Create", color = JskColors.Accent) }
            },
            dismissButton = {
                TextButton(onClick = { showCreate = false }) {
                    Text("Cancel", color = JskColors.TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun MiniPlayRow(
    title: String,
    count: Int,
    icon: @Composable () -> Unit,
    onPlay: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPlay)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(JskColors.SurfaceHigh),
            contentAlignment = Alignment.Center
        ) { icon() }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = JskColors.TextPrimary
            )
            Text(
                "$count songs",
                style = MaterialTheme.typography.bodySmall,
                color = JskColors.TextSecondary
            )
        }
        Icon(Icons.Rounded.PlayArrow, "Play", tint = JskColors.TextPrimary, modifier = Modifier.size(24.dp))
    }
}
