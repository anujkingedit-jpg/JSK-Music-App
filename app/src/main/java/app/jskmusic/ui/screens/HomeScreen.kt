package app.jskmusic.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jskmusic.data.AlbumSummary
import app.jskmusic.data.PlaylistSummary
import app.jskmusic.data.Track
import app.jskmusic.playback.PlayerController
import app.jskmusic.ui.LocalAppContainer
import app.jskmusic.ui.components.CoverArt
import app.jskmusic.ui.components.MediaCard
import app.jskmusic.ui.components.SectionHeader
import app.jskmusic.ui.components.SectionSpacing
import app.jskmusic.ui.components.SkeletonList
import app.jskmusic.ui.components.TrackRow
import app.jskmusic.ui.theme.JskColors
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * Home is built from editorial-style shelves. The API has no "trending"
 * endpoint, so the shelves are curated queries over JioSaavn's catalogue plus
 * the user's own recent listening.
 */
private data class Shelf(val title: String, val query: String)

private val shelves = listOf(
    Shelf("Bollywood Hits", "hindi hits"),
    Shelf("Lo-Fi & Chill", "lofi chill"),
    Shelf("Punjabi Bangers", "punjabi hits"),
    Shelf("Romantic", "romantic love songs"),
    Shelf("Workout", "workout gym energy"),
    Shelf("English Top", "english pop hits"),
    Shelf("Indie India", "indie india"),
    Shelf("90s Nostalgia", "90s hindi songs"),
    Shelf("Tamil Melody", "tamil melody hits"),
    Shelf("Party Night", "party dance hits")
)

private val quickAlbumQueries = listOf("latest hindi albums", "top albums", "new releases")
private val artistQueries = listOf("arijit singh", "shreya ghoshal", "diljit dosanjh", "pritam", "ed sheeran", "anirudh")

