package com.ysp.player.core.download

import com.ysp.player.core.database.DownloadDao
import com.ysp.player.core.database.DownloadEntity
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

sealed interface DownloadExecutionOutcome {
    data class Completed(val title: String, val formatLabel: String, val fileSizeBytes: Long) : DownloadExecutionOutcome
    data class Failed(val title: String, val message: String) : DownloadExecutionOutcome
    data object Canceled : DownloadExecutionOutcome
    data object Requeued : DownloadExecutionOutcome
    data object Skipped : DownloadExecutionOutcome
}

@Singleton
class DownloadExecutionEngine @Inject constructor(
    private val youtubeDLEngine: YoutubeDLEngine,
    private val downloadDao: DownloadDao,
    private val mediaDao: MediaDao,
    private val playlistDao: PlaylistDao,
    private val storageHelper: MediaStorageHelper,
    private val preferencesRepository: PreferencesRepository
) {
    private val dbScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    suspend fun executeTask(
        downloadId: String,
        isUserCanceled: () -> Boolean,
        onProgress: (progressPercent: Int, statusLine: String) -> Unit
    ): DownloadExecutionOutcome {
        val task = downloadDao.getById(downloadId) ?: return DownloadExecutionOutcome.Skipped
        if (task.status == DownloadStatus.CANCELED || task.status == DownloadStatus.COMPLETED || isUserCanceled()) {
            return DownloadExecutionOutcome.Skipped
        }

        downloadDao.updateProgress(
            id = downloadId,
            progress = 0f,
            etaSeconds = -1L,
            statusLine = "Inicializando motor yt-dlp...",
            status = DownloadStatus.RUNNING
        )
        onProgress(0, "Inicializando motor yt-dlp...")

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
        var effectiveSourceUrl = task.sourceUrl

        suspend fun runAttempt(includeThumbnail: Boolean): Result<String> {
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
                    onProgress(clamped.toInt(), statusText)
                    dbScope.launch {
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
            if (!youtubeDLEngine.hasCheckedUpdateThisSession) {
                val msg = "Verificando atualização do motor yt-dlp..."
                downloadDao.updateProgress(
                    id = downloadId,
                    progress = 0f,
                    etaSeconds = -1L,
                    statusLine = msg,
                    status = DownloadStatus.RUNNING
                )
                onProgress(0, msg)
                youtubeDLEngine.autoUpdateIfOutdated()
            }

            // Resolve queued Spotify track URLs (e.g., from a Spotify playlist/album) to studio master on YouTube Music
            if (SpotifyResolver.isSpotifyUrl(effectiveSourceUrl)) {
                val msg = "Buscando áudio oficial (Spotify → YT Music)..."
                downloadDao.updateProgress(
                    id = downloadId,
                    progress = 0f,
                    etaSeconds = -1L,
                    statusLine = msg,
                    status = DownloadStatus.RUNNING
                )
                onProgress(0, msg)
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

            if (isUserCanceled()) {
                throw CancellationException("Cancelado pelo usuário")
            }

            var result = runAttempt(includeThumbnail = prefs.embedThumbnailAndMetadata)

            // Fallback 1: If post-processing/thumbnail embedding failed, retry without embedded thumbnail
            if (result.isFailure && prefs.embedThumbnailAndMetadata && !isUserCanceled()) {
                val errText = result.exceptionOrNull()?.message.orEmpty()
                val isPostProcError = errText.contains("Postprocessing", ignoreCase = true) ||
                    errText.contains("thumbnail", ignoreCase = true) ||
                    errText.contains("mutagen", ignoreCase = true) ||
                    errText.contains("AtomicParsley", ignoreCase = true)
                if (isPostProcError) {
                    val msg = "Finalizando sem capa embutida..."
                    downloadDao.updateProgress(
                        id = downloadId,
                        progress = 0f,
                        etaSeconds = -1L,
                        statusLine = msg,
                        status = DownloadStatus.RUNNING
                    )
                    onProgress(90, msg)
                    workDir.listFiles()?.forEach { it.delete() }
                    result = runAttempt(includeThumbnail = false)
                }
            }

            // Fallback 2: If failed due to outdated extractor / 403, try updating yt-dlp nightly and retry once
            if (result.isFailure && !isUserCanceled()) {
                val errText = result.exceptionOrNull()?.message.orEmpty()
                val looksLikeExtractorIssue = errText.contains("403", ignoreCase = true) ||
                    errText.contains("older than 90 days", ignoreCase = true) ||
                    errText.contains("nsig", ignoreCase = true) ||
                    errText.contains("Unable to extract", ignoreCase = true)
                if (looksLikeExtractorIssue) {
                    val msg = "Atualizando yt-dlp e tentando novamente..."
                    downloadDao.updateProgress(
                        id = downloadId,
                        progress = 0f,
                        etaSeconds = -1L,
                        statusLine = msg,
                        status = DownloadStatus.RUNNING
                    )
                    onProgress(0, msg)
                    youtubeDLEngine.updateBinary(nightly = true)
                    workDir.listFiles()?.forEach { it.delete() }
                    result = runAttempt(includeThumbnail = false)
                }
            }

            if (isUserCanceled()) {
                throw CancellationException("Cancelado pelo usuário")
            }

            if (result.isFailure) {
                throw result.exceptionOrNull() ?: IllegalStateException("Erro desconhecido no download")
            }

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

            DownloadExecutionOutcome.Completed(
                title = task.title,
                formatLabel = task.formatLabel,
                fileSizeBytes = saved.fileSizeBytes
            )
        } catch (cancel: CancellationException) {
            youtubeDLEngine.cancelProcess(downloadId)
            workDir.deleteRecursively()
            if (isUserCanceled()) {
                downloadDao.updateCompletion(
                    id = downloadId,
                    status = DownloadStatus.CANCELED,
                    outputPath = null,
                    fileSize = 0L,
                    progress = 0f,
                    errorMessage = "Cancelado pelo usuário"
                )
                DownloadExecutionOutcome.Canceled
            } else {
                // System preemption / timeout: keep task QUEUED so it resumes cleanly instead of losing it
                downloadDao.updateProgress(
                    id = downloadId,
                    progress = 0f,
                    etaSeconds = -1L,
                    statusLine = "Aguardando retomada na fila...",
                    status = DownloadStatus.QUEUED
                )
                DownloadExecutionOutcome.Requeued
            }
        } catch (e: Throwable) {
            workDir.deleteRecursively()
            if (isUserCanceled()) {
                downloadDao.updateCompletion(
                    id = downloadId,
                    status = DownloadStatus.CANCELED,
                    outputPath = null,
                    fileSize = 0L,
                    progress = 0f,
                    errorMessage = "Cancelado pelo usuário"
                )
                return DownloadExecutionOutcome.Canceled
            }
            val message = YoutubeDLEngine.extractCleanError(e.message)
            downloadDao.updateCompletion(
                id = downloadId,
                status = DownloadStatus.FAILED,
                outputPath = null,
                fileSize = 0L,
                progress = 0f,
                errorMessage = message
            )
            DownloadExecutionOutcome.Failed(task.title, message)
        }
    }
}
