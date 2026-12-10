package com.ysp.player.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ysp.player.core.database.MediaDao
import com.ysp.player.core.database.MediaEntity
import com.ysp.player.core.database.PlaybackHistoryDao
import com.ysp.player.core.database.PlaybackHistoryEntity
import com.ysp.player.core.database.PlaylistDao
import com.ysp.player.core.database.PlaylistEntity
import com.ysp.player.core.database.PlaylistItemCrossRef
import com.ysp.player.core.database.PlaylistWithMedia
import com.ysp.player.core.download.MediaStorageHelper
import com.ysp.player.core.model.MediaType
import com.ysp.player.core.model.PlayableItem
import com.ysp.player.core.player.PlayerController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val mediaDao: MediaDao,
    private val playlistDao: PlaylistDao,
    private val historyDao: PlaybackHistoryDao,
    private val storageHelper: MediaStorageHelper,
    private val playerController: PlayerController
) : ViewModel() {

    val videos: StateFlow<List<MediaEntity>> = mediaDao.observeByType(MediaType.VIDEO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val audios: StateFlow<List<MediaEntity>> = mediaDao.observeByType(MediaType.AUDIO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val playlists: StateFlow<List<PlaylistWithMedia>> = playlistDao.observePlaylistsWithMedia()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val history: StateFlow<List<PlaybackHistoryEntity>> = historyDao.observeHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun playMedia(
        item: MediaEntity,
        list: List<MediaEntity>,
        forceAudioOnly: Boolean = item.mediaType == MediaType.AUDIO
    ) {
        val queue = list.map { it.toPlayable() }
        playerController.playItem(
            item = item.toPlayable(),
            queue = queue,
            openFullPlayer = true,
            forceAudioOnly = forceAudioOnly
        )
    }

    fun playPlaylist(playlist: PlaylistWithMedia, startIndex: Int = 0) {
        if (playlist.items.isEmpty()) return
        val queue = playlist.items.map { it.toPlayable() }
        val start = queue.getOrElse(startIndex) { queue.first() }
        playerController.playItem(
            item = start,
            queue = queue,
            openFullPlayer = true,
            forceAudioOnly = start.mediaType == MediaType.AUDIO
        )
    }

    fun resumeHistoryItem(entry: PlaybackHistoryEntity, onReinspectStream: (String) -> Unit) {
        if (entry.isStream && !entry.sourceUrl.isNullOrBlank()) {
            // Stream URLs from YouTube expire after a few hours; re-inspect cleanly for fresh stream/download
            onReinspectStream(entry.sourceUrl)
            return
        }
        playerController.playItem(
            item = PlayableItem(
                id = entry.mediaId,
                title = entry.title,
                artist = entry.artist,
                uri = entry.uri,
                thumbnailUrl = entry.thumbnailUrl,
                mediaType = entry.mediaType,
                durationMs = entry.durationMs,
                isStream = entry.isStream,
                sourceUrl = entry.sourceUrl
            ),
            startPositionMs = entry.resumePositionMs
        )
    }

    fun deleteMedia(media: MediaEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            storageHelper.deleteMediaBackingFile(media.filePath, media.contentUri)
            mediaDao.deleteById(media.id)
        }
    }

    fun createPlaylist(name: String) {
        val clean = name.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            playlistDao.insertPlaylist(PlaylistEntity(name = clean))
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            playlistDao.deletePlaylist(playlistId)
        }
    }

    fun addMediaToPlaylist(playlistId: Long, mediaId: String) {
        viewModelScope.launch {
            playlistDao.addItemToPlaylist(
                PlaylistItemCrossRef(playlistId = playlistId, mediaId = mediaId)
            )
        }
    }

    fun removeMediaFromPlaylist(playlistId: Long, mediaId: String) {
        viewModelScope.launch {
            playlistDao.removeItemFromPlaylist(playlistId, mediaId)
        }
    }

    fun clearHistory() {
        viewModelScope.launch { historyDao.clearAll() }
    }

    fun removeHistoryItem(mediaId: String) {
        viewModelScope.launch { historyDao.deleteById(mediaId) }
    }

    private fun MediaEntity.toPlayable(): PlayableItem = PlayableItem(
        id = id,
        title = title,
        artist = artist,
        uri = contentUri ?: filePath,
        thumbnailUrl = thumbnailUrl,
        mediaType = mediaType,
        durationMs = durationMs,
        isStream = false,
        sourceUrl = sourceUrl
    )
}
