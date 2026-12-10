package com.ysp.player.core.model

enum class MediaType {
    VIDEO,
    AUDIO
}

enum class DownloadStatus {
    QUEUED,
    RUNNING,
    COMPLETED,
    FAILED,
    CANCELED
}

data class FormatOption(
    val id: String,
    val label: String,
    val subLabel: String,
    val container: String,
    val mediaType: MediaType,
    val formatSelector: String,
    val audioFormat: String? = null,
    val audioQuality: String? = null,
    val height: Int? = null,
    val estimatedSizeBytes: Long? = null
)

data class ExtractedMediaInfo(
    val sourceUrl: String,
    val title: String,
    val uploader: String,
    val durationSec: Long,
    val thumbnailUrl: String?,
    val extractor: String,
    val directVideoStreamUrl: String?,
    val directAudioStreamUrl: String?,
    val videoOptions: List<FormatOption>,
    val audioOptions: List<FormatOption>
)

data class SearchResultItem(
    val id: String,
    val title: String,
    val uploader: String,
    val durationSec: Long,
    val thumbnailUrl: String?,
    val webpageUrl: String,
    val viewCount: Long? = null
)

data class PlayableItem(
    val id: String,
    val title: String,
    val artist: String,
    val uri: String,
    val thumbnailUrl: String?,
    val mediaType: MediaType,
    val durationMs: Long = 0L,
    val isStream: Boolean = false,
    val sourceUrl: String? = null
)

enum class LinkKind {
    SINGLE_MEDIA,
    PURE_PLAYLIST,
    VIDEO_IN_PLAYLIST
}

data class PlaylistEntryItem(
    val id: String,
    val index: Int,
    val title: String,
    val uploader: String,
    val durationSec: Long,
    val thumbnailUrl: String?,
    val webpageUrl: String
)

data class ExtractedPlaylistInfo(
    val sourceUrl: String,
    val title: String,
    val uploader: String,
    val thumbnailUrl: String?,
    val entries: List<PlaylistEntryItem>
)

data class PlaylistEnqueueSummary(
    val enqueuedCount: Int,
    val skippedDuplicates: Int,
    val libraryPlaylistName: String?
)
