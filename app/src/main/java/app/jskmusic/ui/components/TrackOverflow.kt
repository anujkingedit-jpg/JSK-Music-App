package app.jskmusic.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.jskmusic.data.LibraryStore
import app.jskmusic.ui.LocalAppContainer
import app.jskmusic.data.Track
import app.jskmusic.playback.PlayerController
import app.jskmusic.ui.theme.JskColors
import kotlinx.coroutines.launch

/** Favourite heart with optimistic local state. */
@Composable
fun LikeButton(
    track: Track,
    library: LibraryStore,
    modifier: Modifier = Modifier,
    tint: Color = JskColors.TextSecondary
) {
    var liked by remember(track.id) { mutableStateOf(library.isLiked(track.id)) }
    Box(
        modifier = modifier
            .size(36.dp)
            .clip(RoundedCornerShape(50))
            .clickable {
                liked = library.toggleLike(track)
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            contentDescription = if (liked) "Remove from favourites" else "Add to favourites",
            tint = if (liked) JskColors.Accent else tint,
            modifier = Modifier.size(19.dp)
        )
    }
}

/**
 * The "…" menu every track row gets: like, add to a playlist, queue it, or
 * drop it from a user playlist when [onRemove] is supplied.
 */
@Composable
fun TrackOverflow(
    track: Track,
    library: LibraryStore,
    player: PlayerController,
    onRemove: (() -> Unit)? = null,
    onToast: (String) -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val cache = LocalAppContainer.current.cache
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    var showPlaylistPicker by remember { mutableStateOf(false) }
    var showNewPlaylist by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }

    Box {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(50))
                .clickable { expanded = true },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Rounded.MoreVert,
                contentDescription = "Track options",
                tint = JskColors.TextSecondary,
                modifier = Modifier.size(20.dp)
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = JskColors.SurfaceHighest
        ) {
            val liked = library.isLiked(track.id)
            MenuEntry(
                icon = if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                label = if (liked) "Remove from favourites" else "Add to favourites"
            ) {
                expanded = false
                val nowLiked = library.toggleLike(track)
                onToast(if (nowLiked) "Added to favourites" else "Removed from favourites")
            }
            MenuEntry(Icons.AutoMirrored.Rounded.PlaylistAdd, "Add to playlist") {
                expanded = false
                showPlaylistPicker = true
            }
            MenuEntry(Icons.AutoMirrored.Rounded.QueueMusic, "Add to queue") {
                expanded = false
                player.addToQueue(track)
                onToast("Added to queue")
            }
            MenuEntry(
                icon = if (track.id in cache.cachedIds.value) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                label = if (track.id in cache.cachedIds.value) "Saved offline" else "Download for offline"
            ) {
                expanded = false
                if (track.id in cache.cachedIds.value) {
                    onToast("Already saved for offline")
                } else {
                    scope.launch {
                        val ok = player.download(track)
                        onToast(if (ok) "Downloaded for offline" else "Download failed — check connection")
                    }
                }
            }
            MenuEntry(
                icon = Icons.Rounded.GraphicEq,
                label = if (LocalAppContainer.current.settings.current.spatialEnabled)
                    "Turn 8D audio off" else "Play in 8D audio"
            ) {
                expanded = false
                val on = player.toggleSpatial()
                onToast(
                    if (on) "8D audio on — headphones recommended"
                    else "8D audio off"
                )
            }
            MenuEntry(Icons.Rounded.Radio, "Start song radio") {
                expanded = false
                player.startRadio(track)
                onToast("Radio started from \"${track.title}\"")
            }
            MenuEntry(Icons.Rounded.Share, "Share") {
                expanded = false
                shareTrack(context, track)
            }
            if (onRemove != null) {
                MenuEntry(Icons.Rounded.Delete, "Remove from this playlist") {
                    expanded = false
                    onRemove()
                }
            }
        }
    }

    if (showPlaylistPicker) {
        PlaylistPickerDialog(
            library = library,
            onDismiss = { showPlaylistPicker = false },
            onPick = { playlistId ->
                library.addToPlaylist(playlistId, track)
                showPlaylistPicker = false
                onToast("Added to playlist")
            },
            onCreateNew = {
                showPlaylistPicker = false
                showNewPlaylist = true
            }
        )
    }

    if (showNewPlaylist) {
        AlertDialog(
            onDismissRequest = { showNewPlaylist = false },
            containerColor = JskColors.SurfaceHighest,
            title = { Text("New playlist", color = JskColors.TextPrimary) },
            text = {
                BasicTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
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
                    val created = library.createPlaylist(newPlaylistName)
                    library.addToPlaylist(created.id, track)
                    newPlaylistName = ""
                    showNewPlaylist = false
                    onToast("Created \"${created.name}\"")
                }) { Text("Create", color = JskColors.Accent) }
            },
            dismissButton = {
                TextButton(onClick = { showNewPlaylist = false }) {
                    Text("Cancel", color = JskColors.TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun MenuEntry(icon: ImageVector, label: String, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label, color = JskColors.TextPrimary, style = MaterialTheme.typography.bodyMedium) },
        leadingIcon = { Icon(icon, contentDescription = null, tint = JskColors.TextSecondary, modifier = Modifier.size(20.dp)) },
        onClick = onClick
    )
}

