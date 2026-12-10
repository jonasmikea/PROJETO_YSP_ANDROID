package com.ysp.player.feature.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ysp.player.core.datastore.PreferencesRepository
import com.ysp.player.core.datastore.YspPreferences
import com.ysp.player.core.download.MediaStorageHelper
import com.ysp.player.core.engine.EngineUpdateStatus
import com.ysp.player.core.engine.YoutubeDLEngine
import com.ysp.player.core.update.AppUpdateManager
import com.ysp.player.core.update.AppUpdateUiState
import com.ysp.player.core.update.InstallLaunchResult
import com.ysp.player.core.util.FormatUtils
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsEngineState(
    val ytDlpVersion: String = "Carregando...",
    val isUpdating: Boolean = false,
    val statusMessage: String? = null
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val preferencesRepository: PreferencesRepository,
    private val youtubeDLEngine: YoutubeDLEngine,
    private val storageHelper: MediaStorageHelper,
    private val appUpdateManager: AppUpdateManager
) : ViewModel() {

    val preferences: StateFlow<YspPreferences> = preferencesRepository.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), YspPreferences())

    val appUpdateState: StateFlow<AppUpdateUiState> = appUpdateManager.state

    private val _engineState = MutableStateFlow(SettingsEngineState())
    val engineState: StateFlow<SettingsEngineState> = _engineState.asStateFlow()

    fun checkForAppUpdate() {
        viewModelScope.launch {
            appUpdateManager.checkForUpdates(silent = false)
        }
    }

    fun downloadAppUpdate() {
        appUpdateManager.startDownload()
    }

    fun cancelAppUpdateDownload() {
        appUpdateManager.cancelDownload()
    }

    fun installAppUpdate(context: Context): InstallLaunchResult {
        return appUpdateManager.installDownloadedApk(context)
    }

    init {
        refreshVersion()
    }

    fun refreshVersion() {
        viewModelScope.launch {
            val ver = youtubeDLEngine.getVersion()
            _engineState.update { it.copy(ytDlpVersion = ver) }
        }
    }

    fun updateYtDlp(nightly: Boolean) {
        if (_engineState.value.isUpdating) return
        _engineState.update { it.copy(isUpdating = true, statusMessage = "Verificando atualização do yt-dlp...") }
        viewModelScope.launch {
            val status = youtubeDLEngine.updateBinary(nightly = nightly)
            val newVersion = youtubeDLEngine.getVersion()
            val message = when (status) {
                EngineUpdateStatus.UPDATED -> "yt-dlp atualizado com sucesso ($newVersion)"
                EngineUpdateStatus.ALREADY_UP_TO_DATE -> "yt-dlp já está na versão mais recente ($newVersion)"
                EngineUpdateStatus.FAILED -> "Não foi possível atualizar o yt-dlp. Verifique a conexão."
            }
            _engineState.update {
                it.copy(
                    ytDlpVersion = newVersion,
                    isUpdating = false,
                    statusMessage = message
                )
            }
        }
    }

    fun setVideoQuality(quality: String) {
        viewModelScope.launch { preferencesRepository.setDefaultVideoQuality(quality) }
    }

    fun setAudioFormat(format: String) {
        viewModelScope.launch { preferencesRepository.setDefaultAudioFormat(format) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setUseDynamicColor(enabled) }
    }

    fun setUseAria2c(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setUseAria2c(enabled) }
    }

    fun setEmbedMetadata(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setEmbedMetadata(enabled) }
    }

    fun setAutoPip(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setAutoPip(enabled) }
    }

    fun setPlaylistWifiOnly(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setPlaylistWifiOnly(enabled) }
    }

    fun setPlaylistMaxConcurrent(count: Int) {
        viewModelScope.launch { preferencesRepository.setPlaylistMaxConcurrent(count) }
    }

    fun clearTempCache() {
        viewModelScope.launch(Dispatchers.IO) {
            val freed = storageHelper.clearWorkCache()
            _engineState.update {
                it.copy(statusMessage = "Cache limpo: ${FormatUtils.formatFileSize(freed)} liberados.")
            }
        }
    }
}
