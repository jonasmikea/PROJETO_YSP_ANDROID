package com.ysp.player.core.engine

import com.ysp.player.core.model.LinkKind

object UrlDetector {

    private val urlRegex = Regex("""https?://[^\s<>"]+""", RegexOption.IGNORE_CASE)
    private val listParamRegex = Regex("""[?&]list=([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)
    private val videoParamRegex = Regex("""[?&]v=([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)

    private val directMediaExtensions = listOf(
        ".mp4", ".mkv", ".webm", ".m3u8", ".mpd", ".mp3", ".m4a", ".aac", ".opus", ".ogg", ".wav"
    )

    private val supportedMediaPatterns = listOf(
        Regex("""youtube\.com/watch\?.*v=""", RegexOption.IGNORE_CASE),
        Regex("""youtube\.com/playlist\?.*list=""", RegexOption.IGNORE_CASE),
        Regex("""youtube\.com/shorts/""", RegexOption.IGNORE_CASE),
        Regex("""youtu\.be/[A-Za-z0-9_-]+""", RegexOption.IGNORE_CASE),
        Regex("""music\.youtube\.com/watch\?.*v=""", RegexOption.IGNORE_CASE),
        Regex("""music\.youtube\.com/playlist\?.*list=""", RegexOption.IGNORE_CASE),
        Regex("""instagram\.com/(reel|p|tv)/""", RegexOption.IGNORE_CASE),
        Regex("""tiktok\.com/.+/video/""", RegexOption.IGNORE_CASE),
        Regex("""vm\.tiktok\.com/""", RegexOption.IGNORE_CASE),
        Regex("""(x|twitter)\.com/.+/status/""", RegexOption.IGNORE_CASE),
        Regex("""soundcloud\.com/[^/]+/[^/]+""", RegexOption.IGNORE_CASE),
        Regex("""vimeo\.com/\d+""", RegexOption.IGNORE_CASE),
        Regex("""dailymotion\.com/video/""", RegexOption.IGNORE_CASE),
        Regex("""facebook\.com/.+/(videos|reel)/""", RegexOption.IGNORE_CASE),
        Regex("""fb\.watch/""", RegexOption.IGNORE_CASE),
        Regex("""reddit\.com/r/.+/comments/""", RegexOption.IGNORE_CASE),
        Regex("""twitch\.tv/(videos/|.+/clip/)""", RegexOption.IGNORE_CASE),
        Regex("""kwai\.com/""", RegexOption.IGNORE_CASE),
        Regex("""pinterest\.com/pin/""", RegexOption.IGNORE_CASE),
        Regex("""open\.spotify\.com/(?:intl-[a-z-]+/)?(track|album|playlist)/[A-Za-z0-9]+""", RegexOption.IGNORE_CASE),
        Regex("""(?:spotify\.link|spoti\.fi)/[^\s]+""", RegexOption.IGNORE_CASE)
    )

    fun extractFirstUrl(text: String?): String? {
        if (text.isNullOrBlank()) return null
        return urlRegex.find(text.trim())?.value?.trimEnd('.', ',', ')', ']', '"', '\'')
    }

    fun isHttpUrl(input: String?): Boolean {
        if (input.isNullOrBlank()) return false
        val trimmed = input.trim()
        return trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
    }

    fun isDirectMediaUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val clean = url.substringBefore('?').substringBefore('#').lowercase()
        return directMediaExtensions.any { clean.endsWith(it) }
    }

    fun isLikelyDownloadablePage(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        if (isDirectMediaUrl(url)) return true
        return supportedMediaPatterns.any { it.containsMatchIn(url) }
    }

    fun extractPlaylistId(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val isYouTube = url.contains("youtube.com", ignoreCase = true) ||
            url.contains("youtu.be", ignoreCase = true)
        if (!isYouTube) return null
        return listParamRegex.find(url)?.groupValues?.getOrNull(1)
    }

    fun classifyUrl(url: String?): LinkKind {
        if (url.isNullOrBlank()) return LinkKind.SINGLE_MEDIA

        SpotifyResolver.parseSpotifyUrl(url)?.let { sp ->
            return when (sp.type) {
                SpotifyEntityType.ALBUM, SpotifyEntityType.PLAYLIST -> LinkKind.PURE_PLAYLIST
                SpotifyEntityType.TRACK -> LinkKind.SINGLE_MEDIA
            }
        }

        val listId = extractPlaylistId(url) ?: return LinkKind.SINGLE_MEDIA

        // Pure /playlist?list=... page
        if (url.contains("/playlist", ignoreCase = true)) {
            return LinkKind.PURE_PLAYLIST
        }

        // Ignore dynamic infinite radio mixes (RD...) when watching a video
        val isDynamicMix = listId.startsWith("RD", ignoreCase = true)
        val hasVideo = videoParamRegex.containsMatchIn(url) ||
            url.contains("youtu.be/", ignoreCase = true)

        return when {
            hasVideo && !isDynamicMix -> LinkKind.VIDEO_IN_PLAYLIST
            !hasVideo -> LinkKind.PURE_PLAYLIST
            else -> LinkKind.SINGLE_MEDIA
        }
    }

    fun toCanonicalPlaylistUrl(url: String): String {
        val listId = extractPlaylistId(url) ?: return url
        return "https://www.youtube.com/playlist?list=$listId"
    }

    fun normalizeBrowserInput(rawInput: String): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return "https://m.youtube.com"
        if (isHttpUrl(trimmed)) return trimmed
        if (!trimmed.contains(" ") && trimmed.contains(".")) {
            return "https://$trimmed"
        }
        val encoded = java.net.URLEncoder.encode(trimmed, "UTF-8")
        return "https://m.youtube.com/results?search_query=$encoded"
    }
}
