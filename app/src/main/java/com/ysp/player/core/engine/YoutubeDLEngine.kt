package com.ysp.player.core.engine

import android.content.Context
import android.util.Log
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.ysp.player.core.model.ExtractedMediaInfo
import com.ysp.player.core.model.ExtractedPlaylistInfo
import com.ysp.player.core.model.FormatOption
import com.ysp.player.core.model.MediaType
import com.ysp.player.core.model.PlaylistEntryItem
import com.ysp.player.core.model.SearchResultItem
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

enum class EngineUpdateStatus {
    UPDATED,
    ALREADY_UP_TO_DATE,
    FAILED
}

@Singleton
class YoutubeDLEngine @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val initMutex = Mutex()
    private val updateMutex = Mutex()
    @Volatile
    private var isInitialized = false
    @Volatile
    var hasCheckedUpdateThisSession: Boolean = false
        private set

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    suspend fun ensureInitialized(): Result<Unit> = withContext(Dispatchers.IO) {
        if (isInitialized) return@withContext Result.success(Unit)
        initMutex.withLock {
            if (isInitialized) return@withContext Result.success(Unit)
            runCatching {
                YoutubeDL.getInstance().init(context)
                FFmpeg.getInstance().init(context)
                runCatching { Aria2c.getInstance().init(context) }
                    .onFailure { Log.w(TAG, "Aria2c init optional warning", it) }
                isInitialized = true
            }
        }
    }

    suspend fun getVersion(): String = withContext(Dispatchers.IO) {
        ensureInitialized()
        runCatching { YoutubeDL.getInstance().version(context) ?: "Desconhecida" }
            .getOrDefault("Não inicializado")
    }

    suspend fun updateBinary(nightly: Boolean = false): EngineUpdateStatus = withContext(Dispatchers.IO) {
        ensureInitialized().onFailure { return@withContext EngineUpdateStatus.FAILED }
        updateMutex.withLock {
            runCatching {
                val channel = if (nightly) {
                    YoutubeDL.UpdateChannel._NIGHTLY
                } else {
                    YoutubeDL.UpdateChannel._STABLE
                }
                val result = when (YoutubeDL.getInstance().updateYoutubeDL(context, channel)) {
                    YoutubeDL.UpdateStatus.DONE -> EngineUpdateStatus.UPDATED
                    YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE -> EngineUpdateStatus.ALREADY_UP_TO_DATE
                    null -> EngineUpdateStatus.FAILED
                }
                if (result != EngineUpdateStatus.FAILED) {
                    hasCheckedUpdateThisSession = true
                }
                result
            }.getOrElse {
                Log.e(TAG, "Failed to update yt-dlp binary", it)
                EngineUpdateStatus.FAILED
            }
        }
    }

    suspend fun autoUpdateIfOutdated(): EngineUpdateStatus = withContext(Dispatchers.IO) {
        if (hasCheckedUpdateThisSession) return@withContext EngineUpdateStatus.ALREADY_UP_TO_DATE
        ensureInitialized().onFailure { return@withContext EngineUpdateStatus.FAILED }
        val version = runCatching { YoutubeDL.getInstance().version(context) }.getOrNull().orEmpty()
        // Bundled binary is 2025.11.12; always trigger an automatic stable update on outdated binaries
        val needsUpdate = version.isBlank() || version.startsWith("2025.") || version.startsWith("2024.")
        if (!needsUpdate) {
            hasCheckedUpdateThisSession = true
            return@withContext EngineUpdateStatus.ALREADY_UP_TO_DATE
        }
        val stable = updateBinary(nightly = false)
        if (stable == EngineUpdateStatus.FAILED) {
            updateBinary(nightly = true)
        } else {
            stable
        }
    }

    suspend fun resolveSpotifyTrackToYouTubeUrl(
        title: String,
        artist: String,
        durationSec: Long
    ): Result<String> = withContext(Dispatchers.IO) {
        ensureInitialized().onFailure { return@withContext Result.failure(it) }
        runCatching {
            val topicQuery = SpotifyResolver.buildTopicSearchQuery(title, artist)
            val topicCandidates = searchYouTube(topicQuery, limit = 6).getOrDefault(emptyList())
            val bestTopic = SpotifyResolver.pickBestYouTubeMatch(topicCandidates, title, artist, durationSec)
            val bestTopicScore = bestTopic?.let {
                SpotifyResolver.scoreYouTubeCandidate(
                    candidateTitle = it.title,
                    candidateChannel = it.uploader,
                    candidateDurationSec = it.durationSec,
                    spotifyTitle = title,
                    spotifyArtist = artist,
                    spotifyDurationSec = durationSec
                )
            } ?: Int.MIN_VALUE

            if (bestTopic != null && bestTopicScore >= 40) {
                return@runCatching bestTopic.webpageUrl
            }

            val audioQuery = SpotifyResolver.buildAudioSearchQuery(title, artist)
            val audioCandidates = searchYouTube(audioQuery, limit = 6).getOrDefault(emptyList())
            val combined = (topicCandidates + audioCandidates).distinctBy { it.id }
            val bestOverall = SpotifyResolver.pickBestYouTubeMatch(combined, title, artist, durationSec)
                ?: throw IllegalStateException(SpotifyResolver.unavailableTrackMessage(title, artist))

            bestOverall.webpageUrl
        }
    }

    suspend fun extractMediaInfo(url: String): Result<ExtractedMediaInfo> = withContext(Dispatchers.IO) {
        ensureInitialized().onFailure { return@withContext Result.failure(it) }
        if (SpotifyResolver.isSpotifyUrl(url)) {
            return@withContext runCatching {
                val track = SpotifyResolver.fetchTrackMetadata(url).getOrThrow()
                val matchedUrl = resolveSpotifyTrackToYouTubeUrl(
                    title = track.title,
                    artist = track.artist,
                    durationSec = track.durationSec
                ).getOrThrow()
                val ytInfo = extractMediaInfoInternal(matchedUrl).getOrThrow()
                ytInfo.copy(
                    sourceUrl = matchedUrl,
                    title = track.title,
                    uploader = track.artist,
                    durationSec = track.durationSec.takeIf { it > 0L } ?: ytInfo.durationSec,
                    thumbnailUrl = track.coverUrl ?: ytInfo.thumbnailUrl,
                    extractor = "Spotify → YouTube Music"
                )
            }
        }
        extractMediaInfoInternal(url)
    }

    private suspend fun extractMediaInfoInternal(url: String): Result<ExtractedMediaInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val safeUrl = assertHttpUrl(url)
            val request = YoutubeDLRequest(safeUrl).apply {
                addOption("--no-playlist")
                addOption("--no-warnings")
                addOption("--")
            }
            val videoInfo = YoutubeDL.getInstance().getInfo(request)
            val rawFormats = videoInfo.formats.orEmpty().map { fmt ->
                val approxSize = fmt.fileSize.takeIf { it > 0L }
                    ?: fmt.fileSizeApproximate.takeIf { it > 0L }
                RawFormatInfo(
                    formatId = fmt.formatId,
                    ext = fmt.ext,
                    width = fmt.width.takeIf { it > 0 },
                    height = fmt.height.takeIf { it > 0 },
                    fps = fmt.fps.takeIf { it > 0 },
                    vcodec = fmt.vcodec,
                    acodec = fmt.acodec,
                    abr = fmt.abr.toDouble().takeIf { it > 0.0 },
                    fileSizeBytes = approxSize,
                    url = fmt.url
                )
            }

            val durationSec = videoInfo.duration.toLong().coerceAtLeast(0L)
            val title = videoInfo.title?.takeIf { it.isNotBlank() } ?: "Mídia sem título"
            val uploader = videoInfo.uploader?.takeIf { it.isNotBlank() }
                ?: videoInfo.extractor?.takeIf { it.isNotBlank() }
                ?: "Web"

            ExtractedMediaInfo(
                sourceUrl = url,
                title = title,
                uploader = uploader,
                durationSec = durationSec,
                thumbnailUrl = videoInfo.thumbnail,
                extractor = videoInfo.extractor ?: "generic",
                directVideoStreamUrl = FormatMapper.pickBestDirectVideoStreamUrl(rawFormats, videoInfo.url),
                directAudioStreamUrl = FormatMapper.pickBestDirectAudioStreamUrl(rawFormats, videoInfo.url),
                videoOptions = FormatMapper.buildVideoOptions(rawFormats),
                audioOptions = FormatMapper.buildAudioOptions(durationSec)
            )
        }
    }

    suspend fun searchYouTube(query: String, limit: Int = 15): Result<List<SearchResultItem>> =
        withContext(Dispatchers.IO) {
            ensureInitialized().onFailure { return@withContext Result.failure(it) }
            runCatching {
                val cleanQuery = query.replace(Regex("""[\r\n\u0000]"""), " ").trim()
                if (cleanQuery.isBlank()) return@runCatching emptyList()
                val request = YoutubeDLRequest("ytsearch$limit:$cleanQuery").apply {
                    addOption("--flat-playlist")
                    addOption("--dump-json")
                    addOption("--no-warnings")
                    addOption("--skip-download")
                    addOption("--")
                }
                val response = YoutubeDL.getInstance().execute(request)
                parseSearchJsonLines(response.out.orEmpty())
            }
        }

    suspend fun extractPlaylistInfo(url: String): Result<ExtractedPlaylistInfo> =
        withContext(Dispatchers.IO) {
            val safeUrl = runCatching { assertHttpUrl(url) }.getOrElse { return@withContext Result.failure(it) }
            if (SpotifyResolver.isSpotifyUrl(safeUrl)) {
                return@withContext SpotifyResolver.fetchCollectionMetadata(safeUrl)
                    .map { SpotifyResolver.toExtractedPlaylistInfo(it) }
            }
            ensureInitialized().onFailure { return@withContext Result.failure(it) }
            runCatching {
                val canonicalUrl = assertHttpUrl(UrlDetector.toCanonicalPlaylistUrl(safeUrl))
                val request = YoutubeDLRequest(canonicalUrl).apply {
                    addOption("--flat-playlist")
                    addOption("--dump-single-json")
                    addOption("--no-warnings")
                    addOption("--skip-download")
                    addOption("--ignore-errors")
                    addOption("--")
                }
                val response = YoutubeDL.getInstance().execute(request)
                parsePlaylistJson(canonicalUrl, response.out.orEmpty())
                    ?: throw IllegalStateException("Não foi possível ler os vídeos desta playlist.")
            }
        }

    fun buildDownloadRequest(
        sourceUrl: String,
        option: FormatOption,
        outputDir: File,
        safeBaseFilename: String,
        embedMetadata: Boolean,
        useAria2c: Boolean,
        includeThumbnail: Boolean = embedMetadata
    ): YoutubeDLRequest {
        val safeUrl = assertHttpUrl(sourceUrl)
        val outputTemplate = File(outputDir, "$safeBaseFilename.%(ext)s").absolutePath
        return YoutubeDLRequest(safeUrl).apply {
            addOption("--no-playlist")
            addOption("--no-warnings")
            addOption("--no-mtime")
            addOption("--no-part")
            addOption("--force-overwrites")
            addOption("--retries", "3")
            addOption("--fragment-retries", "3")
            addOption("--extractor-retries", "3")
            addOption("-f", option.formatSelector)
            addOption("-o", outputTemplate)
            addOption("--newline")

            if (option.mediaType == MediaType.AUDIO) {
                addOption("-x")
                addOption("--audio-format", option.audioFormat ?: "mp3")
                addOption("--audio-quality", option.audioQuality ?: "192K")
            } else {
                addOption("--merge-output-format", option.container.ifBlank { "mp4" })
            }

            if (embedMetadata) {
                addOption("--add-metadata")
            }
            if (includeThumbnail && option.container != "wav") {
                addOption("--embed-thumbnail")
                addOption("--convert-thumbnails", "jpg")
            }

            if (useAria2c) {
                addOption("--downloader", "libaria2c.so")
                addOption("--external-downloader-args", "aria2c:'-x 8 -k 1M'")
            }
            addOption("--")
        }
    }

    suspend fun executeDownload(
        request: YoutubeDLRequest,
        processId: String,
        onProgress: (progress: Float, etaSeconds: Long, line: String) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        ensureInitialized().onFailure { return@withContext Result.failure(it) }
        runCatching {
            val response = YoutubeDL.getInstance().execute(request, processId) { progress, eta, line ->
                onProgress(progress, eta, line.orEmpty())
            }
            response.out.orEmpty()
        }
    }

    fun cancelProcess(processId: String): Boolean {
        return runCatching {
            YoutubeDL.getInstance().destroyProcessById(processId)
        }.getOrDefault(false)
    }

    internal fun parsePlaylistJson(sourceUrl: String, rawJson: String): ExtractedPlaylistInfo? {
        val jsonLine = rawJson
            .lineSequence()
            .map { it.trim() }
            .lastOrNull { it.startsWith("{") && it.endsWith("}") }
            ?: return null

        val root = runCatching { json.parseToJsonElement(jsonLine).jsonObject }.getOrNull()
            ?: return null

        val playlistTitle = root.string("title") ?: "Playlist do YouTube"
        val playlistUploader = root.string("uploader")
            ?: root.string("channel")
            ?: "YouTube"

        val entriesArray = root["entries"]?.jsonArray ?: return null
        val entries = entriesArray.mapIndexedNotNull { idx, elem ->
            runCatching {
                val obj = elem.jsonObject
                val id = obj.string("id") ?: return@mapIndexedNotNull null
                val title = obj.string("title") ?: return@mapIndexedNotNull null
                // Skip unavailable/private placeholders returned by flat-playlist
                if (title.equals("[Deleted video]", ignoreCase = true) ||
                    title.equals("[Private video]", ignoreCase = true)
                ) {
                    return@mapIndexedNotNull null
                }
                val uploader = obj.string("channel")
                    ?: obj.string("uploader")
                    ?: playlistUploader
                val duration = obj["duration"]?.jsonPrimitive?.doubleOrNull?.toLong() ?: 0L
                val webpageUrl = obj.string("webpage_url")
                    ?: obj.string("url")?.takeIf { it.startsWith("http") }
                    ?: "https://www.youtube.com/watch?v=$id"
                val thumb = extractBestThumbnail(obj, id)

                PlaylistEntryItem(
                    id = id,
                    index = idx + 1,
                    title = title,
                    uploader = uploader,
                    durationSec = duration,
                    thumbnailUrl = thumb,
                    webpageUrl = webpageUrl
                )
            }.getOrNull()
        }

        if (entries.isEmpty()) return null

        val playlistThumb = root.string("thumbnail")
            ?: root["thumbnails"]?.jsonArray?.lastOrNull()?.jsonObject?.string("url")
            ?: entries.firstOrNull()?.thumbnailUrl

        return ExtractedPlaylistInfo(
            sourceUrl = sourceUrl,
            title = playlistTitle,
            uploader = playlistUploader,
            thumbnailUrl = playlistThumb,
            entries = entries
        )
    }

    internal fun parseSearchJsonLines(rawOutput: String): List<SearchResultItem> {
        return rawOutput
            .lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("{") && it.endsWith("}") }
            .mapNotNull { line ->
                runCatching {
                    val obj = json.parseToJsonElement(line).jsonObject
                    val id = obj.string("id") ?: return@mapNotNull null
                    val title = obj.string("title") ?: "Sem título"
                    val uploader = obj.string("channel")
                        ?: obj.string("uploader")
                        ?: "YouTube"
                    val duration = obj["duration"]?.jsonPrimitive?.doubleOrNull?.toLong() ?: 0L
                    val viewCount = obj["view_count"]?.jsonPrimitive?.longOrNull
                    val webpageUrl = obj.string("webpage_url")
                        ?: obj.string("url")?.takeIf { it.startsWith("http") }
                        ?: "https://www.youtube.com/watch?v=$id"
                    val thumb = extractBestThumbnail(obj, id)

                    SearchResultItem(
                        id = id,
                        title = title,
                        uploader = uploader,
                        durationSec = duration,
                        thumbnailUrl = thumb,
                        webpageUrl = webpageUrl,
                        viewCount = viewCount
                    )
                }.getOrNull()
            }
            .toList()
    }

    private fun extractBestThumbnail(obj: JsonObject, videoId: String): String {
        val direct = obj.string("thumbnail")
        if (!direct.isNullOrBlank()) return direct
        val list = obj["thumbnails"]?.jsonArray
        val fromList = list?.lastOrNull()?.jsonObject?.string("url")
        return fromList ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
    }

    private fun JsonObject.string(key: String): String? =
        this[key]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() && it != "null" }

    companion object {
        private const val TAG = "YoutubeDLEngine"

        fun assertHttpUrl(rawUrl: String): String {
            val trimmed = rawUrl.trim()
            if (!Regex("^https?://", RegexOption.IGNORE_CASE).containsMatchIn(trimmed) ||
                Regex("""[\r\n\u0000]""").containsMatchIn(trimmed)
            ) {
                throw IllegalArgumentException("URL inválida: apenas protocolos HTTP e HTTPS são permitidos.")
            }
            return trimmed
        }

        fun extractCleanError(raw: String?): String {
            if (raw.isNullOrBlank()) return "Falha ao baixar mídia"
            val lines = raw.lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toList()

            val errorLines = lines.filter { it.startsWith("ERROR:", ignoreCase = true) }
            if (errorLines.isNotEmpty()) {
                return errorLines.joinToString("\n").take(600)
            }

            val nonWarningLines = lines.filterNot {
                it.startsWith("WARNING:", ignoreCase = true) ||
                    it.startsWith("It is strongly recommended", ignoreCase = true) ||
                    it.startsWith("See ", ignoreCase = true)
            }
            return (nonWarningLines.ifEmpty { lines })
                .takeLast(4)
                .joinToString("\n")
                .take(600)
        }
    }
}
