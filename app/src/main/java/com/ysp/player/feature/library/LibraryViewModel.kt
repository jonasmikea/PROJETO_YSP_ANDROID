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
import com.ysp.player.core.media.DeviceAudioFilter
import com.ysp.player.core.media.DeviceAudioScanner
import com.ysp.player.core.media.DeviceAudioTrack
import com.ysp.player.core.model.MediaType
import com.ysp.player.core.model.PlayableItem
import com.ysp.player.core.player.PlayerController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class AudioSourceFilter {
    ALL,
    YSP_ONLY,
    DEVICE_ONLY
}

data class LibraryAudioItem(
    val media: MediaEntity,
    val isDeviceLocal: Boolean,
    val folderName: String? = null
)

data class AudioLibraryUiState(
    val displayedAudios: List<LibraryAudioItem> = emptyList(),
    val totalCount: Int = 0,
    val yspCount: Int = 0,
    val deviceCount: Int = 0,
    val filter: AudioSourceFilter = AudioSourceFilter.ALL,
    val searchQuery: String = "",
    val hasAudioPermission: Boolean = false,
    val isScanningDeviceAudio: Boolean = false
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val mediaDao: MediaDao,
    private val playlistDao: PlaylistDao,
    private val historyDao: PlaybackHistoryDao,
    private val storageHelper: MediaStorageHelper,
    private val deviceAudioScanner: DeviceAudioScanner,
    private val playerController: PlayerController
) : ViewModel() {

    val videos: StateFlow<List<MediaEntity>> = mediaDao.observeByType(MediaType.VIDEO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val yspAudiosFlow = mediaDao.observeByType(MediaType.AUDIO)
        .map { list -> list.filter { it.sourceUrl != DeviceAudioFilter.DEVICE_LOCAL_SOURCE_TAG } }

    private val _deviceAudios = MutableStateFlow<List<DeviceAudioTrack>>(emptyList())
    private val _hasAudioPermission = MutableStateFlow(deviceAudioScanner.hasAudioPermission())
    private val _isScanningDeviceAudio = MutableStateFlow(false)
    private val _audioFilter = MutableStateFlow(AudioSourceFilter.ALL)
    private val _audioSearchQuery = MutableStateFlow("")

    private val combinedAudiosFlow = combine(yspAudiosFlow, _deviceAudios) { yspList, deviceList ->
        val uniqueDevice = DeviceAudioFilter.deduplicateAgainstRoom(deviceList, yspList)
        val yspItems = yspList.map { LibraryAudioItem(media = it, isDeviceLocal = false, folderName = null) }
        val deviceItems = uniqueDevice.map {
            LibraryAudioItem(media = it.media, isDeviceLocal = true, folderName = it.folderName)
        }
        Triple(yspItems, deviceItems, (yspItems + deviceItems).sortedByDescending { it.media.addedAt })
    }

    val audioUiState: StateFlow<AudioLibraryUiState> = combine(
        combinedAudiosFlow,
        _audioFilter,
        _audioSearchQuery,
        _hasAudioPermission,
        _isScanningDeviceAudio
    ) { (yspItems, deviceItems, allItems), filter, query, hasPerm, isScanning ->
        val sourceFiltered = when (filter) {
            AudioSourceFilter.ALL -> allItems
            AudioSourceFilter.YSP_ONLY -> yspItems
            AudioSourceFilter.DEVICE_ONLY -> deviceItems
        }
        val q = query.trim().lowercase()
        val finalItems = if (q.isBlank()) {
            sourceFiltered
        } else {
            sourceFiltered.filter { item ->
                item.media.title.lowercase().contains(q) ||
                    item.media.artist.lowercase().contains(q) ||
                    (item.folderName?.lowercase()?.contains(q) == true)
            }
        }
        AudioLibraryUiState(
            displayedAudios = finalItems,
            totalCount = allItems.size,
            yspCount = yspItems.size,
            deviceCount = deviceItems.size,
            filter = filter,
            searchQuery = query,
            hasAudioPermission = hasPerm,
            isScanningDeviceAudio = isScanning
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        AudioLibraryUiState(hasAudioPermission = deviceAudioScanner.hasAudioPermission())
    )

    val playlists: StateFlow<List<PlaylistWithMedia>> = playlistDao.observePlaylistsWithMedia()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val history: StateFlow<List<PlaybackHistoryEntity>> = historyDao.observeHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var hasScannedOnce = false

    init {
        if (_hasAudioPermission.value) {
            scanDeviceAudio()
        }
    }

    fun requiredAudioPermission(): String = deviceAudioScanner.requiredPermission()

    fun refreshAudioPermissionAndScan(force: Boolean = false) {
        val granted = deviceAudioScanner.hasAudioPermission()
        _hasAudioPermission.value = granted
        if (!granted) {
            _deviceAudios.value = emptyList()
            hasScannedOnce = false
            return
        }
        if (force || !hasScannedOnce) {
            scanDeviceAudio()
        }
    }

    fun scanDeviceAudio() {
        if (_isScanningDeviceAudio.value) return
        if (!deviceAudioScanner.hasAudioPermission()) {
            _hasAudioPermission.value = false
            return
        }
        viewModelScope.launch {
            _isScanningDeviceAudio.value = true
            try {
                _deviceAudios.value = deviceAudioScanner.scanDeviceAudio()
                hasScannedOnce = true
            } finally {
                _isScanningDeviceAudio.value = false
            }
        }
    }

    fun setAudioFilter(filter: AudioSourceFilter) {
        _audioFilter.value = filter
    }

    fun setAudioSearchQuery(query: String) {
        _audioSearchQuery.value = query
    }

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

    fun playAudioItems(
        startItem: LibraryAudioItem?,
        list: List<LibraryAudioItem>,
        shuffle: Boolean = false
    ) {
        if (list.isEmpty()) return
        val ordered = if (shuffle) list.shuffled() else list
        val target = if (shuffle) ordered.first() else (startItem ?: ordered.first())
        val queue = ordered.map { it.media.toPlayable() }
        playerController.playItem(
            item = target.media.toPlayable(),
            queue = queue,
            openFullPlayer = true,
            forceAudioOnly = true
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
        if (media.sourceUrl == DeviceAudioFilter.DEVICE_LOCAL_SOURCE_TAG) {
            // Never delete user-owned external device audio files directly
            return
        }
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

    fun addMediaToPlaylist(playlistId: Long, media: MediaEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            if (mediaDao.getById(media.id) == null) {
                mediaDao.upsert(media)
            }
            playlistDao.addItemToPlaylist(
                PlaylistItemCrossRef(playlistId = playlistId, mediaId = media.id)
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
