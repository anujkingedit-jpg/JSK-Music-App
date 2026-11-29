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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jskmusic.data.SearchResults
import app.jskmusic.ui.LocalAppContainer
import app.jskmusic.ui.components.Chip
import app.jskmusic.ui.components.CoverArt
import app.jskmusic.ui.components.EmptyState
import app.jskmusic.ui.components.MediaCard
import app.jskmusic.ui.components.SectionHeader
import app.jskmusic.ui.components.TrackRow
import app.jskmusic.ui.theme.JskColors
import kotlinx.coroutines.delay

private val browseMoods = listOf(
    "Romantic", "Workout", "Chill", "Party", "Sad", "Lo-Fi",
    "Punjabi", "Tamil", "English", "Devotional", "Retro", "Indie"
)

@Composable
fun SearchScreen(
    initialQuery: String?,
    onBack: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit
) {
    val container = LocalAppContainer.current
    val player = container.player
    val playerState by player.state.collectAsStateWithLifecycle()

    var query by remember { mutableStateOf(initialQuery.orEmpty()) }
    var results by remember { mutableStateOf(SearchResults()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) {
        if (initialQuery.isNullOrBlank()) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    // Debounced search: one request per pause in typing.
    LaunchedEffect(query) {
        val q = query.trim()
        error = null
        if (q.length < 2) {
            results = SearchResults()
            loading = false
            return@LaunchedEffect
        }
        loading = true
        delay(350)
        runCatching { container.api.searchAll(q) }
            .onSuccess { results = it }
            .onFailure { error = it.message ?: "Something went wrong" }
        loading = false
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(JskColors.Background),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            SearchField(
                query = query,
                onQueryChange = {
                    query = it
                },
                onBack = onBack,
                focusRequester = focusRequester,
                onSubmit = { keyboard?.hide() }
            )
        }

        if (query.trim().length < 2) {
            item {
                Column(Modifier.padding(top = 8.dp)) {
                    SectionHeader(
                        "Browse all",
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(browseMoods) { mood ->
                            Chip(mood) { query = mood }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    CurrentLangHint()
                }
            }
            return@LazyColumn
        }

        when {
            loading && results.isEmpty -> item {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = JskColors.Accent, strokeWidth = 2.dp)
                }
            }

            error != null -> item {
                EmptyState(
                    title = "Search failed",
                    message = error ?: "Try again in a moment."
                )
            }

            results.isEmpty -> item {
                EmptyState(
                    title = "Nothing found",
                    message = "No results for \"${query.trim()}\". Try another spelling."
                )
            }

            else -> {
                if (results.artists.isNotEmpty()) {
                    item {
                        SectionHeader(
                            "Artists",
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(results.artists) { artist ->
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

                if (results.tracks.isNotEmpty()) {
                    item {
                        SectionHeader(
                            "Songs",
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                    items(results.tracks) { track ->
                        TrackRow(
                            track = track,
                            isCurrent = playerState.current?.id == track.id,
                            isPlaying = playerState.isPlaying,
                            onClick = {
                                keyboard?.hide()
                                player.playTracks(results.tracks, results.tracks.indexOf(track))
                            }
                        )
                    }
                }

                if (results.albums.isNotEmpty()) {
                    item {
                        SectionHeader(
                            "Albums",
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(results.albums) { album ->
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

                if (results.playlists.isNotEmpty()) {
                    item {
                        SectionHeader(
                            "Playlists",
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(results.playlists) { playlist ->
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
        }
    }
}

@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onBack: () -> Unit,
    focusRequester: FocusRequester,
    onSubmit: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(50))
                .clickable(onClick = onBack),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = JskColors.TextPrimary)
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .height(46.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(JskColors.SurfaceHigh)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Rounded.Search,
                contentDescription = null,
                tint = JskColors.TextSecondary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(
                        text = "Songs, artists, albums…",
                        style = MaterialTheme.typography.bodyLarge,
                        color = JskColors.TextSecondary
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        color = JskColors.TextPrimary,
                        fontSize = 15.sp
                    ),
                    cursorBrush = SolidColor(JskColors.Accent),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        imeAction = ImeAction.Search
                    ),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                        onSearch = { onSubmit() }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                )
            }
            if (query.isNotEmpty()) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "Clear",
                    tint = JskColors.TextSecondary,
                    modifier = Modifier
                        .size(20.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable { onQueryChange("") }
                )
            }
        }
    }
}

@Composable
private fun CurrentLangHint() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(JskColors.SurfaceHigh)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CoverArt(url = null, size = 40.dp, corner = 8.dp, circular = true)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(
                text = "Hindi, Punjabi, Tamil, English & more",
                style = MaterialTheme.typography.titleMedium,
                color = JskColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Powered by JioSaavn's catalogue",
                style = MaterialTheme.typography.bodySmall,
                color = JskColors.TextSecondary
            )
        }
    }
}
