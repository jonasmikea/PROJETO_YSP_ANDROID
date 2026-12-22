package com.ysp.player.core.media

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.ysp.player.core.database.MediaEntity
import com.ysp.player.core.model.MediaType
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class DeviceAudioTrack(
    val media: MediaEntity,
    val folderName: String,
    val mediaStoreId: Long
)

object DeviceAudioFilter {

    const val DEVICE_LOCAL_SOURCE_TAG = "device://local"
    private const val MIN_GENERAL_DURATION_MS = 10_000L
    private const val MIN_MUSIC_DURATION_MS = 5_000L

    private val excludedPathFragments = listOf(
        "whatsapp voice notes",
        "voice notes",
        "voice recorder",
        "call recordings",
        "call_rec",
        "sound_recorder",
        "/ringtones/",
        "/alarms/",
        "/notifications/",
        "/android/data/",
        "/android/obb/"
    )

    private val voiceOnlyExtensions = setOf("amr", "3gp", "3gpp")

    fun requiredAudioPermission(sdkInt: Int = Build.VERSION.SDK_INT): String {
        return if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
    }

    fun shouldIncludeAudio(
        displayName: String?,
        relativeOrFullPath: String?,
        mimeType: String?,
        durationMs: Long,
        sizeBytes: Long,
        isMusic: Boolean,
        isRingtone: Boolean,
        isAlarm: Boolean,
        isNotification: Boolean
    ): Boolean {
        if (sizeBytes <= 0L) return false
        if (isRingtone || isAlarm || isNotification) return false

        val normalizedPath = "/${(relativeOrFullPath ?: "").replace('\\', '/').lowercase()}/"
        if (excludedPathFragments.any { normalizedPath.contains(it) }) {
            return false
        }

        val normalizedName = (displayName ?: "").lowercase()
        if (normalizedName.startsWith("ptt-") && !isMusic) {
            return false
        }

        val ext = inferExtension(displayName, mimeType)
        if (ext in voiceOnlyExtensions && !isMusic) {
            return false
        }

        val minDuration = if (isMusic) MIN_MUSIC_DURATION_MS else MIN_GENERAL_DURATION_MS
        if (durationMs < minDuration) return false

        return true
    }

    fun cleanArtist(rawArtist: String?): String {
        val trimmed = rawArtist?.trim().orEmpty()
        if (trimmed.isBlank() || trimmed.equals("<unknown>", ignoreCase = true) || trimmed.equals("unknown", ignoreCase = true)) {
            return "Artista desconhecido"
        }
        return trimmed
    }

    fun cleanTitle(rawTitle: String?, displayName: String?): String {
        val trimmed = rawTitle?.trim().orEmpty()
        if (trimmed.isNotBlank() && !trimmed.equals("<unknown>", ignoreCase = true)) {
            return trimmed
        }
        val fromFile = displayName?.substringBeforeLast('.')?.trim().orEmpty()
        return fromFile.ifBlank { "Áudio sem título" }
    }

    fun inferExtension(displayName: String?, mimeType: String?): String {
        val fromName = displayName
            ?.substringAfterLast('.', missingDelimiterValue = "")
            ?.trim()
            ?.lowercase()
            .orEmpty()
        if (fromName.isNotBlank() && fromName.length <= 5) {
            return fromName
        }
        return when (mimeType?.lowercase()) {
            "audio/mpeg", "audio/mp3" -> "mp3"
            "audio/mp4", "audio/m4a", "audio/x-m4a" -> "m4a"
            "audio/flac", "audio/x-flac" -> "flac"
            "audio/opus" -> "opus"
            "audio/ogg", "application/ogg" -> "ogg"
            "audio/wav", "audio/x-wav" -> "wav"
            "audio/aac" -> "aac"
            "audio/webm" -> "webm"
            else -> "mp3"
        }
    }

    fun extractFolderName(relativePath: String?, legacyDataPath: String?): String {
        val rel = relativePath
            ?.replace('\\', '/')
            ?.trim('/')
            ?.split('/')
            ?.lastOrNull { it.isNotBlank() }
        if (!rel.isNullOrBlank()) return rel

        val parentName = legacyDataPath
            ?.takeIf { it.isNotBlank() }
            ?.let { path ->
                val normalized = path.replace('\\', '/')
                val dir = normalized.substringBeforeLast('/', "")
                dir.substringAfterLast('/', "")
            }
            ?.takeIf { it.isNotBlank() }
        return parentName ?: "Celular"
    }

    fun extractMediaStoreId(uriString: String?): Long? {
        if (uriString.isNullOrBlank() || !uriString.startsWith("content://")) return null
        val tail = uriString.substringAfterLast('/', "").substringBefore('?')
        return tail.toLongOrNull()
    }

