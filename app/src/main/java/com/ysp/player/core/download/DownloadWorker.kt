package com.ysp.player.core.download

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.ysp.player.MainActivity
import com.ysp.player.R
import com.ysp.player.core.database.DownloadDao
import com.ysp.player.core.database.MediaDao
import com.ysp.player.core.database.MediaEntity
import com.ysp.player.core.database.PlaylistDao
import com.ysp.player.core.database.PlaylistItemCrossRef
import com.ysp.player.core.datastore.PreferencesRepository
import com.ysp.player.core.engine.SpotifyResolver
import com.ysp.player.core.engine.YoutubeDLEngine
import com.ysp.player.core.model.DownloadStatus
import com.ysp.player.core.model.FormatOption
import com.ysp.player.core.util.FormatUtils
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

@HiltWorker
class DownloadWorker @AssistedInject constructor(
    @Assisted private val appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val youtubeDLEngine: YoutubeDLEngine,
    private val downloadDao: DownloadDao,
    private val mediaDao: MediaDao,
    private val playlistDao: PlaylistDao,
    private val storageHelper: MediaStorageHelper,
    private val preferencesRepository: PreferencesRepository
) : CoroutineWorker(appContext, workerParams) {

    private val notificationManager =
        appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    override suspend fun doWork(): Result {
        val downloadId = inputData.getString(KEY_DOWNLOAD_ID) ?: return Result.failure()
        val task = downloadDao.getById(downloadId) ?: return Result.success()
        if (task.status == DownloadStatus.CANCELED || task.status == DownloadStatus.COMPLETED) {
            return Result.success()
        }
        val notificationId = downloadId.hashCode().let { if (it == 0) 1001 else it }

        setForeground(createForegroundInfo(notificationId, task.title, 0, "Preparando download..."))

        downloadDao.updateProgress(
            id = downloadId,
            progress = 0f,
            etaSeconds = -1L,
            statusLine = "Inicializando motor yt-dlp...",
            status = DownloadStatus.RUNNING
        )

        val workDir = storageHelper.getWorkDirectory(downloadId)
        val prefs = preferencesRepository.preferencesFlow.first()
        val safeName = FormatUtils.sanitizeFilename(task.title)

        val option = FormatOption(
            id = task.id,
            label = task.formatLabel,
            subLabel = "",
            container = task.container,
            mediaType = task.mediaType,
            formatSelector = task.formatSelector,
            audioFormat = task.audioFormat,
            audioQuality = task.audioQuality
        )

        var lastUpdateMs = 0L
        val progressScope = CoroutineScope(Dispatchers.IO)
        var effectiveSourceUrl = task.sourceUrl

        suspend fun runAttempt(includeThumbnail: Boolean): kotlin.Result<String> {
            val request = youtubeDLEngine.buildDownloadRequest(
                sourceUrl = effectiveSourceUrl,
                option = option,
                outputDir = workDir,
                safeBaseFilename = safeName,
                embedMetadata = prefs.embedThumbnailAndMetadata,
                useAria2c = prefs.useAria2c,
                includeThumbnail = includeThumbnail
            )
            return youtubeDLEngine.executeDownload(
                request = request,
                processId = downloadId
            ) { progress, eta, line ->
                val now = System.currentTimeMillis()
                if (now - lastUpdateMs >= 350L || progress >= 99.5f) {
                    lastUpdateMs = now
                    val clamped = progress.coerceIn(0f, 100f)
                    val statusText = when {
                        line.contains("[ExtractAudio]", ignoreCase = true) ||
                            line.contains("[Merger]", ignoreCase = true) ||
                            line.contains("ffmpeg", ignoreCase = true) -> "Processando mídia (FFmpeg)..."
                        eta > 0 -> "${clamped.toInt()}% · Restam ${FormatUtils.formatDurationSeconds(eta)}"
                        clamped > 0f -> "${clamped.toInt()}% baixado"
                        else -> "Baixando..."
                    }
                    notificationManager.notify(
                        notificationId,
                        buildNotification(task.title, clamped.toInt(), statusText, ongoing = true)
                    )
                    progressScope.launch {
                        downloadDao.updateProgress(
                            id = downloadId,
                            progress = clamped / 100f,
                            etaSeconds = eta,
                            statusLine = statusText,
                            status = DownloadStatus.RUNNING
                        )
                    }
                }
            }
        }

        return try {
            // Ensure outdated bundled yt-dlp (e.g., 2025.11.12) is updated before first download
            if (!youtubeDLEngine.hasCheckedUpdateThisSession) {
                downloadDao.updateProgress(
                    id = downloadId,
                    progress = 0f,
                    etaSeconds = -1L,
                    statusLine = "Verificando atualização do motor yt-dlp...",
                    status = DownloadStatus.RUNNING
                )
                youtubeDLEngine.autoUpdateIfOutdated()
            }

            // Resolve queued Spotify track URLs (e.g., from a Spotify playlist/album) to their studio master on YouTube Music
            if (SpotifyResolver.isSpotifyUrl(effectiveSourceUrl)) {
                downloadDao.updateProgress(
                    id = downloadId,
                    progress = 0f,
                    etaSeconds = -1L,
                    statusLine = "Buscando áudio oficial (Spotify → YT Music)...",
                    status = DownloadStatus.RUNNING
                )
                val resolvedTitle = task.title.takeIf { it.isNotBlank() }
                val resolvedArtist = task.uploader.takeIf { it.isNotBlank() }
                effectiveSourceUrl = if (resolvedTitle != null && resolvedArtist != null) {
                    youtubeDLEngine.resolveSpotifyTrackToYouTubeUrl(
                        title = resolvedTitle,
                        artist = resolvedArtist,
                        durationSec = task.durationSec
                    ).getOrThrow()
                } else {
                    val trackMeta = SpotifyResolver.fetchTrackMetadata(effectiveSourceUrl).getOrThrow()
                    youtubeDLEngine.resolveSpotifyTrackToYouTubeUrl(
                        title = trackMeta.title,
                        artist = trackMeta.artist,
                        durationSec = trackMeta.durationSec
                    ).getOrThrow()
                }
            }

            var result = runAttempt(includeThumbnail = prefs.embedThumbnailAndMetadata)

            // Fallback 1: If post-processing/thumbnail embedding failed, retry without embedded thumbnail
            if (result.isFailure && prefs.embedThumbnailAndMetadata) {
                val errText = result.exceptionOrNull()?.message.orEmpty()
                val isPostProcError = errText.contains("Postprocessing", ignoreCase = true) ||
                    errText.contains("thumbnail", ignoreCase = true) ||
                    errText.contains("mutagen", ignoreCase = true) ||
                    errText.contains("AtomicParsley", ignoreCase = true)
                if (isPostProcError) {
                    downloadDao.updateProgress(
                        id = downloadId,
                        progress = 0f,
                        etaSeconds = -1L,
                        statusLine = "Finalizando sem capa embutida...",
                        status = DownloadStatus.RUNNING
                    )
                    workDir.listFiles()?.forEach { it.delete() }
                    result = runAttempt(includeThumbnail = false)
                }
            }

            // Fallback 2: If still failed due to outdated extractor / 403, try updating yt-dlp nightly and retry once
            if (result.isFailure) {
                val errText = result.exceptionOrNull()?.message.orEmpty()
                val looksLikeExtractorIssue = errText.contains("403", ignoreCase = true) ||
                    errText.contains("older than 90 days", ignoreCase = true) ||
                    errText.contains("nsig", ignoreCase = true) ||
                    errText.contains("Unable to extract", ignoreCase = true)
                if (looksLikeExtractorIssue) {
                    downloadDao.updateProgress(
                        id = downloadId,
                        progress = 0f,
                        etaSeconds = -1L,
                        statusLine = "Atualizando yt-dlp e tentando novamente...",
                        status = DownloadStatus.RUNNING
                    )
                    youtubeDLEngine.updateBinary(nightly = true)
                    workDir.listFiles()?.forEach { it.delete() }
                    result = runAttempt(includeThumbnail = false)
                }
            }

            if (result.isFailure) {
                throw result.exceptionOrNull() ?: IllegalStateException("Erro desconhecido no download")
            }

            // Locate downloaded file in workDir (ignore temporary .part/.webp/.jpg leftover files)
            val outputFile = workDir.listFiles()
                ?.filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") }
                ?.filterNot { it.extension.lowercase() in setOf("jpg", "jpeg", "png", "webp", "info", "json") }
                ?.maxByOrNull { it.length() }
                ?: throw IllegalStateException("Arquivo final não encontrado após o download.")

            val subfolder = task.playlistName
                ?.takeIf { it.isNotBlank() }
                ?.let { FormatUtils.sanitizeFilename(it, maxLength = 50) }

            val saved = storageHelper.publishToStorage(
                sourceFile = outputFile,
                displayTitle = task.title,
                artist = task.uploader,
                mediaType = task.mediaType,
                fallbackDurationSec = task.durationSec,
                subfolderName = subfolder
            )

            workDir.deleteRecursively()

            val mediaEntity = MediaEntity(
                id = UUID.randomUUID().toString(),
                title = task.title,
                artist = task.uploader,
                filePath = saved.filePath,
                contentUri = saved.contentUri,
                thumbnailUrl = task.thumbnailUrl,
                mediaType = task.mediaType,
                durationMs = saved.durationMs,
                fileSizeBytes = saved.fileSizeBytes,
                container = saved.extension,
                sourceUrl = task.sourceUrl
            )
            mediaDao.upsert(mediaEntity)

            task.targetPlaylistId?.let { playlistId ->
                playlistDao.addItemToPlaylist(
                    PlaylistItemCrossRef(
                        playlistId = playlistId,
                        mediaId = mediaEntity.id,
                        position = task.playlistPosition
                    )
                )
            }

            downloadDao.updateCompletion(
                id = downloadId,
                status = DownloadStatus.COMPLETED,
                outputPath = saved.contentUri ?: saved.filePath,
                fileSize = saved.fileSizeBytes,
                progress = 1f,
                errorMessage = null
            )

            notificationManager.notify(
                notificationId + 1,
                buildNotification(
                    title = task.title,
                    progress = 100,
                    status = "Concluído · ${task.formatLabel} (${FormatUtils.formatFileSize(saved.fileSizeBytes)})",
                    ongoing = false
                )
            )
            Result.success()
        } catch (cancel: CancellationException) {
            youtubeDLEngine.cancelProcess(downloadId)
            workDir.deleteRecursively()
            downloadDao.updateCompletion(
                id = downloadId,
                status = DownloadStatus.CANCELED,
                outputPath = null,
                fileSize = 0L,
                progress = 0f,
                errorMessage = "Download cancelado"
            )
            throw cancel
        } catch (e: Throwable) {
            workDir.deleteRecursively()
            val message = YoutubeDLEngine.extractCleanError(e.message)
            downloadDao.updateCompletion(
                id = downloadId,
                status = DownloadStatus.FAILED,
                outputPath = null,
                fileSize = 0L,
                progress = 0f,
                errorMessage = message
            )
            notificationManager.notify(
                notificationId + 2,
                buildNotification(
                    title = task.title,
                    progress = 0,
                    status = "Erro: $message",
                    ongoing = false
                )
            )
            // Keep remaining items in a playlist lane running even if one private/deleted video fails
            if (task.playlistBatchId != null) Result.success() else Result.failure()
        }
    }

    private fun createForegroundInfo(
        notificationId: Int,
        title: String,
        progress: Int,
        status: String
    ): ForegroundInfo {
        val notification = buildNotification(title, progress, status, ongoing = true)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                notificationId,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(notificationId, notification)
        }
    }

    private fun buildNotification(
        title: String,
        progress: Int,
        status: String,
        ongoing: Boolean
    ): Notification {
        val intent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            appContext,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(appContext, CHANNEL_DOWNLOADS)
            .setSmallIcon(R.drawable.ic_notification_ysp)
            .setContentTitle(title)
            .setContentText(status)
            .setContentIntent(pendingIntent)
            .setOngoing(ongoing)
            .setOnlyAlertOnce(ongoing)
            .setAutoCancel(!ongoing)
            .apply {
                if (ongoing) {
                    setProgress(100, progress, progress == 0)
                }
            }
            .build()
    }

    companion object {
        const val KEY_DOWNLOAD_ID = "download_id"
        const val CHANNEL_DOWNLOADS = "ysp_downloads"
        const val WORK_TAG_PREFIX = "ysp_dl_"
    }
}
