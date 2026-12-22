package com.ysp.player.feature.downloadsheet

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ysp.player.core.download.DownloadRepository
import com.ysp.player.core.engine.SpotifyResolver
import com.ysp.player.core.engine.UrlDetector
import com.ysp.player.core.engine.YoutubeDLEngine
import com.ysp.player.core.model.ExtractedMediaInfo
import com.ysp.player.core.model.ExtractedPlaylistInfo
import com.ysp.player.core.model.FormatOption
import com.ysp.player.core.model.LinkKind
import com.ysp.player.core.model.MediaType
import com.ysp.player.core.model.PlayableItem
import com.ysp.player.core.model.PlaylistEntryItem
import com.ysp.player.core.player.PlayerController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface DownloadSheetState {
    data object Hidden : DownloadSheetState
    data class HybridChoice(val videoUrl: String, val playlistUrl: String) : DownloadSheetState
    data class Loading(val url: String, val isPlaylist: Boolean = false) : DownloadSheetState
    data class Ready(val info: ExtractedMediaInfo) : DownloadSheetState
    data class PlaylistReady(val playlist: ExtractedPlaylistInfo) : DownloadSheetState
    data class Error(val url: String, val message: String, val isPlaylist: Boolean = false) : DownloadSheetState
}

@HiltViewModel
class DownloadSheetViewModel @Inject constructor(
    private val youtubeDLEngine: YoutubeDLEngine,
    private val downloadRepository: DownloadRepository,
    private val playerController: PlayerController
) : ViewModel() {

    private val _state = MutableStateFlow<DownloadSheetState>(DownloadSheetState.Hidden)
    val state: StateFlow<DownloadSheetState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private var activeJob: Job? = null

    fun inspectUrl(url: String) {
        val trimmed = url.trim()
        if (trimmed.isBlank()) return
        if (SpotifyResolver.isShortSpotifyUrl(trimmed)) {
            activeJob?.cancel()
            _state.value = DownloadSheetState.Loading(trimmed, isPlaylist = false)
            activeJob = viewModelScope.launch {
                val resolved = SpotifyResolver.resolveCanonicalUrl(trimmed)
                when (UrlDetector.classifyUrl(resolved)) {
                    LinkKind.PURE_PLAYLIST -> inspectPlaylist(resolved)
                    else -> inspectSingleMedia(resolved)
                }
            }
            return
        }
        when (UrlDetector.classifyUrl(trimmed)) {
            LinkKind.PURE_PLAYLIST -> inspectPlaylist(trimmed)
            LinkKind.VIDEO_IN_PLAYLIST -> {
                activeJob?.cancel()
                _state.value = DownloadSheetState.HybridChoice(
                    videoUrl = trimmed,
                    playlistUrl = UrlDetector.toCanonicalPlaylistUrl(trimmed)
                )
            }
            LinkKind.SINGLE_MEDIA -> inspectSingleMedia(trimmed)
        }
    }

    fun inspectSingleMedia(url: String) {
        val trimmed = url.trim()
        if (trimmed.isBlank()) return
        activeJob?.cancel()
        _state.value = DownloadSheetState.Loading(trimmed, isPlaylist = false)
        activeJob = viewModelScope.launch {
            val result = youtubeDLEngine.extractMediaInfo(trimmed)
            result.fold(
                onSuccess = { info ->
                    _state.value = DownloadSheetState.Ready(info)
                },
                onFailure = { err ->
                    _state.value = DownloadSheetState.Error(
                        url = trimmed,
                        message = YoutubeDLEngine.extractCleanError(err.message),
                        isPlaylist = false
                    )
                }
            )
        }
    }

    fun inspectPlaylist(url: String) {
        val trimmed = url.trim()
        if (trimmed.isBlank()) return
        activeJob?.cancel()
        _state.value = DownloadSheetState.Loading(trimmed, isPlaylist = true)
        activeJob = viewModelScope.launch {
            val result = youtubeDLEngine.extractPlaylistInfo(trimmed)
            result.fold(
                onSuccess = { playlist ->
                    _state.value = DownloadSheetState.PlaylistReady(playlist)
                },
                onFailure = { err ->
                    _state.value = DownloadSheetState.Error(
                        url = trimmed,
                        message = YoutubeDLEngine.extractCleanError(err.message),
                        isPlaylist = true
                    )
                }
            )
        }
    }

    fun startDownload(info: ExtractedMediaInfo, option: FormatOption) {
        viewModelScope.launch {
            downloadRepository.enqueueDownload(info, option)
            _messages.tryEmit("Download iniciado: ${info.title} (${option.label})")
            dismiss()
        }
    }

    fun startPlaylistDownload(
        playlist: ExtractedPlaylistInfo,
        selectedEntries: List<PlaylistEntryItem>,
        option: FormatOption,
        createLibraryPlaylist: Boolean,
        skipDuplicates: Boolean,
        useSubfolder: Boolean
    ) {
        if (selectedEntries.isEmpty()) return
        viewModelScope.launch {
            val summary = downloadRepository.enqueuePlaylistDownload(
                playlistInfo = playlist,
                selectedEntries = selectedEntries,
                option = option,
                createLibraryPlaylist = createLibraryPlaylist,
                skipDuplicates = skipDuplicates,
                useSubfolder = useSubfolder
            )
            val msg = buildString {
                if (summary.enqueuedCount > 0) {
                    append("${summary.enqueuedCount} itens da playlist na fila (${option.label})")
                } else {
                    append("Todos os itens já estavam na Biblioteca")
                }
                if (summary.skippedDuplicates > 0) {
                    append(" · ${summary.skippedDuplicates} já baixados")
                }
                if (!summary.libraryPlaylistName.isNullOrBlank()) {
                    append(" · Playlist \"${summary.libraryPlaylistName}\" pronta")
                }
            }
            _messages.tryEmit(msg)
            dismiss()
        }
    }

    fun streamNow(info: ExtractedMediaInfo, audioOnly: Boolean) {
        val streamUrl = if (audioOnly) {
            info.directAudioStreamUrl ?: info.directVideoStreamUrl
        } else {
            info.directVideoStreamUrl ?: info.directAudioStreamUrl
        }

        if (streamUrl.isNullOrBlank()) {
            _messages.tryEmit("Stream direto indisponível para este link. Tente baixar.")
            return
        }

        val item = PlayableItem(
            id = "stream_${info.sourceUrl.hashCode()}",
            title = info.title,
            artist = info.uploader,
            uri = streamUrl,
            thumbnailUrl = info.thumbnailUrl,
            mediaType = if (audioOnly) MediaType.AUDIO else MediaType.VIDEO,
            durationMs = info.durationSec * 1000L,
            isStream = true,
            sourceUrl = info.sourceUrl
        )
        playerController.playItem(
            item = item,
            openFullPlayer = true,
            forceAudioOnly = audioOnly
        )
        dismiss()
    }

    fun dismiss() {
        activeJob?.cancel()
        _state.value = DownloadSheetState.Hidden
    }
}
