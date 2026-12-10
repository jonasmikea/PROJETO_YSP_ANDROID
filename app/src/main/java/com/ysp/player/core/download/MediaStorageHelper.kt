package com.ysp.player.core.download

import android.content.ContentValues
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.ysp.player.core.model.MediaType
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileInputStream
import javax.inject.Inject
import javax.inject.Singleton

data class SavedMediaResult(
    val filePath: String,
    val contentUri: String?,
    val fileSizeBytes: Long,
    val durationMs: Long,
    val extension: String
)

@Singleton
class MediaStorageHelper @Inject constructor(
    @ApplicationContext private val context: Context
) {
    fun getWorkDirectory(downloadId: String): File {
        val base = File(context.getExternalFilesDir(null) ?: context.filesDir, "ysp_work/$downloadId")
        if (!base.exists()) base.mkdirs()
        return base
    }

    fun getAppMediaDirectory(mediaType: MediaType, subfolderName: String? = null): File {
        val sub = if (mediaType == MediaType.AUDIO) "YSP_Audio" else "YSP_Video"
        val base = File(context.getExternalFilesDir(null) ?: context.filesDir, sub)
        val dir = if (!subfolderName.isNullOrBlank()) File(base, subfolderName) else base
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun publishToStorage(
        sourceFile: File,
        displayTitle: String,
        artist: String,
        mediaType: MediaType,
        fallbackDurationSec: Long,
        subfolderName: String? = null
    ): SavedMediaResult {
        val extension = sourceFile.extension.lowercase().ifBlank {
            if (mediaType == MediaType.AUDIO) "mp3" else "mp4"
        }
        val mimeType = mimeTypeFor(extension, mediaType)
        val durationMs = extractDurationMs(sourceFile) ?: (fallbackDurationSec * 1000L)

        // Always keep an accessible copy in app media storage or export cleanly to MediaStore
        val finalFileName = "${sourceFile.nameWithoutExtension}.$extension"
        val exportedUri = exportToPublicMediaStore(
            sourceFile = sourceFile,
            fileName = finalFileName,
            title = displayTitle,
            artist = artist,
            mimeType = mimeType,
            mediaType = mediaType,
            subfolderName = subfolderName
        )

        val localDir = getAppMediaDirectory(mediaType, subfolderName)
        val localTarget = File(localDir, finalFileName)
        if (exportedUri != null) {
            // Public MediaStore succeeded; remove temp working file so we don't duplicate gigabytes
            val size = sourceFile.length()
            sourceFile.delete()
            return SavedMediaResult(
                filePath = exportedUri.toString(),
                contentUri = exportedUri.toString(),
                fileSizeBytes = size,
                durationMs = durationMs,
                extension = extension
            )
        } else {
            sourceFile.copyTo(localTarget, overwrite = true)
            sourceFile.delete()
            return SavedMediaResult(
                filePath = localTarget.absolutePath,
                contentUri = Uri.fromFile(localTarget).toString(),
                fileSizeBytes = localTarget.length(),
                durationMs = durationMs,
                extension = extension
            )
        }
    }

    private fun exportToPublicMediaStore(
        sourceFile: File,
        fileName: String,
        title: String,
        artist: String,
        mimeType: String,
        mediaType: MediaType,
        subfolderName: String?
    ): Uri? {
        return runCatching {
            val resolver = context.contentResolver
            val collection = if (mediaType == MediaType.AUDIO) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                } else {
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                }
            } else {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                } else {
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                }
            }

            val baseRel = if (mediaType == MediaType.AUDIO) {
                "${Environment.DIRECTORY_MUSIC}/YSP"
            } else {
                "${Environment.DIRECTORY_MOVIES}/YSP"
            }
            val relativePath = if (!subfolderName.isNullOrBlank()) "$baseRel/$subfolderName" else baseRel

            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.TITLE, title)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                if (mediaType == MediaType.AUDIO) {
                    put(MediaStore.Audio.AudioColumns.ARTIST, artist)
                    put(MediaStore.Audio.AudioColumns.IS_MUSIC, 1)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
            }

            val uri = resolver.insert(collection, values) ?: return null
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(sourceFile).use { input ->
                    input.copyTo(out)
                }
            } ?: return null

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val completeValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                resolver.update(uri, completeValues, null, null)
            }
            uri
        }.getOrNull()
    }

    private fun extractDurationMs(file: File): Long? = runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        } finally {
            retriever.release()
        }
    }.getOrNull()

    fun deleteMediaBackingFile(filePath: String, contentUri: String?) {
        runCatching {
            if (!contentUri.isNullOrBlank() && contentUri.startsWith("content://")) {
                context.contentResolver.delete(Uri.parse(contentUri), null, null)
            } else {
                val file = File(filePath)
                if (file.exists()) file.delete()
            }
        }
    }

    fun clearWorkCache(): Long {
        val workRoot = File(context.getExternalFilesDir(null) ?: context.filesDir, "ysp_work")
        val cacheDir = context.cacheDir
        var freed = 0L
        if (workRoot.exists()) {
            freed += workRoot.walkBottomUp().sumOf { if (it.isFile) it.length() else 0L }
            workRoot.deleteRecursively()
        }
        if (cacheDir.exists()) {
            cacheDir.listFiles()?.forEach { child ->
                freed += child.walkBottomUp().sumOf { if (it.isFile) it.length() else 0L }
                child.deleteRecursively()
            }
        }
        return freed
    }

    private fun mimeTypeFor(ext: String, mediaType: MediaType): String = when (ext) {
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "opus" -> "audio/opus"
        "ogg" -> "audio/ogg"
        "wav" -> "audio/wav"
        "webm" -> if (mediaType == MediaType.AUDIO) "audio/webm" else "video/webm"
        "mkv" -> "video/x-matroska"
        else -> if (mediaType == MediaType.AUDIO) "audio/mpeg" else "video/mp4"
    }
}
