package com.ysp.player.core.media

import android.Manifest
import android.os.Build
import com.ysp.player.core.database.MediaEntity
import com.ysp.player.core.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceAudioFilterTest {

    @Test
    fun `requiredAudioPermission uses READ_MEDIA_AUDIO on Android 13+ and READ_EXTERNAL_STORAGE below`() {
        assertEquals(
            Manifest.permission.READ_MEDIA_AUDIO,
            DeviceAudioFilter.requiredAudioPermission(Build.VERSION_CODES.TIRAMISU)
        )
        assertEquals(
            Manifest.permission.READ_MEDIA_AUDIO,
            DeviceAudioFilter.requiredAudioPermission(35)
        )
        assertEquals(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            DeviceAudioFilter.requiredAudioPermission(Build.VERSION_CODES.S_V2)
        )
    }

    @Test
    fun `shouldIncludeAudio accepts music in Download, Music and WhatsApp Audio`() {
        assertTrue(
            DeviceAudioFilter.shouldIncludeAudio(
                displayName = "musica-favorita.mp3",
                relativeOrFullPath = "Download/",
                mimeType = "audio/mpeg",
                durationMs = 185_000L,
                sizeBytes = 4_500_000L,
                isMusic = true,
                isRingtone = false,
                isAlarm = false,
                isNotification = false
            )
        )
        assertTrue(
            DeviceAudioFilter.shouldIncludeAudio(
                displayName = "AUD-20261222-WA0001.mp3",
                relativeOrFullPath = "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Audio/",
                mimeType = "audio/mpeg",
                durationMs = 210_000L,
                sizeBytes = 5_100_000L,
                isMusic = false,
                isRingtone = false,
                isAlarm = false,
                isNotification = false
            )
        )
    }

    @Test
    fun `shouldIncludeAudio rejects ringtones, alarms, WhatsApp voice notes and tiny sounds`() {
        assertFalse(
            DeviceAudioFilter.shouldIncludeAudio(
                displayName = "toque.ogg",
                relativeOrFullPath = "Ringtones/",
                mimeType = "audio/ogg",
                durationMs = 30_000L,
                sizeBytes = 500_000L,
                isMusic = false,
                isRingtone = true,
                isAlarm = false,
                isNotification = false
            )
        )
        assertFalse(
            DeviceAudioFilter.shouldIncludeAudio(
                displayName = "PTT-20261222-WA0015.opus",
                relativeOrFullPath = "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes/202651/",
                mimeType = "audio/opus",
                durationMs = 45_000L,
                sizeBytes = 120_000L,
                isMusic = false,
                isRingtone = false,
                isAlarm = false,
                isNotification = false
            )
        )
        assertFalse(
            DeviceAudioFilter.shouldIncludeAudio(
                displayName = "click.mp3",
                relativeOrFullPath = "Download/",
                mimeType = "audio/mpeg",
                durationMs = 2_000L,
                sizeBytes = 32_000L,
                isMusic = true,
                isRingtone = false,
                isAlarm = false,
                isNotification = false
            )
        )
    }

    @Test
    fun `deduplicateAgainstRoom removes songs already downloaded via YSP`() {
        val yspSong = MediaEntity(
            id = "ysp_1",
            title = "Synthwave Night Drive",
            artist = "Neon Tape",
            filePath = "content://media/external_primary/audio/media/4201",
            contentUri = "content://media/external_primary/audio/media/4201",
            thumbnailUrl = "https://img.example/cover.jpg",
            mediaType = MediaType.AUDIO,
            durationMs = 200_000L,
            fileSizeBytes = 5_000_000L,
            container = "mp3",
            sourceUrl = "https://youtube.com/watch?v=abc"
        )

        val duplicateById = DeviceAudioTrack(
            media = yspSong.copy(
                id = "device_audio_4201",
                contentUri = "content://media/external/audio/media/4201",
                sourceUrl = DeviceAudioFilter.DEVICE_LOCAL_SOURCE_TAG
            ),
            folderName = "YSP",
            mediaStoreId = 4201L
        )
        val externalSong = DeviceAudioTrack(
            media = MediaEntity(
                id = "device_audio_9999",
                title = "Outra Musica do Celular",
                artist = "Banda Local",
                filePath = "content://media/external/audio/media/9999",
                contentUri = "content://media/external/audio/media/9999",
                thumbnailUrl = null,
                mediaType = MediaType.AUDIO,
                durationMs = 180_000L,
                fileSizeBytes = 4_200_000L,
                container = "mp3",
                sourceUrl = DeviceAudioFilter.DEVICE_LOCAL_SOURCE_TAG
            ),
            folderName = "Download",
            mediaStoreId = 9999L
        )

        val result = DeviceAudioFilter.deduplicateAgainstRoom(
            deviceTracks = listOf(duplicateById, externalSong),
            yspAudios = listOf(yspSong)
        )

        assertEquals(1, result.size)
        assertEquals("device_audio_9999", result.first().media.id)
    }

    @Test
    fun `extractFolderName and cleanArtist format device metadata cleanly`() {
        assertEquals("Download", DeviceAudioFilter.extractFolderName("Download/", null))
        assertEquals("YSP", DeviceAudioFilter.extractFolderName("Music/YSP/", null))
        assertEquals("WhatsApp Audio", DeviceAudioFilter.extractFolderName(null, "/storage/emulated/0/WhatsApp/Media/WhatsApp Audio/song.mp3"))
        assertEquals("Artista desconhecido", DeviceAudioFilter.cleanArtist("<unknown>"))
        assertEquals("Legião Urbana", DeviceAudioFilter.cleanArtist("  Legião Urbana "))
    }
}
