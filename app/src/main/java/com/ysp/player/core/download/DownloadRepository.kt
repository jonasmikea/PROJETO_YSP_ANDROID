package com.ysp.player.core.download

import android.content.Context
import androidx.work.WorkManager
import com.ysp.player.core.database.DownloadDao
import com.ysp.player.core.database.DownloadEntity
import com.ysp.player.core.database.MediaDao
import com.ysp.player.core.database.PlaylistDao
import com.ysp.player.core.database.PlaylistEntity
import com.ysp.player.core.database.PlaylistItemCrossRef
import com.ysp.player.core.datastore.PreferencesRepository
import com.ysp.player.core.engine.YoutubeDLEngine
import com.ysp.player.core.model.DownloadStatus
import com.ysp.player.core.model.ExtractedMediaInfo
import com.ysp.player.core.model.ExtractedPlaylistInfo
import com.ysp.player.core.model.FormatOption
import com.ysp.player.core.model.PlaylistEnqueueSummary
import com.ysp.player.core.model.PlaylistEntryItem
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DownloadRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val downloadDao: DownloadDao,
    private val mediaDao: MediaDao,
    private val playlistDao: PlaylistDao,
    private val preferencesRepository: PreferencesRepository,
    private val youtubeDLEngine: YoutubeDLEngine,
    private val queueCoordinator: DownloadQueueCoordinator
) {
    private val workManager: WorkManager by lazy { WorkManager.getInstance(context) }

    val allDownloads: Flow<List<DownloadEntity>> = downloadDao.observeAll()

    val activeDownloads: Flow<List<DownloadEntity>> = downloadDao.observeByStatuses(
        listOf(DownloadStatus.QUEUED, DownloadStatus.RUNNING, DownloadStatus.FAILED, DownloadStatus.CANCELED)
    )

    val completedDownloads: Flow<List<DownloadEntity>> = downloadDao.observeByStatuses(
        listOf(DownloadStatus.COMPLETED)
    )

    suspend fun resumePendingQueueIfNeeded() {
        // If no active jobs exist in memory (fresh process after kill/reboot), requeue orphaned RUNNING tasks
        if (queueCoordinator.activeCount() == 0) {
            downloadDao.resetStuckRunningToQueued()
        }
        val queued = downloadDao.getQueuedOrdered()
        if (queued.isNotEmpty()) {
            startOrWakeService()
        }
    }

    suspend fun enqueueDownload(info: ExtractedMediaInfo, option: FormatOption): String {
        val id = UUID.randomUUID().toString()
        queueCoordinator.clearCanceled(id)
        val entity = DownloadEntity(
            id = id,
            sourceUrl = info.sourceUrl,
            title = info.title,
            uploader = info.uploader,
            thumbnailUrl = info.thumbnailUrl,
            mediaType = option.mediaType,
            formatLabel = option.label,
            formatSelector = option.formatSelector,
            container = option.container,
            audioFormat = option.audioFormat,
            audioQuality = option.audioQuality,
            status = DownloadStatus.QUEUED,
            progress = 0f,
            statusLine = "Na fila...",
            durationSec = info.durationSec
        )
        downloadDao.upsert(entity)
        startOrWakeService()
        return id
    }

    suspend fun enqueuePlaylistDownload(
        playlistInfo: ExtractedPlaylistInfo,
        selectedEntries: List<PlaylistEntryItem>,
        option: FormatOption,
        createLibraryPlaylist: Boolean,
        skipDuplicates: Boolean,
        useSubfolder: Boolean
    ): PlaylistEnqueueSummary {
        if (selectedEntries.isEmpty()) {
            return PlaylistEnqueueSummary(0, 0, null)
        }

        val prefs = preferencesRepository.preferencesFlow.first()
        val wifiOnly = prefs.playlistWifiOnly

        val targetPlaylistId: Long? = if (createLibraryPlaylist) {
            val existing = playlistDao.findByName(playlistInfo.title)
            existing?.id ?: playlistDao.insertPlaylist(PlaylistEntity(name = playlistInfo.title))
        } else {
            null
        }

        val batchId = UUID.randomUUID().toString()
        val baseTime = System.currentTimeMillis()
        val subfolderLabel = if (useSubfolder) playlistInfo.title else null
        val toEnqueue = mutableListOf<DownloadEntity>()
        var skippedDuplicates = 0

        for ((offset, entry) in selectedEntries.withIndex()) {
            if (skipDuplicates) {
                val existingMedia = mediaDao.findBySourceUrlAndType(entry.webpageUrl, option.mediaType)
                if (existingMedia != null) {
                    if (targetPlaylistId != null) {
                        playlistDao.addItemToPlaylist(
                            PlaylistItemCrossRef(
                                playlistId = targetPlaylistId,
                                mediaId = existingMedia.id,
                                position = entry.index
                            )
                        )
                    }
                    skippedDuplicates++
                    continue
                }
            }

            val id = UUID.randomUUID().toString()
            queueCoordinator.clearCanceled(id)
            toEnqueue += DownloadEntity(
                id = id,
                sourceUrl = entry.webpageUrl,
                title = entry.title,
                uploader = entry.uploader,
                thumbnailUrl = entry.thumbnailUrl,
                mediaType = option.mediaType,
                formatLabel = option.label,
                formatSelector = option.formatSelector,
                container = option.container,
                audioFormat = option.audioFormat,
                audioQuality = option.audioQuality,
                status = DownloadStatus.QUEUED,
                progress = 0f,
                statusLine = if (wifiOnly) "Aguardando Wi-Fi..." else "Na fila da playlist...",
                durationSec = entry.durationSec,
                playlistBatchId = batchId,
                playlistName = subfolderLabel ?: playlistInfo.title,
                targetPlaylistId = targetPlaylistId,
                playlistPosition = entry.index,
                createdAt = baseTime + offset
            )
        }

        if (toEnqueue.isNotEmpty()) {
            downloadDao.upsertAll(toEnqueue)
            startOrWakeService()
        }

        return PlaylistEnqueueSummary(
            enqueuedCount = toEnqueue.size,
            skippedDuplicates = skippedDuplicates,
            libraryPlaylistName = if (createLibraryPlaylist) playlistInfo.title else null
        )
    }

    suspend fun retryDownload(downloadId: String) {
        val existing = downloadDao.getById(downloadId) ?: return
        queueCoordinator.clearCanceled(downloadId)
        downloadDao.upsert(
            existing.copy(
                status = DownloadStatus.QUEUED,
                progress = 0f,
                etaSeconds = -1L,
                statusLine = "Na fila...",
                errorMessage = null,
                updatedAt = System.currentTimeMillis()
            )
        )
        startOrWakeService()
    }

    suspend fun retryAllFailed(): Int {
        val failed = downloadDao.getByStatuses(listOf(DownloadStatus.FAILED, DownloadStatus.CANCELED))
        if (failed.isEmpty()) return 0
        val now = System.currentTimeMillis()
        failed.forEachIndexed { idx, item ->
            queueCoordinator.clearCanceled(item.id)
            downloadDao.upsert(
                item.copy(
                    status = DownloadStatus.QUEUED,
                    progress = 0f,
                    etaSeconds = -1L,
                    statusLine = "Na fila...",
                    errorMessage = null,
                    updatedAt = now + idx
                )
            )
        }
        startOrWakeService()
        return failed.size
    }

    suspend fun cancelDownload(downloadId: String) {
        queueCoordinator.cancelOne(downloadId)
        cancelLegacyWork(downloadId)
        youtubeDLEngine.cancelProcess(downloadId)
        downloadDao.updateCompletion(
            id = downloadId,
            status = DownloadStatus.CANCELED,
            outputPath = null,
            fileSize = 0L,
            progress = 0f,
            errorMessage = "Cancelado pelo usuário"
        )
    }

    suspend fun cancelAllActive(): Int {
        val active = downloadDao.getByStatuses(listOf(DownloadStatus.QUEUED, DownloadStatus.RUNNING))
        if (active.isEmpty()) return 0
        queueCoordinator.cancelAll(active.map { it.id })
        for (lane in 0..1) {
            runCatching { workManager.cancelUniqueWork("$PLAYLIST_LANE_PREFIX$lane") }
        }
        active.forEach { item ->
            cancelLegacyWork(item.id)
            youtubeDLEngine.cancelProcess(item.id)
            downloadDao.updateCompletion(
                id = item.id,
                status = DownloadStatus.CANCELED,
                outputPath = null,
                fileSize = 0L,
                progress = 0f,
                errorMessage = "Cancelado em lote"
            )
        }
        return active.size
    }

    suspend fun removeDownloadRecord(downloadId: String) {
        queueCoordinator.cancelOne(downloadId)
        cancelLegacyWork(downloadId)
        youtubeDLEngine.cancelProcess(downloadId)
        downloadDao.deleteById(downloadId)
    }

    suspend fun clearCompletedRecords() {
        downloadDao.clearCompleted()
    }

    private fun startOrWakeService() {
        DownloadForegroundService.start(context)
        queueCoordinator.notifyQueueUpdated()
    }

    private fun cancelLegacyWork(downloadId: String) {
        runCatching {
            workManager.cancelAllWorkByTag(downloadId)
            workManager.cancelUniqueWork("${DownloadWorker.WORK_TAG_PREFIX}$downloadId")
        }
    }

    companion object {
        private const val PLAYLIST_LANE_PREFIX = "ysp_playlist_lane_"
    }
}
