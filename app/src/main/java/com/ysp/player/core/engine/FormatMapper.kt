package com.ysp.player.core.engine

import com.ysp.player.core.model.FormatOption
import com.ysp.player.core.model.MediaType

data class RawFormatInfo(
    val formatId: String?,
    val ext: String?,
    val width: Int?,
    val height: Int?,
    val fps: Int?,
    val vcodec: String?,
    val acodec: String?,
    val abr: Double?,
    val fileSizeBytes: Long?,
    val url: String?
)

object FormatMapper {

    fun buildVideoOptions(rawFormats: List<RawFormatInfo>): List<FormatOption> {
        val standardHeights = listOf(2160, 1440, 1080, 720, 480, 360)
        val bestAudioSize = rawFormats
            .filter { hasAudioOnly(it) }
            .maxByOrNull { it.abr ?: 0.0 }
            ?.fileSizeBytes

        val availableHeights = rawFormats
            .mapNotNull { it.height }
            .filter { it >= 240 }
            .distinct()
            .sortedDescending()

        val selectedHeights = if (availableHeights.isNotEmpty()) {
            standardHeights.filter { target ->
                availableHeights.any { h -> h in (target - 60)..(target + 60) }
            }.ifEmpty { availableHeights.take(4) }
        } else {
            listOf(1080, 720, 480, 360)
        }

        return selectedHeights.map { targetHeight ->
            val matchingVideo = rawFormats
                .filter { (it.height ?: 0) in (targetHeight - 60)..(targetHeight + 60) && hasVideo(it) }
                .maxByOrNull { it.fileSizeBytes ?: 0L }

            val estimatedBytes = matchingVideo?.fileSizeBytes?.let { videoBytes ->
                if (hasAudio(matchingVideo)) videoBytes
                else videoBytes + (bestAudioSize ?: 0L)
            }

            val qualityBadge = when {
                targetHeight >= 2160 -> "4K Ultra HD"
                targetHeight >= 1440 -> "2K QHD"
                targetHeight >= 1080 -> "Full HD"
                targetHeight >= 720 -> "HD"
                targetHeight >= 480 -> "SD"
                else -> "Econômico"
            }

            FormatOption(
                id = "video_${targetHeight}p",
                label = "${targetHeight}p",
                subLabel = "$qualityBadge · MP4",
                container = "mp4",
                mediaType = MediaType.VIDEO,
                formatSelector = "bestvideo[height<=$targetHeight]+bestaudio/best[height<=$targetHeight]/best",
                height = targetHeight,
                estimatedSizeBytes = estimatedBytes
            )
        }
    }

    fun buildBatchVideoOptions(): List<FormatOption> = buildVideoOptions(emptyList())

    fun buildAudioOptions(durationSec: Long): List<FormatOption> {
        fun estimateBytes(kbps: Int): Long? =
            if (durationSec > 0) (durationSec * kbps * 1000L) / 8L else null

        return listOf(
            FormatOption(
                id = "audio_mp3_320",
                label = "MP3 320 kbps",
                subLabel = "Máxima qualidade · Capa embutida",
                container = "mp3",
                mediaType = MediaType.AUDIO,
                formatSelector = "bestaudio/best",
                audioFormat = "mp3",
                audioQuality = "320K",
                estimatedSizeBytes = estimateBytes(320)
            ),
            FormatOption(
                id = "audio_mp3_192",
                label = "MP3 192 kbps",
                subLabel = "Equilibrado · Ideal para música",
                container = "mp3",
                mediaType = MediaType.AUDIO,
                formatSelector = "bestaudio/best",
                audioFormat = "mp3",
                audioQuality = "192K",
                estimatedSizeBytes = estimateBytes(192)
            ),
            FormatOption(
                id = "audio_mp3_128",
                label = "MP3 128 kbps",
                subLabel = "Leve · Economiza espaço",
                container = "mp3",
                mediaType = MediaType.AUDIO,
                formatSelector = "bestaudio/best",
                audioFormat = "mp3",
                audioQuality = "128K",
                estimatedSizeBytes = estimateBytes(128)
            ),
            FormatOption(
                id = "audio_m4a",
                label = "M4A (AAC)",
                subLabel = "Nativo rápido · Alta compatibilidade",
                container = "m4a",
                mediaType = MediaType.AUDIO,
                formatSelector = "bestaudio[ext=m4a]/bestaudio/best",
                audioFormat = "m4a",
                audioQuality = "0",
                estimatedSizeBytes = estimateBytes(160)
            ),
            FormatOption(
                id = "audio_opus",
                label = "OPUS",
                subLabel = "Alta eficiência · Menor tamanho",
                container = "opus",
                mediaType = MediaType.AUDIO,
                formatSelector = "bestaudio/best",
                audioFormat = "opus",
                audioQuality = "0",
                estimatedSizeBytes = estimateBytes(128)
            )
        )
    }

    fun pickBestDirectVideoStreamUrl(
        rawFormats: List<RawFormatInfo>,
        fallbackUrl: String?
    ): String? {
        // Prefer progressive MP4/WEBM streams with both audio & video (up to 1080p) for instant ExoPlayer playback
        val progressive = rawFormats
            .filter { hasVideo(it) && hasAudio(it) && !it.url.isNullOrBlank() }
            .filter { (it.height ?: 720) <= 1080 }
            .sortedWith(
                compareByDescending<RawFormatInfo> { it.ext.equals("mp4", ignoreCase = true) }
                    .thenByDescending { it.height ?: 0 }
            )
            .firstOrNull()
            ?.url

        if (!progressive.isNullOrBlank()) return progressive

        // Fallback to HLS/any playable video stream
        val hls = rawFormats
            .firstOrNull { !it.url.isNullOrBlank() && (it.url.contains(".m3u8") || hasVideo(it)) }
            ?.url

        return hls ?: fallbackUrl
    }

    fun pickBestDirectAudioStreamUrl(
        rawFormats: List<RawFormatInfo>,
        fallbackUrl: String?
    ): String? {
        val audioOnly = rawFormats
            .filter { hasAudioOnly(it) && !it.url.isNullOrBlank() }
            .sortedWith(
                compareByDescending<RawFormatInfo> { it.ext.equals("m4a", ignoreCase = true) }
                    .thenByDescending { it.abr ?: 0.0 }
            )
            .firstOrNull()
            ?.url

        return audioOnly ?: pickBestDirectVideoStreamUrl(rawFormats, fallbackUrl)
    }

    private fun hasVideo(format: RawFormatInfo): Boolean =
        !format.vcodec.isNullOrBlank() && format.vcodec != "none"

    private fun hasAudio(format: RawFormatInfo): Boolean =
        !format.acodec.isNullOrBlank() && format.acodec != "none"

    private fun hasAudioOnly(format: RawFormatInfo): Boolean =
        hasAudio(format) && (format.vcodec.isNullOrBlank() || format.vcodec == "none")
}