    fun deduplicateAgainstRoom(
        deviceTracks: List<DeviceAudioTrack>,
        yspAudios: List<MediaEntity>
    ): List<DeviceAudioTrack> {
        if (yspAudios.isEmpty()) return deviceTracks

        val yspContentUris = yspAudios.mapNotNull { it.contentUri?.lowercase() }.toSet()
        val yspMediaStoreIds = yspAudios.mapNotNull { extractMediaStoreId(it.contentUri) }.toSet()
        val yspFingerprints = yspAudios.map {
            Triple(
                it.title.trim().lowercase(),
                it.durationMs / 1000L,
                it.fileSizeBytes
            )
        }.toSet()

        return deviceTracks.filter { track ->
            val contentUriLower = track.media.contentUri?.lowercase()
            if (contentUriLower != null && contentUriLower in yspContentUris) return@filter false
            if (track.mediaStoreId in yspMediaStoreIds) return@filter false

            val fp = Triple(
                track.media.title.trim().lowercase(),
                track.media.durationMs / 1000L,
                track.media.fileSizeBytes
            )
            if (track.media.fileSizeBytes > 0L && fp in yspFingerprints) return@filter false

            true
        }
    }
}

@Singleton
class DeviceAudioScanner @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val albumArtBaseUri: Uri = Uri.parse("content://media/external/audio/albumart")

    fun requiredPermission(): String = DeviceAudioFilter.requiredAudioPermission()

    fun hasAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            requiredPermission()
        ) == PackageManager.PERMISSION_GRANTED
    }

    suspend fun scanDeviceAudio(): List<DeviceAudioTrack> = withContext(Dispatchers.IO) {
        if (!hasAudioPermission()) return@withContext emptyList()

        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM_ID)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.SIZE)
            add(MediaStore.Audio.Media.MIME_TYPE)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            add(MediaStore.Audio.Media.DATE_ADDED)
            add(MediaStore.Audio.Media.IS_MUSIC)
            add(MediaStore.Audio.Media.IS_RINGTONE)
            add(MediaStore.Audio.Media.IS_ALARM)
            add(MediaStore.Audio.Media.IS_NOTIFICATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Audio.Media.RELATIVE_PATH)
            } else {
                @Suppress("DEPRECATION")
                add(MediaStore.Audio.Media.DATA)
            }
        }.toTypedArray()

        val tracks = mutableListOf<DeviceAudioTrack>()
        val sortOrder = "${MediaStore.Audio.Media.DATE_ADDED} DESC"

        runCatching {
            context.contentResolver.query(
                collection,
                projection,
                null,
                null,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                val displayNameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                val dateAddedCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                val isMusicCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.IS_MUSIC)
                val isRingtoneCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.IS_RINGTONE)
                val isAlarmCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.IS_ALARM)
                val isNotifCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.IS_NOTIFICATION)
                val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                } else -1
                @Suppress("DEPRECATION")
                val dataCol = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                } else -1

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val rawTitle = cursor.getString(titleCol)
                    val rawArtist = cursor.getString(artistCol)
                    val albumId = cursor.getLong(albumIdCol)
                    val durationMs = cursor.getLong(durationCol).coerceAtLeast(0L)
                    val sizeBytes = cursor.getLong(sizeCol).coerceAtLeast(0L)
                    val mimeType = cursor.getString(mimeCol)
                    val displayName = cursor.getString(displayNameCol)
                    val dateAddedSec = cursor.getLong(dateAddedCol).coerceAtLeast(0L)
                    val isMusic = cursor.getInt(isMusicCol) != 0
                    val isRingtone = cursor.getInt(isRingtoneCol) != 0
                    val isAlarm = cursor.getInt(isAlarmCol) != 0
                    val isNotification = cursor.getInt(isNotifCol) != 0
                    val relativePath = if (relPathCol >= 0) cursor.getString(relPathCol) else null
                    val legacyDataPath = if (dataCol >= 0) cursor.getString(dataCol) else null

                    if (legacyDataPath != null && !File(legacyDataPath).exists()) {
                        continue
                    }

                    val include = DeviceAudioFilter.shouldIncludeAudio(
                        displayName = displayName,
                        relativeOrFullPath = relativePath ?: legacyDataPath,
                        mimeType = mimeType,
                        durationMs = durationMs,
                        sizeBytes = sizeBytes,
                        isMusic = isMusic,
                        isRingtone = isRingtone,
                        isAlarm = isAlarm,
                        isNotification = isNotification
                    )
                    if (!include) continue

                    val contentUri = ContentUris.withAppendedId(collection, id).toString()
                    val artworkUri = if (albumId > 0L) {
                        ContentUris.withAppendedId(albumArtBaseUri, albumId).toString()
                    } else null
                    val folderName = DeviceAudioFilter.extractFolderName(relativePath, legacyDataPath)
                    val container = DeviceAudioFilter.inferExtension(displayName, mimeType)

                    tracks += DeviceAudioTrack(
                        media = MediaEntity(
                            id = "device_audio_$id",
                            title = DeviceAudioFilter.cleanTitle(rawTitle, displayName),
                            artist = DeviceAudioFilter.cleanArtist(rawArtist),
                            filePath = legacyDataPath ?: contentUri,
                            contentUri = contentUri,
                            thumbnailUrl = artworkUri,
                            mediaType = MediaType.AUDIO,
                            durationMs = durationMs,
                            fileSizeBytes = sizeBytes,
                            container = container,
                            sourceUrl = DeviceAudioFilter.DEVICE_LOCAL_SOURCE_TAG,
                            addedAt = if (dateAddedSec > 0L) dateAddedSec * 1000L else System.currentTimeMillis()
                        ),
                        folderName = folderName,
                        mediaStoreId = id
                    )
                }
            }
        }

        tracks
    }
}
