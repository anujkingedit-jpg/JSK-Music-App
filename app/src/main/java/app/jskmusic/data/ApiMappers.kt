package app.jskmusic.data

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Helpers that translate the loose API payloads into stable app models. */

internal fun List<ImageDto>.bestImage(): String? =
    this.lastOrNull { !it.url.isNullOrBlank() }?.url
        ?: this.firstOrNull { !it.url.isNullOrBlank() }?.url

/**
 * Picks the requested quality, falling back to the next best available bitrate
 * so a missing variant never leaves a track unplayable.
 */
internal fun List<DownloadUrlDto>.bestStream(preferred: String = "320kbps"): String? {
    val all = listOf("320kbps", "160kbps", "96kbps", "48kbps", "12kbps")
    val start = all.indexOf(preferred).let { if (it < 0) 0 else it }
    for (q in all.drop(start) + all.take(start)) {
        this.firstOrNull { it.quality == q && !it.url.isNullOrBlank() }?.let { return it.url }
    }
    return this.lastOrNull { !it.url.isNullOrBlank() }?.url
}

/** The API sends some numbers as strings and vice versa, so read loosely. */
internal fun JsonElement?.asText(): String? = when (this) {
    is JsonPrimitive -> contentOrNull?.takeIf { it.isNotBlank() }
    else -> null
}

private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

/** `album` is an object on song endpoints but a plain string on search results. */
private fun JsonElement?.albumRef(): AlbumRefDto? {
    val obj = this as? JsonObject ?: return null
    return AlbumRefDto(
        id = obj.text("id"),
        name = obj.text("name"),
        url = obj.text("url")
    )
}

internal fun SongDto.toTrack(): Track {
    val albumObj = album.albumRef()

    val albumName = albumObj?.name?.takeIf { it.isNotBlank() }
        ?: (album as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    val primary = artists?.primary
        ?.mapNotNull { it.name?.trim() }
        ?.filter { it.isNotEmpty() }
        .orEmpty()

    val artistNames = when {
        primary.isNotEmpty() -> primary
        !primaryArtists.isNullOrBlank() -> primaryArtists.split(",").map { it.trim() }
        !singers.isNullOrBlank() -> singers.split(",").map { it.trim() }
        else -> emptyList()
    }

    val firstArtist = artists?.primary?.firstOrNull { !it.id.isNullOrBlank() }

    return Track(
        id = id,
        title = (name ?: title ?: "Unknown track").trim(),
        artists = artistNames.filter { it.isNotEmpty() }.distinct().joinToString(", "),
        album = albumName,
        albumId = albumObj?.id?.takeIf { it.isNotBlank() },
        artistId = firstArtist?.id,
        imageUrl = image.bestImage(),
        durationSec = duration ?: 0,
        language = language,
        year = year.asText(),
        streamUrl = downloadUrl.bestStream(),
        shareUrl = url?.takeIf { it.isNotBlank() }
    )
}

internal fun AlbumDto.toSummary(): AlbumSummary {
    val yearText = year.asText()
    return AlbumSummary(
        id = id,
        title = (title ?: name ?: "Unknown album").trim(),
        subtitle = listOfNotNull(
            artists?.primary
                ?.joinToString(", ") { it.name?.trim() ?: "" }
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: artist?.trim()?.takeIf { it.isNotBlank() }
                ?: primaryArtists?.trim()?.takeIf { it.isNotBlank() },
            yearText
        ).joinToString(" • "),
        imageUrl = image.bestImage(),
        year = yearText
    )
}

internal fun AlbumDto.toDetail(): AlbumDetail = AlbumDetail(
    id = id,
    title = (title ?: name ?: "Unknown album").trim(),
    subtitle = listOfNotNull(
        artists?.primary
            ?.joinToString(", ") { it.name?.trim() ?: "" }
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: primaryArtists?.trim()?.takeIf { it.isNotBlank() }
            ?: artist?.trim()?.takeIf { it.isNotBlank() },
        year.asText()
    ).filter { it.isNotBlank() }.joinToString(" • "),
    imageUrl = image.bestImage(),
    year = year.asText(),
    trackCount = songCount ?: songs.size,
    tracks = songs.map { it.toTrack() }
)

internal fun PlaylistDto.toSummary(): PlaylistSummary = PlaylistSummary(
    id = id,
    title = (title ?: name ?: "Playlist").trim(),
    subtitle = subtitleLine(),
    imageUrl = image.bestImage()
)

internal fun PlaylistDto.toDetail(): PlaylistDetail = PlaylistDetail(
    id = id,
    title = (title ?: name ?: "Playlist").trim(),
    subtitle = subtitleLine(),
    imageUrl = image.bestImage(),
    trackCount = songCount ?: songs.size,
    tracks = songs.map { it.toTrack() }
)

private fun PlaylistDto.subtitleLine(): String =
    description?.trim()?.takeIf { it.isNotBlank() }
        ?: songCount?.let { "$it songs" }
        ?: "JioSaavn playlist"

internal fun PlaylistCardDto.toSummary(): PlaylistSummary = PlaylistSummary(
    id = id,
    title = (title ?: name ?: "Playlist").trim(),
    subtitle = subtitle?.trim()?.takeIf { it.isNotBlank() }
        ?: description?.trim()?.takeIf { it.isNotBlank() }
        ?: songCount?.let { "$it songs" }
        ?: "JioSaavn playlist",
    imageUrl = image.bestImage()
)

internal fun ArtistDto.toSummary(): ArtistSummary = ArtistSummary(
    id = id,
    title = (title ?: name ?: "Artist").trim(),
    subtitle = description?.trim()?.takeIf { it.isNotBlank() } ?: "Artist",
    imageUrl = image.bestImage()
)

internal fun ArtistDto.toDetail(): ArtistDetail = ArtistDetail(
    id = id,
    name = (name ?: title ?: "Artist").trim(),
    imageUrl = image.bestImage(),
    followers = followerCount ?: fanCount?.toLongOrNull() ?: 0L,
    verified = isVerified,
    bio = bio.sortedBy { it.sequence ?: 0 }
        .joinToString("\n\n") { it.text?.trim().orEmpty() }
        .trim(),
    topTracks = topSongs.map { it.toTrack() }
)

internal fun ResultItemDto.toSummary(): ArtistSummary = ArtistSummary(
    id = id,
    title = (title ?: name ?: "").trim(),
    subtitle = description?.trim().orEmpty(),
    imageUrl = image.bestImage()
)
