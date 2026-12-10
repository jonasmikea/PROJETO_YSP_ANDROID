package com.ysp.player.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.yspDataStore: DataStore<Preferences> by preferencesDataStore(name = "ysp_settings")

data class YspPreferences(
    val defaultVideoQuality: String = "1080",
    val defaultAudioFormat: String = "mp3",
    val defaultAudioBitrate: String = "192",
    val useDynamicColor: Boolean = false,
    val useAria2c: Boolean = false,
    val embedThumbnailAndMetadata: Boolean = true,
    val autoPipOnLeave: Boolean = true,
    val playlistWifiOnly: Boolean = false,
    val playlistMaxConcurrent: Int = 1
)

@Singleton
class PreferencesRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val DEFAULT_VIDEO_QUALITY = stringPreferencesKey("default_video_quality")
        val DEFAULT_AUDIO_FORMAT = stringPreferencesKey("default_audio_format")
        val DEFAULT_AUDIO_BITRATE = stringPreferencesKey("default_audio_bitrate")
        val USE_DYNAMIC_COLOR = booleanPreferencesKey("use_dynamic_color")
        val USE_ARIA2C = booleanPreferencesKey("use_aria2c")
        val EMBED_METADATA = booleanPreferencesKey("embed_metadata")
        val AUTO_PIP = booleanPreferencesKey("auto_pip")
        val PLAYLIST_WIFI_ONLY = booleanPreferencesKey("playlist_wifi_only")
        val PLAYLIST_MAX_CONCURRENT = intPreferencesKey("playlist_max_concurrent")
    }

    val preferencesFlow: Flow<YspPreferences> = context.yspDataStore.data.map { prefs ->
        YspPreferences(
            defaultVideoQuality = prefs[Keys.DEFAULT_VIDEO_QUALITY] ?: "1080",
            defaultAudioFormat = prefs[Keys.DEFAULT_AUDIO_FORMAT] ?: "mp3",
            defaultAudioBitrate = prefs[Keys.DEFAULT_AUDIO_BITRATE] ?: "192",
            useDynamicColor = prefs[Keys.USE_DYNAMIC_COLOR] ?: false,
            useAria2c = prefs[Keys.USE_ARIA2C] ?: false,
            embedThumbnailAndMetadata = prefs[Keys.EMBED_METADATA] ?: true,
            autoPipOnLeave = prefs[Keys.AUTO_PIP] ?: true,
            playlistWifiOnly = prefs[Keys.PLAYLIST_WIFI_ONLY] ?: false,
            playlistMaxConcurrent = (prefs[Keys.PLAYLIST_MAX_CONCURRENT] ?: 1).coerceIn(1, 2)
        )
    }

    suspend fun setDefaultVideoQuality(quality: String) {
        context.yspDataStore.edit { it[Keys.DEFAULT_VIDEO_QUALITY] = quality }
    }

    suspend fun setDefaultAudioFormat(format: String) {
        context.yspDataStore.edit { it[Keys.DEFAULT_AUDIO_FORMAT] = format }
    }

    suspend fun setDefaultAudioBitrate(bitrate: String) {
        context.yspDataStore.edit { it[Keys.DEFAULT_AUDIO_BITRATE] = bitrate }
    }

    suspend fun setUseDynamicColor(enabled: Boolean) {
        context.yspDataStore.edit { it[Keys.USE_DYNAMIC_COLOR] = enabled }
    }

    suspend fun setUseAria2c(enabled: Boolean) {
        context.yspDataStore.edit { it[Keys.USE_ARIA2C] = enabled }
    }

    suspend fun setEmbedMetadata(enabled: Boolean) {
        context.yspDataStore.edit { it[Keys.EMBED_METADATA] = enabled }
    }

    suspend fun setAutoPip(enabled: Boolean) {
        context.yspDataStore.edit { it[Keys.AUTO_PIP] = enabled }
    }

    suspend fun setPlaylistWifiOnly(enabled: Boolean) {
        context.yspDataStore.edit { it[Keys.PLAYLIST_WIFI_ONLY] = enabled }
    }

    suspend fun setPlaylistMaxConcurrent(count: Int) {
        context.yspDataStore.edit { it[Keys.PLAYLIST_MAX_CONCURRENT] = count.coerceIn(1, 2) }
    }
}
