package com.ysp.player.core.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadQueueNotificationFormatterTest {

    @Test
    fun `formatOngoingTitle displays playlist counter for multi-track queue`() {
        assertEquals(
            "Baixando (3/20) · Tempo Perdido",
            DownloadQueueNotificationFormatter.formatOngoingTitle(
                activeTitle = "Tempo Perdido",
                completedCount = 2,
                totalSessionCount = 20
            )
        )
        assertEquals(
            "Video Unico",
            DownloadQueueNotificationFormatter.formatOngoingTitle(
                activeTitle = "Video Unico",
                completedCount = 0,
                totalSessionCount = 1
            )
        )
    }

    @Test
    fun `formatOngoingText appends active and queued counters when relevant`() {
        assertEquals(
            "54% · Restam 12s · 2 ativos · 15 na fila",
            DownloadQueueNotificationFormatter.formatOngoingText(
                statusLine = "54% · Restam 12s",
                remainingCount = 15,
                activeCount = 2
            )
        )
        assertEquals(
            "78% baixado",
            DownloadQueueNotificationFormatter.formatOngoingText(
                statusLine = "78% baixado",
                remainingCount = 0,
                activeCount = 1
            )
        )
    }

    @Test
    fun `formatSummaryText summarizes single, full playlist and partial error completions`() {
        val single = DownloadQueueNotificationFormatter.formatSummaryText(1, 0, "Musica A")
        assertEquals("Musica A", single.first)
        assertTrue(single.second.contains("concluído"))

        val fullPlaylist = DownloadQueueNotificationFormatter.formatSummaryText(18, 0, "Musica 18")
        assertEquals("Downloads concluídos", fullPlaylist.first)
        assertTrue(fullPlaylist.second.contains("18"))

        val partial = DownloadQueueNotificationFormatter.formatSummaryText(16, 2, "Musica 18")
        assertEquals("Playlist finalizada", partial.first)
        assertTrue(partial.second.contains("16"))
        assertTrue(partial.second.contains("2"))
    }
}
