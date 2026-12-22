package com.ysp.player.core.engine

import com.ysp.player.core.model.ExtractedPlaylistInfo
import com.ysp.player.core.model.PlaylistEntryItem
import com.ysp.player.core.model.SearchResultItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.Normalizer

enum class SpotifyEntityType {
    TRACK,
    ALBUM,
    PLAYLIST
}

data class SpotifyUrlInfo(
    val type: SpotifyEntityType,
    val id: String
)

data class SpotifyTrackMetadata(
    val id: String,
    val title: String,
    val artist: String,
    val durationSec: Long,
    val coverUrl: String?,
    val canonicalUrl: String
)

data class SpotifyCollectionMetadata(
    val id: String,
    val type: SpotifyEntityType,
    val title: String,
    val uploader: String,
    val coverUrl: String?,
    val canonicalUrl: String,
    val tracks: List<SpotifyTrackMetadata>
)

object SpotifyResolver {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val spotifyUrlRegex = Regex(
        """https?://open\.spotify\.com/(?:intl-[a-z-]+/)?(track|album|playlist)/([A-Za-z0-9]+)""",
        RegexOption.IGNORE_CASE
    )
    private val spotifyShortRegex = Regex(
        """https?://(?:spotify\.link|spoti\.fi)/[^\s]+""",
        RegexOption.IGNORE_CASE
    )
    private val nextDataRegex = Regex(
        """<script\s+id="__NEXT_DATA__"[^>]*>([\s\S]*?)</script>""",
        RegexOption.IGNORE_CASE
    )
    private val spotifyTrackUriRegex = Regex("""spotify:track:([A-Za-z0-9]+)""", RegexOption.IGNORE_CASE)

    private val unwantedVersionTokens = listOf(
        "live", "ao vivo", "remix", "cover", "karaoke", "instrumental",
        "slowed", "reverb", "nightcore", "sped up", "8d", "parody", "parodia",
        "reaction", "react", "tutorial", "piano version", "acoustic"
    )

    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/136.0.0.0 Safari/537.36"

