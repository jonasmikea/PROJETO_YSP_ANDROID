package com.ysp.player.core.engine

import com.ysp.player.core.model.LinkKind
import com.ysp.player.core.model.SearchResultItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotifyResolverTest {

    @Test
    fun `parseSpotifyUrl supports track, album, playlist and intl-pt links`() {
        val track = SpotifyResolver.parseSpotifyUrl("https://open.spotify.com/intl-pt/track/4cOdK2wGLETKBW3PvgPWqT?si=abc")
        assertEquals(SpotifyEntityType.TRACK, track?.type)
        assertEquals("4cOdK2wGLETKBW3PvgPWqT", track?.id)

        val playlist = SpotifyResolver.parseSpotifyUrl("https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M")
        assertEquals(SpotifyEntityType.PLAYLIST, playlist?.type)
        assertEquals(LinkKind.PURE_PLAYLIST, UrlDetector.classifyUrl("https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M"))

        val album = SpotifyResolver.parseSpotifyUrl("https://open.spotify.com/intl-pt/album/4aawyAB9vmqN3uQ7FjRGTy")
        assertEquals(SpotifyEntityType.ALBUM, album?.type)
        assertEquals(LinkKind.PURE_PLAYLIST, UrlDetector.classifyUrl("https://open.spotify.com/intl-pt/album/4aawyAB9vmqN3uQ7FjRGTy"))
        assertTrue(UrlDetector.isLikelyDownloadablePage("https://spotify.link/abc123"))
    }

    @Test
    fun `pickBestYouTubeMatch prefers official Topic studio master with matching duration over live or slowed`() {
        val candidates = listOf(
            SearchResultItem(
                id = "slowed1",
                title = "Never Gonna Give You Up (Slowed + Reverb)",
                uploader = "Chill Edits",
                durationSec = 250L,
                thumbnailUrl = null,
                webpageUrl = "https://www.youtube.com/watch?v=slowed1"
            ),
            SearchResultItem(
                id = "live1",
                title = "Rick Astley - Never Gonna Give You Up (Live at BBC)",
                uploader = "Rick Astley",
                durationSec = 240L,
                thumbnailUrl = null,
                webpageUrl = "https://www.youtube.com/watch?v=live1"
            ),
            SearchResultItem(
                id = "topic1",
                title = "Never Gonna Give You Up",
                uploader = "Rick Astley - Topic",
                durationSec = 213L,
                thumbnailUrl = null,
                webpageUrl = "https://www.youtube.com/watch?v=topic1"
            )
        )

        val winner = SpotifyResolver.pickBestYouTubeMatch(
            candidates = candidates,
            spotifyTitle = "Never Gonna Give You Up",
            spotifyArtist = "Rick Astley",
            spotifyDurationSec = 213L
        )
        assertNotNull(winner)
        assertEquals("topic1", winner?.id)
    }

    @Test
    fun `parseTrackFromEmbedHtml extracts title, artist, exact duration and highest-res cover`() {
        val sampleHtml = """
            <html><body><script id="__NEXT_DATA__" type="application/json">
            {"props":{"pageProps":{"state":{"data":{"entity":{
              "type":"track",
              "name":"Tempo Perdido",
              "artists":[{"name":"Legião Urbana"}],
              "duration":302400,
              "visualIdentity":{"image":[
                {"url":"https://img/small.jpg","maxWidth":64},
                {"url":"https://img/large.jpg","maxWidth":640}
              ]}
            }}}}}}
            </script></body></html>
        """.trimIndent()

        val track = SpotifyResolver.parseTrackFromEmbedHtml("abc123", sampleHtml)
        assertNotNull(track)
        assertEquals("Tempo Perdido", track?.title)
        assertEquals("Legião Urbana", track?.artist)
        assertEquals(302L, track?.durationSec)
        assertEquals("https://img/large.jpg", track?.coverUrl)
    }

    @Test
    fun `pickBestYouTubeMatch returns null when track is absent on YouTube and builds friendly prompt`() {
        val wrongSongSameArtist = listOf(
            SearchResultItem(
                id = "other1",
                title = "Outra Musica Completamente Diferente",
                uploader = "Artista Indie - Topic",
                durationSec = 200L,
                thumbnailUrl = null,
                webpageUrl = "https://www.youtube.com/watch?v=other1"
            )
        )
        val match = SpotifyResolver.pickBestYouTubeMatch(
            candidates = wrongSongSameArtist,
            spotifyTitle = "Faixa Exclusiva Sem Video",
            spotifyArtist = "Artista Indie",
            spotifyDurationSec = 200L
        )
        assertEquals(null, match)

        val msg = SpotifyResolver.unavailableTrackMessage("Faixa Exclusiva Sem Video", "Artista Indie")
        assertTrue(msg.contains("Não consigo baixar"))
        assertTrue(msg.contains("outra plataforma"))
    }
}
