package com.ysp.player

import android.Manifest
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import com.ysp.player.core.datastore.PreferencesRepository
import com.ysp.player.core.datastore.YspPreferences
import com.ysp.player.core.designsystem.YspTheme
import com.ysp.player.core.download.DownloadRepository
import com.ysp.player.core.engine.UrlDetector
import com.ysp.player.core.player.PlayerController
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var playerController: PlayerController

    @Inject
    lateinit var preferencesRepository: PreferencesRepository

    @Inject
    lateinit var downloadRepository: DownloadRepository

    private val activityScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val pendingSharedUrl = mutableStateOf<String?>(null)

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Granted or denied — downloads still run cleanly */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNotificationPermissionIfNeeded()
        handleIncomingIntent(intent)
        activityScope.launch { downloadRepository.resumePendingQueueIfNeeded() }

        setContent {
            val prefs by preferencesRepository.preferencesFlow.collectAsState(initial = YspPreferences())
            YspTheme(useDynamicColor = prefs.useDynamicColor) {
                YspApp(
                    playerController = playerController,
                    pendingSharedUrl = pendingSharedUrl.value,
                    onSharedUrlConsumed = { pendingSharedUrl.value = null },
                    onRequestPip = { tryEnterPip() }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val autoPipEnabled = runCatching {
            runBlocking { preferencesRepository.preferencesFlow.first().autoPipOnLeave }
        }.getOrDefault(true)

        if (autoPipEnabled && playerController.isActivelyPlayingVideo()) {
            tryEnterPip()
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        playerController.setPipMode(isInPictureInPictureMode)
    }

    private fun tryEnterPip() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        ) {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .build()
            enterPictureInPictureMode(params)
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(EXTRA_OPEN_PLAYER, false)) {
            playerController.openFullPlayer()
        }
        if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
            val extracted = UrlDetector.extractFirstUrl(sharedText)
            if (!extracted.isNullOrBlank()) {
                pendingSharedUrl.value = extracted
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    companion object {
        const val EXTRA_OPEN_PLAYER = "extra_open_player"
    }
}
