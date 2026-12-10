package com.ysp.player.core.engine

import com.ysp.player.core.model.LinkKind
import com.ysp.player.core.model.MediaType
import com.ysp.player.core.util.FormatUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YspEngineUtilsTest {

    @Test
    fun `extractFirstUrl pulls clean URL from YouTube share text`() {
        val shared = "Olha esse vídeo incrível https://youtu.be/dQw4w9WgXcQ?si=abc123!"
        val result = UrlDetector.extractFirstUrl(shared)
        assertEquals("https://youtu.be/dQw4w9WgXcQ?si=abc123!", result)
    }

    @Test
    fun `isLikelyDownloadablePage detects major media platforms and direct media files`() {
        assertTrue(UrlDetector.isLikelyDownloadablePage("https://m.youtube.com/watch?v=abc123"))
        assertTrue(UrlDetector.isLikelyDownloadablePage("https://www.instagram.com/reel/Cx1234/"))
        assertTrue(UrlDetector.isLikelyDownloadablePage("https://www.tiktok.com/@user/video/728192019"))
        assertTrue(UrlDetector.isLikelyDownloadablePage("https://cdn.example.com/clip.mp4?token=1"))
        assertFalse(UrlDetector.isLikelyDownloadablePage("https://m.youtube.com/"))
    }

    @Test
    fun `normalizeBrowserInput turns plain text into YouTube search and domains into https`() {
        assertEquals("https://vimeo.com", UrlDetector.normalizeBrowserInput("vimeo.com"))
        assertTrue(
            UrlDetector.normalizeBrowserInput("lofi hip hop")
                .startsWith("https://m.youtube.com/results?search_query=")
        )
    }

    @Test
    fun `FormatMapper builds video and audio options and picks progressive mp4 stream`() {
        val raw = listOf(
            RawFormatInfo("18", "mp4", 640, 360, 30, "avc1", "mp4a", 96.0, 15_000_000L, "https://stream/360.mp4"),
            RawFormatInfo("22", "mp4", 1280, 720, 30, "avc1", "mp4a", 128.0, 42_000_000L, "https://stream/720.mp4"),
            RawFormatInfo("137", "mp4", 1920, 1080, 30, "avc1", "none", null, 80_000_000L, "https://stream/1080v.mp4"),
            RawFormatInfo("140", "m4a", null, null, null, "none", "mp4a", 128.0, 4_000_000L, "https://stream/audio.m4a")
        )

        val videoOpts = FormatMapper.buildVideoOptions(raw)
        assertTrue(videoOpts.any { it.label == "1080p" && it.mediaType == MediaType.VIDEO })
        assertTrue(videoOpts.any { it.label == "720p" })

        val audioOpts = FormatMapper.buildAudioOptions(durationSec = 240)
        assertEquals(5, audioOpts.size)
        assertTrue(audioOpts.all { it.mediaType == MediaType.AUDIO })
        assertTrue(audioOpts.first().label.contains("320"))

        assertEquals(
            "https://stream/720.mp4",
            FormatMapper.pickBestDirectVideoStreamUrl(raw, null)
        )
        assertEquals(
            "https://stream/audio.m4a",
            FormatMapper.pickBestDirectAudioStreamUrl(raw, null)
        )
    }

    @Test
    fun `FormatUtils formats duration, sizes, and sanitizes filenames`() {
        assertEquals("3:05", FormatUtils.formatDurationSeconds(185))
        assertEquals("1:01:01", FormatUtils.formatDurationSeconds(3661))
        assertEquals("1.5 MB", FormatUtils.formatFileSize(1_572_864L))
        assertEquals("—", FormatUtils.formatFileSize(null))
        assertNull(FormatUtils.formatViewCount(0))
        assertEquals("My Video 4K", FormatUtils.sanitizeFilename("My: Video / 4K?*"))
    }

    @Test
    fun `extractCleanError prioritizes ERROR lines over WARNING lines`() {
        val rawStderr = """
            WARNING: Your yt-dlp version (2025.11.12) is older than 90 days!
            It is strongly recommended to always use the latest version.
            ERROR: Postprocessing: Unable to embed thumbnail
        """.trimIndent()
        assertEquals(
            "ERROR: Postprocessing: Unable to embed thumbnail",
            YoutubeDLEngine.extractCleanError(rawStderr)
        )
    }

    @Test
    fun `classifyUrl distinguishes pure playlists, hybrid watch-playlist links, and dynamic mixes`() {
        assertEquals(
            LinkKind.PURE_PLAYLIST,
            UrlDetector.classifyUrl("https://www.youtube.com/playlist?list=PL1234567890")
        )
        assertEquals(
            LinkKind.PURE_PLAYLIST,
            UrlDetector.classifyUrl("https://music.youtube.com/playlist?list=OLAK5uy_abc123")
        )
        assertEquals(
            LinkKind.VIDEO_IN_PLAYLIST,
            UrlDetector.classifyUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=PL1234567890")
        )
        assertEquals(
            LinkKind.SINGLE_MEDIA,
            UrlDetector.classifyUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=RDdQw4w9WgXcQ")
        )
        assertEquals(
            "https://www.youtube.com/playlist?list=PL1234567890",
            UrlDetector.toCanonicalPlaylistUrl("https://www.youtube.com/watch?v=abc&list=PL1234567890&index=3")
        )
        assertTrue(UrlDetector.isLikelyDownloadablePage("https://music.youtube.com/playlist?list=PL123"))
    }
}
