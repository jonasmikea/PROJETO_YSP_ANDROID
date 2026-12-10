package com.ysp.player.core.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.ysp.player.core.model.DownloadStatus
import com.ysp.player.core.model.MediaType

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey val id: String,
    val sourceUrl: String,
    val title: String,
    val uploader: String,
    val thumbnailUrl: String?,
    val mediaType: MediaType,
    val formatLabel: String,
    val formatSelector: String,
    val container: String,
    val audioFormat: String?,
    val audioQuality: String?,
    val status: DownloadStatus,
    val progress: Float = 0f,
    val etaSeconds: Long = -1L,
    val statusLine: String = "",
    val outputFilePath: String? = null,
    val fileSizeBytes: Long = 0L,
    val durationSec: Long = 0L,
    val errorMessage: String? = null,
    val playlistBatchId: String? = null,
    val playlistName: String? = null,
    val targetPlaylistId: Long? = null,
    val playlistPosition: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "media_items")
data class MediaEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val filePath: String,
    val contentUri: String?,
    val thumbnailUrl: String?,
    val mediaType: MediaType,
    val durationMs: Long,
    val fileSizeBytes: Long,
    val container: String,
    val sourceUrl: String?,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "playlist_items",
    primaryKeys = ["playlistId", "mediaId"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = MediaEntity::class,
            parentColumns = ["id"],
            childColumns = ["mediaId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("mediaId")]
)
data class PlaylistItemCrossRef(
    val playlistId: Long,
    val mediaId: String,
    val position: Int = 0,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "playback_history")
data class PlaybackHistoryEntity(
    @PrimaryKey val mediaId: String,
    val title: String,
    val artist: String,
    val uri: String,
    val thumbnailUrl: String?,
    val mediaType: MediaType,
    val isStream: Boolean,
    val sourceUrl: String?,
    val resumePositionMs: Long,
    val durationMs: Long,
    val lastPlayedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey val query: String,
    val timestamp: Long = System.currentTimeMillis()
)
