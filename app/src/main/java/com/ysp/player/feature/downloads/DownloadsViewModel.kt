package com.ysp.player.feature.downloads

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ysp.player.core.database.DownloadEntity
import com.ysp.player.core.download.DownloadRepository
import com.ysp.player.core.model.PlayableItem
import com.ysp.player.core.player.PlayerController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class DownloadsViewModel @Inject constructor(
    private val downloadRepository: DownloadRepository,
    private val playerController: PlayerController
) : ViewModel() {

    val activeDownloads: StateFlow<List<DownloadEntity>> = downloadRepository.activeDownloads
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val completedDownloads: StateFlow<List<DownloadEntity>> = downloadRepository.completedDownloads
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun cancel(downloadId: String) {
        viewModelScope.launch { downloadRepository.cancelDownload(downloadId) }
    }

    fun retry(downloadId: String) {
        viewModelScope.launch { downloadRepository.retryDownload(downloadId) }
    }

    fun retryAllFailed() {
        viewModelScope.launch { downloadRepository.retryAllFailed() }
    }

    fun cancelAllActive() {
        viewModelScope.launch { downloadRepository.cancelAllActive() }
    }

    fun removeRecord(downloadId: String) {
        viewModelScope.launch { downloadRepository.removeDownloadRecord(downloadId) }
    }

    fun clearCompleted() {
        viewModelScope.launch { downloadRepository.clearCompletedRecords() }
    }

    fun playCompleted(item: DownloadEntity) {
        val uri = item.outputFilePath ?: return
        playerController.playItem(
            item = PlayableItem(
                id = item.id,
                title = item.title,
                artist = item.uploader,
                uri = uri,
                thumbnailUrl = item.thumbnailUrl,
                mediaType = item.mediaType,
                durationMs = item.durationSec * 1000L,
                isStream = false,
                sourceUrl = item.sourceUrl
            )
        )
    }
}
