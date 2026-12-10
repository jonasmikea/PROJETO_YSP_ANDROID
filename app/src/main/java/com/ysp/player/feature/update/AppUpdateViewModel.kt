package com.ysp.player.feature.update

import android.content.Context
import androidx.lifecycle.ViewModel
import com.ysp.player.core.update.AppUpdateManager
import com.ysp.player.core.update.AppUpdateUiState
import com.ysp.player.core.update.InstallLaunchResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

@HiltViewModel
class AppUpdateViewModel @Inject constructor(
    private val appUpdateManager: AppUpdateManager
) : ViewModel() {

    val updateState: StateFlow<AppUpdateUiState> = appUpdateManager.state

    private val _dismissedTag = MutableStateFlow<String?>(null)
    val dismissedTag: StateFlow<String?> = _dismissedTag.asStateFlow()

    init {
        appUpdateManager.checkOnStartupOnce()
    }

    fun dismissForTag(tag: String) {
        _dismissedTag.value = tag
    }

    fun startDownload() {
        appUpdateManager.startDownload()
    }

    fun cancelDownload() {
        appUpdateManager.cancelDownload()
    }

    fun installApk(context: Context): InstallLaunchResult {
        return appUpdateManager.installDownloadedApk(context)
    }
}
