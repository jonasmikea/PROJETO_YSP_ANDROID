package com.ysp.player.core.download

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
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
    private val youtubeDLEngine: YoutubeDLEngine
) {
    private val workManager: WorkManager by lazy { WorkManager.getInstance(context) }

    val allDownloads: Flow<List<DownloadEntity>> = downloadDao.observeAll()

    val activeDownloads: Flow<List<DownloadEntity>> = downloadDao.observeByStatuses(
        listOf(DownloadStatus.QUEUED, DownloadStatus.RUNNING, DownloadStatus.FAILED, DownloadStatus.CANCELED)
    )

    val completedDownloads: Flow<List<DownloadEntity>> = downloadDao.observeByStatuses(
        listOf(DownloadStatus.COMPLETED)
    )

    suspend fun enqueueDownload(info: ExtractedMediaInfo, option: FormatOption): String {
        val id = UUID.randomUUID().toString()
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
        scheduleSingleWorker(id, wifiOnly = false)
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
        val maxConcurrent = prefs.playlistMaxConcurrent.coerceIn(1, 2)

        val targetPlaylistId: Long? = if (createLibraryPlaylist) {
            val existing = playlistDao.findByName(playlistInfo.title)
            existing?.id ?: playlistDao.insertPlaylist(PlaylistEntity(name = playlistInfo.title))
        } else {
            null
        }

        val batchId = UUID.randomUUID().toString()
        val subfolderLabel = if (useSubfolder) playlistInfo.title else null
        val toEnqueue = mutableListOf<DownloadEntity>()
        var skippedDuplicates = 0

        for (entry in selectedEntries) {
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

            toEnqueue += DownloadEntity(
                id = UUID.randomUUID().toString(),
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
                playlistPosition = entry.index
            )
        }

        if (toEnqueue.isNotEmpty()) {
            downloadDao.upsertAll(toEnqueue)
            toEnqueue.forEachIndexed { idx, entity ->
                val lane = idx % maxConcurrent
                schedulePlaylistWorker(
                    downloadId = entity.id,
                    laneIndex = lane,
                    wifiOnly = wifiOnly
                )
            }
        }

        return PlaylistEnqueueSummary(
            enqueuedCount = toEnqueue.size,
            skippedDuplicates = skippedDuplicates,
            libraryPlaylistName = if (createLibraryPlaylist) playlistInfo.title else null
        )
    }

    suspend fun retryDownload(downloadId: String) {
        val existing = downloadDao.getById(downloadId) ?: return
        val prefs = preferencesRepository.preferencesFlow.first()
        val isPlaylist = existing.playlistBatchId != null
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
        if (isPlaylist) {
            schedulePlaylistWorker(downloadId, laneIndex = 0, wifiOnly = prefs.playlistWifiOnly)
        } else {
            scheduleSingleWorker(downloadId, wifiOnly = false)
        }
    }

    suspend fun retryAllFailed(): Int {
        val failed = downloadDao.getByStatuses(listOf(DownloadStatus.FAILED, DownloadStatus.CANCELED))
        if (failed.isEmpty()) return 0
        val prefs = preferencesRepository.preferencesFlow.first()
        val lanes = prefs.playlistMaxConcurrent.coerceIn(1, 2)
        failed.forEachIndexed { idx, item ->
            downloadDao.upsert(
                item.copy(
                    status = DownloadStatus.QUEUED,
                    progress = 0f,
                    etaSeconds = -1L,
                    statusLine = "Na fila...",
                    errorMessage = null,
                    updatedAt = System.currentTimeMillis()
                )
            )
            if (item.playlistBatchId != null) {
                schedulePlaylistWorker(item.id, laneIndex = idx % lanes, wifiOnly = prefs.playlistWifiOnly)
            } else {
                scheduleSingleWorker(item.id, wifiOnly = false)
            }
        }
        return failed.size
    }

    suspend fun cancelDownload(downloadId: String) {
        workManager.cancelAllWorkByTag(downloadId)
        workManager.cancelUniqueWork("${DownloadWorker.WORK_TAG_PREFIX}$downloadId")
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
        for (lane in 0..1) {
            workManager.cancelUniqueWork("$PLAYLIST_LANE_PREFIX$lane")
        }
        active.forEach { item ->
            workManager.cancelAllWorkByTag(item.id)
            workManager.cancelUniqueWork("${DownloadWorker.WORK_TAG_PREFIX}${item.id}")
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
        workManager.cancelAllWorkByTag(downloadId)
        workManager.cancelUniqueWork("${DownloadWorker.WORK_TAG_PREFIX}$downloadId")
        youtubeDLEngine.cancelProcess(downloadId)
        downloadDao.deleteById(downloadId)
    }

    suspend fun clearCompletedRecords() {
        downloadDao.clearCompleted()
    }

    private fun scheduleSingleWorker(downloadId: String, wifiOnly: Boolean) {
        val request = buildWorkRequest(downloadId, wifiOnly)
        workManager.enqueueUniqueWork(
            "${DownloadWorker.WORK_TAG_PREFIX}$downloadId",
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    private fun schedulePlaylistWorker(downloadId: String, laneIndex: Int, wifiOnly: Boolean) {
        val request = buildWorkRequest(downloadId, wifiOnly)
        workManager.enqueueUniqueWork(
            "$PLAYLIST_LANE_PREFIX$laneIndex",
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request
        )
    }

    private fun buildWorkRequest(downloadId: String, wifiOnly: Boolean) =
        OneTimeWorkRequestBuilder<DownloadWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(
                        if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
                    )
                    .build()
            )
            .setInputData(workDataOf(DownloadWorker.KEY_DOWNLOAD_ID to downloadId))
            .addTag(downloadId)
            .build()

    companion object {
        private const val PLAYLIST_LANE_PREFIX = "ysp_playlist_lane_"
    }
}
