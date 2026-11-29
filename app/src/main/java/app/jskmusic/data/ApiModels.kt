package app.jskmusic.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * Raw DTOs mirroring the saavn API (https://saavnx.vercel.app/docs).
 *
 * The API is loose about shapes: search endpoints return `title` while song
 * endpoints return `name`, and `album` is sometimes an object and sometimes a
 * plain string. Everything that can vary is nullable with a default so a single
 * unexpected field never breaks a screen.
 */

@Serializable
data class Envelope<T>(
    val success: Boolean = false,
    val data: T? = null,
    val message: String? = null
)

@Serializable
data class PageDto<T>(
    val total: Int? = null,
    val start: Int? = null,
    val results: List<T> = emptyList()
)

@Serializable
data class ImageDto(
    val quality: String? = null,
    val url: String? = null
)

@Serializable
data class ArtistRefDto(
    val id: String? = null,
    val name: String? = null,
    val role: String? = null,
    val image: List<ImageDto> = emptyList(),
    val type: String? = null,
    val url: String? = null
)

@Serializable
data class ArtistsDto(
    val primary: List<ArtistRefDto> = emptyList(),
    val featured: List<ArtistRefDto> = emptyList(),
    val all: List<ArtistRefDto> = emptyList()
)

@Serializable
data class AlbumRefDto(
    val id: String? = null,
    val name: String? = null,
    val url: String? = null
)

@Serializable
data class DownloadUrlDto(
    val quality: String? = null,
    val url: String? = null
)

@Serializable
data class SongDto(
    val id: String = "",
    val name: String? = null,
    val title: String? = null,
    val type: String? = null,
    val year: JsonElement? = null,
    val releaseDate: String? = null,
    val duration: Int? = null,
    val label: String? = null,
    val explicitContent: Boolean = false,
    val playCount: Long? = null,
    val language: String? = null,
    val copyright: String? = null,
    val album: JsonElement? = null,
    val artists: ArtistsDto? = null,
    val primaryArtists: String? = null,
    val featuredArtists: String? = null,
    val singers: String? = null,
    val image: List<ImageDto> = emptyList(),
    val downloadUrl: List<DownloadUrlDto> = emptyList(),
    val url: String? = null
)

@Serializable
data class AlbumDto(
    val id: String = "",
    val name: String? = null,
    val title: String? = null,
    val description: String? = null,
    val year: JsonElement? = null,
    val songCount: Int? = null,
    val language: String? = null,
    val explicitContent: Boolean = false,
    val image: List<ImageDto> = emptyList(),
    val artists: ArtistsDto? = null,
    val primaryArtists: String? = null,
    val artist: String? = null,
    val songs: List<SongDto> = emptyList(),
    val url: String? = null
)

@Serializable
data class PlaylistDto(
    val id: String = "",
    val name: String? = null,
    val title: String? = null,
    val description: String? = null,
    val year: JsonElement? = null,
    val songCount: Int? = null,
    val language: String? = null,
    val explicitContent: Boolean = false,
    val image: List<ImageDto> = emptyList(),
    val songs: List<SongDto> = emptyList(),
    val artist: String? = null,
    val url: String? = null
)

@Serializable
data class PlaylistCardDto(
    val id: String = "",
    val title: String? = null,
    val name: String? = null,
    val subtitle: String? = null,
    val description: String? = null,
    val songCount: Int? = null,
    val language: String? = null,
    val image: List<ImageDto> = emptyList(),
    val url: String? = null
)

@Serializable
data class BioDto(
    val text: String? = null,
    val title: String? = null,
    val sequence: Int? = null
)

@Serializable
data class ArtistDto(
    val id: String = "",
    val name: String? = null,
    val title: String? = null,
    val description: String? = null,
    val followerCount: Long? = null,
    val fanCount: String? = null,
    val isVerified: Boolean = false,
    val dominantLanguage: String? = null,
    val dominantType: String? = null,
    val bio: List<BioDto> = emptyList(),
    val image: List<ImageDto> = emptyList(),
    val topSongs: List<SongDto> = emptyList(),
    val url: String? = null
)

@Serializable
data class ResultSectionDto<T>(
    val results: List<T> = emptyList(),
    val position: Int? = null
)

@Serializable
data class GlobalSearchDto(
    val topQuery: ResultSectionDto<ResultItemDto>? = null,
    val songs: ResultSectionDto<SongDto>? = null,
    val albums: ResultSectionDto<AlbumDto>? = null,
    val artists: ResultSectionDto<ArtistDto>? = null,
    val playlists: ResultSectionDto<PlaylistCardDto>? = null
)

@Serializable
data class ResultItemDto(
    val id: String = "",
    val title: String? = null,
    val name: String? = null,
    val type: String? = null,
    val description: String? = null,
    val image: List<ImageDto> = emptyList()
)

@Serializable
data class SongsPageDto(
    val total: Int? = null,
    val songs: List<SongDto>? = null
)

/** `/api/artists/{id}/albums` uses `albums`, not `results`. */
@Serializable
data class AlbumsPageDto(
    val total: Int? = null,
    val albums: List<AlbumDto>? = null
)