@Composable
fun HomeScreen(
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenPlayer: () -> Unit
) {
    val container = LocalAppContainer.current
    val player = container.player
    val library = container.library

    val playerState by player.state.collectAsStateWithLifecycle()

    var trending by remember { mutableStateOf<List<Track>>(emptyList()) }
    var albums by remember { mutableStateOf<List<AlbumSummary>>(emptyList()) }
    var artists by remember { mutableStateOf<List<app.jskmusic.data.ArtistSummary>>(emptyList()) }
    var shelfData by remember { mutableStateOf<Map<String, List<Track>>>(emptyMap()) }
    var playlists by remember { mutableStateOf<List<PlaylistSummary>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var reloadToken by remember { mutableStateOf(0) }

    LaunchedEffect(reloadToken) {
        loading = true
        failed = false
        runCatching {
            coroutineScope {
                val trendingDeferred = async { container.api.searchSongs("top hits 2025", limit = 20) }
                val albumsDeferred = async {
                    container.api.searchAlbums(quickAlbumQueries.random(), limit = 20)
                }
                val artistsDeferred = async {
                    container.api.searchArtists(artistQueries.random(), limit = 20)
                }
                val playlistsDeferred = async {
                    container.api.searchPlaylists("mood", limit = 20)
                }
                val shelvesDeferred = async {
                    shelves.take(6).map { shelf ->
                        shelf.title to runCatching {
                            container.api.searchSongs(shelf.query, limit = 12)
                        }.getOrDefault(emptyList())
                    }.toMap()
                }
                trending = trendingDeferred.await()
                albums = albumsDeferred.await()
                artists = artistsDeferred.await()
                playlists = playlistsDeferred.await()
                shelfData = shelvesDeferred.await()
            }
        }.onFailure { failed = true }
        loading = false
    }

    fun playAll(tracks: List<Track>, index: Int = 0) {
        player.playTracks(tracks, index)
        onOpenPlayer()
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF0E3B24), JskColors.Background),
                    endY = 900f
                )
            ),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            Column(Modifier.statusBarsPadding()) {
                HomeHeader(onOpenSearch = onOpenSearch)
            }
        }

        if (loading) {
            item { SkeletonList(rows = 8, modifier = Modifier.padding(top = 16.dp)) }
        } else if (failed) {
            item {
                RetryRow(
                    onRetry = {
                        failed = false
                        loading = true
                        reloadToken++
                    }
                )
            }
        } else {
            if (trending.isNotEmpty()) {
                item {
                    Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        ShuffleHero(
                            trending = trending,
                            isPlaying = playerState.isPlaying,
                            onPlay = { playAll(trending.shuffled()) }
                        )
                    }
                }
                item {
                    Column {
                        SectionHeader("Trending now", modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                        trending.take(8).forEach { track ->
                            TrackRow(
                                track = track,
                                isCurrent = playerState.current?.id == track.id,
                                isPlaying = playerState.isPlaying,
                                onClick = { playAll(trending, trending.indexOf(track)) }
                            )
                        }
                    }
                }
            }

            val recent = library.recentTracks()
            if (recent.isNotEmpty()) {
                item {
                    Column(Modifier.padding(top = SectionSpacing)) {
                        SectionHeader("Jump back in", modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            recent.take(2).forEach { track ->
                                RecentCard(
                                    track = track,
                                    modifier = Modifier.weight(1f)
                                ) { playAll(listOf(track)) }
                            }
                        }
                    }
                }
            }

            if (albums.isNotEmpty()) {
                item {
                    Column(Modifier.padding(top = SectionSpacing)) {
                        SectionHeader("Popular albums", modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(albums) { album ->
                                MediaCard(
                                    title = album.title,
                                    subtitle = album.subtitle,
                                    imageUrl = album.imageUrl,
                                    onClick = { onOpenAlbum(album.id) }
                                )
                            }
                        }
                    }
                }
            }

            if (artists.isNotEmpty()) {
                item {
                    Column(Modifier.padding(top = SectionSpacing)) {
                        SectionHeader("Artists for you", modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(artists) { artist ->
                                MediaCard(
                                    title = artist.title,
                                    subtitle = "Artist",
                                    imageUrl = artist.imageUrl,
                                    circular = true,
                                    onClick = { onOpenArtist(artist.id) }
                                )
                            }
                        }
                    }
                }
            }

            if (playlists.isNotEmpty()) {
                item {
                    Column(Modifier.padding(top = SectionSpacing)) {
                        SectionHeader("Playlists", modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(playlists) { playlist ->
                                MediaCard(
                                    title = playlist.title,
                                    subtitle = playlist.subtitle,
                                    imageUrl = playlist.imageUrl,
                                    onClick = { onOpenPlaylist(playlist.id) }
                                )
                            }
                        }
                    }
                }
            }

            // Extra shelves, each a horizontal carousel of playable tracks.
            shelves.take(6).forEach { shelf ->
                val tracks = shelfData[shelf.title].orEmpty()
                if (tracks.isNotEmpty()) {
                    item(key = "shelf-${shelf.title}") {
                        Column(Modifier.padding(top = SectionSpacing)) {
                            SectionHeader(
                                shelf.title,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(tracks) { track ->
                                    TrackCard(track) { playAll(tracks, tracks.indexOf(track)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeHeader(onOpenSearch: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = "JSK",
                style = MaterialTheme.typography.displaySmall,
                color = JskColors.Accent,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-1).sp
            )
            Text(
                text = "Unlimited music. Free forever.",
                style = MaterialTheme.typography.bodySmall,
                color = JskColors.TextSecondary
            )
        }
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(50))
                .background(JskColors.SurfaceHigh)
                .clickable(onClick = onOpenSearch),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.Search, "Search", tint = JskColors.TextPrimary)
        }
    }
}

@Composable
private fun ShuffleHero(trending: List<Track>, isPlaying: Boolean, onPlay: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(JskColors.SurfaceHigh)
            .clickable(onClick = onPlay)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CoverArt(url = trending.firstOrNull()?.imageUrl, size = 64.dp, corner = 10.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = "Shuffle the charts",
                style = MaterialTheme.typography.titleMedium,
                color = JskColors.TextPrimary
            )
            Text(
                text = "A random mix from today's top songs",
                style = MaterialTheme.typography.bodySmall,
                color = JskColors.TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(50))
                .background(JskColors.Accent),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = "Play",
                tint = Color.Black,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

@Composable
private fun RecentCard(track: Track, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier = modifier
            .height(56.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(JskColors.SurfaceHigh)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CoverArt(url = track.imageUrl, size = 56.dp, corner = 8.dp)
        Spacer(Modifier.width(8.dp))
        Text(
            text = track.title,
            style = MaterialTheme.typography.titleMedium,
            color = JskColors.TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp)
        )
    }
}

@Composable
private fun TrackCard(track: Track, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(130.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        CoverArt(url = track.imageUrl, size = 130.dp, corner = 10.dp)
        Spacer(Modifier.height(6.dp))
        Text(
            text = track.title,
            style = MaterialTheme.typography.titleMedium,
            color = JskColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = track.artists.ifBlank { "Unknown artist" },
            style = MaterialTheme.typography.bodySmall,
            color = JskColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun RetryRow(onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Can't reach the music service",
            style = MaterialTheme.typography.titleMedium,
            color = JskColors.TextPrimary
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Check your connection and try again.",
            style = MaterialTheme.typography.bodySmall,
            color = JskColors.TextSecondary
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = "Retry",
            style = MaterialTheme.typography.labelLarge,
            color = JskColors.Accent,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(JskColors.SurfaceHigh)
                .clickable(onClick = onRetry)
                .padding(horizontal = 20.dp, vertical = 8.dp)
        )
    }
}