@Composable
fun PlaylistPickerDialog(
    library: LibraryStore,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
    onCreateNew: () -> Unit
) {
    val playlists = remember { library.playlists() }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = JskColors.SurfaceHighest,
        title = { Text("Add to playlist", color = JskColors.TextPrimary) },
        text = {
            Column {
                if (playlists.isEmpty()) {
                    Text(
                        "You have no playlists yet.",
                        color = JskColors.TextSecondary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(8.dp))
                }
                LazyColumn(modifier = Modifier.height(if (playlists.size > 5) 280.dp else 60.dp)) {
                    items(playlists, key = { it.id }) { playlist ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onPick(playlist.id) }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.PlaylistAdd,
                                contentDescription = null,
                                tint = JskColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                playlist.name,
                                color = JskColors.TextPrimary,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onCreateNew) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Add, null, tint = JskColors.Accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("New playlist", color = JskColors.Accent, fontWeight = FontWeight.SemiBold)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = JskColors.TextSecondary) }
        }
    )
}

/**
 * Save a whole album / playlist / artist's tracks into a user playlist.
 * Wraps the picker so callers do not have to re-implement "create playlist".
 */
@Composable
fun PlaylistSaveDialog(
    library: LibraryStore,
    tracks: List<Track>,
    onDismiss: () -> Unit
) {
    var creating by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }

    if (!creating) {
        PlaylistPickerDialog(
            library = library,
            onDismiss = onDismiss,
            onPick = { playlistId ->
                tracks.forEach { library.addToPlaylist(playlistId, it) }
                onDismiss()
            },
            onCreateNew = { creating = true }
        )
    } else {
        AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = JskColors.SurfaceHighest,
            title = { Text("New playlist", color = JskColors.TextPrimary) },
            text = {
                BasicTextField(
                    value = name,
                    onValueChange = { name = it },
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
                    val created = library.createPlaylist(name)
                    tracks.forEach { library.addToPlaylist(created.id, it) }
                    name = ""
                    onDismiss()
                }) { Text("Create & save", color = JskColors.Accent) }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) { Text("Cancel", color = JskColors.TextSecondary) }
            }
        )
    }
}

/**
 * Shares a link to the song itself (the JioSaavn page) plus its title, rather
 * than just text, so the receiver can actually find the track.
 */
fun shareTrack(context: android.content.Context, track: Track) {
    val link = track.shareUrl
    val text = buildString {
        append(track.title)
        if (track.artists.isNotBlank()) append(" — ").append(track.artists)
        if (!link.isNullOrBlank()) append("\n").append(link)
        append("\n\nvia JSK Music")
    }
    val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(android.content.Intent.EXTRA_SUBJECT, track.title)
        putExtra(android.content.Intent.EXTRA_TEXT, text)
    }
    runCatching {
        context.startActivity(
            android.content.Intent.createChooser(intent, "Share \"${track.title}\"")
        )
    }
}