    fun isSpotifyUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return spotifyUrlRegex.containsMatchIn(url) || spotifyShortRegex.containsMatchIn(url)
    }

    fun isShortSpotifyUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return spotifyShortRegex.containsMatchIn(url)
    }

    fun parseSpotifyUrl(url: String?): SpotifyUrlInfo? {
        if (url.isNullOrBlank()) return null
        val match = spotifyUrlRegex.find(url) ?: return null
        val typeStr = match.groupValues[1].lowercase()
        val id = match.groupValues[2]
        val type = when (typeStr) {
            "track" -> SpotifyEntityType.TRACK
            "album" -> SpotifyEntityType.ALBUM
            "playlist" -> SpotifyEntityType.PLAYLIST
            else -> return null
        }
        return SpotifyUrlInfo(type = type, id = id)
    }

    fun canonicalUrl(info: SpotifyUrlInfo): String {
        val segment = when (info.type) {
            SpotifyEntityType.TRACK -> "track"
            SpotifyEntityType.ALBUM -> "album"
            SpotifyEntityType.PLAYLIST -> "playlist"
        }
        return "https://open.spotify.com/$segment/${info.id}"
    }

    fun embedUrl(info: SpotifyUrlInfo): String {
        val segment = when (info.type) {
            SpotifyEntityType.TRACK -> "track"
            SpotifyEntityType.ALBUM -> "album"
            SpotifyEntityType.PLAYLIST -> "playlist"
        }
        return "https://open.spotify.com/embed/$segment/${info.id}"
    }

    suspend fun resolveCanonicalUrl(url: String): String = withContext(Dispatchers.IO) {
        if (!isShortSpotifyUrl(url)) return@withContext url
        runCatching {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("User-Agent", USER_AGENT)
            }
            try {
                conn.inputStream.close()
                conn.url.toString()
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(url)
    }

    suspend fun fetchTrackMetadata(url: String): Result<SpotifyTrackMetadata> = withContext(Dispatchers.IO) {
        runCatching {
            val resolvedUrl = resolveCanonicalUrl(url)
            val parsed = parseSpotifyUrl(resolvedUrl)
                ?: throw IllegalArgumentException("Link do Spotify inválido ou não suportado.")
            if (parsed.type != SpotifyEntityType.TRACK) {
                throw IllegalArgumentException("Este link do Spotify é uma playlist ou álbum, não uma faixa única.")
            }

            val html = httpGet(embedUrl(parsed))
            val fromEmbed = parseTrackFromEmbedHtml(parsed.id, html)
            if (fromEmbed != null) return@runCatching fromEmbed

            // Fallback: Spotify public oEmbed endpoint
            val encoded = URLEncoder.encode(canonicalUrl(parsed), "UTF-8")
            val oembedJson = httpGet("https://open.spotify.com/oembed?url=$encoded")
            parseTrackFromOEmbed(parsed.id, oembedJson)
                ?: throw IllegalStateException("Não foi possível ler os dados desta música do Spotify.")
        }
    }

    suspend fun fetchCollectionMetadata(url: String): Result<SpotifyCollectionMetadata> = withContext(Dispatchers.IO) {
        runCatching {
            val resolvedUrl = resolveCanonicalUrl(url)
            val parsed = parseSpotifyUrl(resolvedUrl)
                ?: throw IllegalArgumentException("Link do Spotify inválido ou não suportado.")
            if (parsed.type == SpotifyEntityType.TRACK) {
                throw IllegalArgumentException("Este link do Spotify é uma música única.")
            }

            val html = httpGet(embedUrl(parsed))
            parseCollectionFromEmbedHtml(parsed, html)
                ?: throw IllegalStateException("Não foi possível ler as faixas desta playlist/álbum do Spotify (verifique se ela é pública).")
        }
    }

    fun toExtractedPlaylistInfo(collection: SpotifyCollectionMetadata): ExtractedPlaylistInfo {
        val entries = collection.tracks.mapIndexed { idx, track ->
            PlaylistEntryItem(
                id = "sp_${track.id}",
                index = idx + 1,
                title = track.title,
                uploader = track.artist,
                durationSec = track.durationSec,
                thumbnailUrl = track.coverUrl ?: collection.coverUrl,
                webpageUrl = track.canonicalUrl
            )
        }
        val formattedUploader = if (collection.uploader.equals("Spotify", ignoreCase = true)) {
            "Spotify"
        } else {
            "${collection.uploader} · Spotify"
        }
        return ExtractedPlaylistInfo(
            sourceUrl = collection.canonicalUrl,
            title = collection.title,
            uploader = formattedUploader,
            thumbnailUrl = collection.coverUrl,
            entries = entries
        )
    }

    fun buildTopicSearchQuery(title: String, artist: String): String {
        val cleanArtist = artist.split(",", "&", " feat.", " ft.").firstOrNull()?.trim().orEmpty()
        return listOf(cleanArtist, title.trim(), "Topic").filter { it.isNotBlank() }.joinToString(" ")
    }

    fun buildAudioSearchQuery(title: String, artist: String): String {
        val cleanArtist = artist.split(",", "&", " feat.", " ft.").firstOrNull()?.trim().orEmpty()
        return listOf(cleanArtist, title.trim(), "official audio").filter { it.isNotBlank() }.joinToString(" ")
    }

    const val MIN_MATCH_SCORE = 25

    fun unavailableTrackMessage(title: String, artist: String? = null): String {
        val label = if (!artist.isNullOrBlank() && !artist.equals("Spotify", ignoreCase = true)) {
            "\"$title\" ($artist)"
        } else {
            "\"$title\""
        }
        return "Não consigo baixar a música $label em específico porque ela não foi encontrada no YouTube. Que tal me mandar o link dessa música de outra plataforma (como YouTube Music, SoundCloud ou Vimeo)?"
    }

    fun hasTitleMatch(candidateTitle: String, spotifyTitle: String): Boolean {
        val candNorm = normalizeText(candidateTitle)
        val spotCore = normalizeText(
            spotifyTitle
                .replace(Regex("""\s*\([^)]*\)"""), "")
                .replace(Regex("""\s*\[[^\]]*]"""), "")
        )
        if (spotCore.isBlank()) return false
        if (candNorm.contains(spotCore)) return true

        val rawWords = spotCore.split(" ").filter { it.isNotBlank() }
        val significant = rawWords.filter { it.length >= 3 }.ifEmpty { rawWords }
        if (significant.isEmpty()) return false
        val matched = significant.count { word -> candNorm.contains(word) }
        return matched * 2 >= significant.size
    }

    fun pickBestYouTubeMatch(
        candidates: List<SearchResultItem>,
        spotifyTitle: String,
        spotifyArtist: String,
        spotifyDurationSec: Long
    ): SearchResultItem? {
        val relevant = candidates.filter { hasTitleMatch(it.title, spotifyTitle) }
        if (relevant.isEmpty()) return null
        val scored = relevant.map { cand ->
            cand to scoreYouTubeCandidate(
                candidateTitle = cand.title,
                candidateChannel = cand.uploader,
                candidateDurationSec = cand.durationSec,
                spotifyTitle = spotifyTitle,
                spotifyArtist = spotifyArtist,
                spotifyDurationSec = spotifyDurationSec
            )
        }
        val best = scored.maxByOrNull { it.second } ?: return null
        return if (best.second >= MIN_MATCH_SCORE) best.first else null
    }

    fun scoreYouTubeCandidate(
        candidateTitle: String,
        candidateChannel: String,
        candidateDurationSec: Long,
        spotifyTitle: String,
        spotifyArtist: String,
        spotifyDurationSec: Long
    ): Int {
        var score = 0
        val candTitleNorm = normalizeText(candidateTitle)
        val candChannelNorm = normalizeText(candidateChannel)
        val spotTitleNorm = normalizeText(spotifyTitle)
        val spotCoreTitleNorm = normalizeText(
            spotifyTitle
                .replace(Regex("""\s*\([^)]*\)"""), "")
                .replace(Regex("""\s*\[[^\]]*]"""), "")
        )
        val primaryArtistNorm = normalizeText(
            spotifyArtist.split(",", "&", " feat.", " ft.").firstOrNull().orEmpty()
        )

        // Official YouTube Music auto-generated studio master channel ("Artist - Topic")
        if (candChannelNorm.endsWith(" topic") || candidateChannel.trim().endsWith("- Topic", ignoreCase = true)) {
            score += 45
        } else if (candChannelNorm.contains("vevo") || candChannelNorm.contains("official")) {
            score += 12
        }

        if (primaryArtistNorm.length >= 2) {
            if (candChannelNorm.contains(primaryArtistNorm)) score += 20
            if (candTitleNorm.contains(primaryArtistNorm)) score += 10
        }

        if (spotTitleNorm.length >= 2 && candTitleNorm.contains(spotTitleNorm)) {
            score += 24
        } else if (spotCoreTitleNorm.length >= 2 && candTitleNorm.contains(spotCoreTitleNorm)) {
            score += 18
        }

        // Exact duration match against Spotify's millisecond-accurate duration
        if (spotifyDurationSec > 0L && candidateDurationSec > 0L) {
            val diff = kotlin.math.abs(candidateDurationSec - spotifyDurationSec)
            score += when {
                diff <= 3L -> 45
                diff <= 8L -> 30
                diff <= 15L -> 12
                diff <= 30L -> 0
                else -> -30
            }
        }

        // Prefer pure audio tracks over music videos with long spoken intros/outros
        if (candTitleNorm.contains("official audio") || candTitleNorm.contains("audio oficial")) {
            score += 10
        }
        if (candTitleNorm.contains("official music video") || candTitleNorm.contains("clipe oficial")) {
            score -= 8
        }

        // Penalize covers, live versions, remixes, slowed/reverb unless the Spotify title itself asks for them
        for (token in unwantedVersionTokens) {
            if (candTitleNorm.contains(token) && !spotTitleNorm.contains(token)) {
                score -= 25
            }
        }

        return score
    }

    internal fun parseTrackFromEmbedHtml(trackId: String, html: String): SpotifyTrackMetadata? {
        val entity = extractEntityObject(html) ?: return null
        val name = entity.str("name") ?: entity.str("title") ?: return null
        val artists = extractArtists(entity)
        val durationMs = entity["duration"]?.jsonPrimitive?.longOrNull ?: 0L
        val coverUrl = extractBestCoverUrl(entity)
        return SpotifyTrackMetadata(
            id = trackId,
            title = cleanText(name),
            artist = artists.ifBlank { "Spotify" },
            durationSec = (durationMs / 1000L).coerceAtLeast(0L),
            coverUrl = coverUrl,
            canonicalUrl = "https://open.spotify.com/track/$trackId"
        )
    }

    internal fun parseCollectionFromEmbedHtml(
        urlInfo: SpotifyUrlInfo,
        html: String
    ): SpotifyCollectionMetadata? {
        val entity = extractEntityObject(html) ?: return null
        val collectionTitle = cleanText(entity.str("name") ?: entity.str("title") ?: "Playlist do Spotify")
        val uploader = cleanText(
            entity.str("subtitle")
                ?: entity["authors"]?.jsonArray?.firstOrNull()?.jsonObject?.str("name")
                ?: "Spotify"
        )
        val coverUrl = extractBestCoverUrl(entity)
        val trackArray = entity["trackList"]?.jsonArray ?: return null

        val tracks = trackArray.mapIndexedNotNull { idx, elem ->
            val obj = runCatching { elem.jsonObject }.getOrNull() ?: return@mapIndexedNotNull null
            val title = obj.str("title")?.let(::cleanText)?.takeIf { it.isNotBlank() }
                ?: return@mapIndexedNotNull null
            val artist = cleanText(obj.str("subtitle") ?: uploader).ifBlank { uploader }
            val durationMs = obj["duration"]?.jsonPrimitive?.longOrNull ?: 0L
            val uri = obj.str("uri").orEmpty()
            val id = spotifyTrackUriRegex.find(uri)?.groupValues?.getOrNull(1)
                ?: obj.str("uid")
                ?: "${urlInfo.id}_$idx"

            SpotifyTrackMetadata(
                id = id,
                title = title,
                artist = artist,
                durationSec = (durationMs / 1000L).coerceAtLeast(0L),
                coverUrl = coverUrl,
                canonicalUrl = "https://open.spotify.com/track/$id"
            )
        }

        if (tracks.isEmpty()) return null

        return SpotifyCollectionMetadata(
            id = urlInfo.id,
            type = urlInfo.type,
            title = collectionTitle,
            uploader = uploader,
            coverUrl = coverUrl,
            canonicalUrl = canonicalUrl(urlInfo),
            tracks = tracks
        )
    }

    internal fun parseTrackFromOEmbed(trackId: String, rawJson: String): SpotifyTrackMetadata? {
        val obj = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return null
        val title = obj.str("title")?.let(::cleanText)?.takeIf { it.isNotBlank() } ?: return null
        val cover = obj.str("thumbnail_url")
        return SpotifyTrackMetadata(
            id = trackId,
            title = title,
            artist = "Spotify",
            durationSec = 0L,
            coverUrl = cover,
            canonicalUrl = "https://open.spotify.com/track/$trackId"
        )
    }

    private fun extractEntityObject(html: String): JsonObject? {
        val nextDataJson = nextDataRegex.find(html)?.groupValues?.getOrNull(1) ?: return null
        val root = runCatching { json.parseToJsonElement(nextDataJson).jsonObject }.getOrNull() ?: return null
        return root["props"]?.jsonObject
            ?.get("pageProps")?.jsonObject
            ?.get("state")?.jsonObject
            ?.get("data")?.jsonObject
            ?.get("entity")?.jsonObject
    }

    private fun extractArtists(entity: JsonObject): String {
        val artistsArr = entity["artists"]?.jsonArray
        if (artistsArr != null && artistsArr.isNotEmpty()) {
            val names = artistsArr.mapNotNull { runCatching { it.jsonObject.str("name") }.getOrNull()?.let(::cleanText) }
            if (names.isNotEmpty()) return names.joinToString(", ")
        }
        return cleanText(entity.str("subtitle").orEmpty())
    }

    private fun extractBestCoverUrl(entity: JsonObject): String? {
        val visualImages = entity["visualIdentity"]?.jsonObject?.get("image")?.jsonArray
        val bestVisual = pickLargestImage(visualImages)
        if (!bestVisual.isNullOrBlank()) return bestVisual

        val coverSources = entity["coverArt"]?.jsonObject?.get("sources")?.jsonArray
        return pickLargestImage(coverSources)
    }

    private fun pickLargestImage(array: JsonArray?): String? {
        if (array == null || array.isEmpty()) return null
        return array.mapNotNull { elem ->
            val obj = runCatching { elem.jsonObject }.getOrNull() ?: return@mapNotNull null
            val url = obj.str("url") ?: return@mapNotNull null
            val width = obj["maxWidth"]?.jsonPrimitive?.intOrNull
                ?: obj["width"]?.jsonPrimitive?.intOrNull
                ?: 0
            url to width
        }.maxByOrNull { it.second }?.first
    }

    private fun httpGet(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 15_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept-Language", "pt-BR,pt;q=0.9,en-US;q=0.8,en;q=0.7")
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("Spotify retornou HTTP $code.")
            }
            body
        } finally {
            conn.disconnect()
        }
    }

    private fun cleanText(input: String): String =
        input.replace('\u00A0', ' ').replace(Regex("""\s+"""), " ").trim()

    private fun normalizeText(input: String): String {
        val decomposed = Normalizer.normalize(cleanText(input).lowercase(), Normalizer.Form.NFD)
        return decomposed
            .replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
            .replace(Regex("""[^a-z0-9\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun JsonObject.str(key: String): String? =
        this[key]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() && it != "null" }
}
