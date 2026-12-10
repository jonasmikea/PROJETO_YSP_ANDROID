package com.ysp.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.hilt.navigation.compose.hiltViewModel
import com.ysp.player.core.designsystem.YspColors
import com.ysp.player.core.player.PlayerController
import com.ysp.player.feature.browser.BrowserScreen
import com.ysp.player.feature.downloads.DownloadsScreen
import com.ysp.player.feature.downloadsheet.DownloadBottomSheet
import com.ysp.player.feature.downloadsheet.DownloadSheetViewModel
import com.ysp.player.feature.home.HomeScreen
import com.ysp.player.feature.library.LibraryScreen
import com.ysp.player.feature.player.FullPlayerScreen
import com.ysp.player.feature.player.MiniPlayerBar
import com.ysp.player.feature.settings.SettingsScreen
import com.ysp.player.feature.update.AppUpdateDialog
import com.ysp.player.feature.update.AppUpdateViewModel
import kotlinx.coroutines.launch

enum class YspTab(val label: String, val icon: ImageVector) {
    HOME("Início", Icons.Rounded.Home),
    BROWSER("Navegador", Icons.Rounded.Public),
    DOWNLOADS("Downloads", Icons.Rounded.Download),
    LIBRARY("Biblioteca", Icons.Rounded.VideoLibrary)
}

@Composable
fun YspApp(
    playerController: PlayerController,
    pendingSharedUrl: String?,
    onSharedUrlConsumed: () -> Unit,
    onRequestPip: () -> Unit,
    downloadSheetViewModel: DownloadSheetViewModel = hiltViewModel(),
    appUpdateViewModel: AppUpdateViewModel = hiltViewModel()
) {
    val playerState by playerController.uiState.collectAsState()
    val mediaPlayer by playerController.playerInstance.collectAsState()
    val sheetState by downloadSheetViewModel.state.collectAsState()
    val appUpdateState by appUpdateViewModel.updateState.collectAsState()
    val dismissedUpdateTag by appUpdateViewModel.dismissedTag.collectAsState()
    val uiScope = rememberCoroutineScope()

    var currentTab by rememberSaveable { mutableStateOf(YspTab.HOME) }
    var browserUrl by rememberSaveable { mutableStateOf("https://m.youtube.com") }
    var showSettings by rememberSaveable { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(pendingSharedUrl) {
        if (!pendingSharedUrl.isNullOrBlank()) {
            downloadSheetViewModel.inspectUrl(pendingSharedUrl)
            onSharedUrlConsumed()
        }
    }

    LaunchedEffect(Unit) {
        downloadSheetViewModel.messages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (!playerState.isInPipMode) {
            Scaffold(
                containerColor = YspColors.Obsidian,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    if (!showSettings) {
                        Column {
                            if (playerState.currentItem != null && !playerState.isFullPlayerOpen) {
                                MiniPlayerBar(
                                    state = playerState,
                                    onExpand = { playerController.openFullPlayer() },
                                    onTogglePlayPause = { playerController.togglePlayPause() },
                                    onClose = { playerController.stopAndDismiss() }
                                )
                            }
                            NavigationBar(
                                containerColor = YspColors.Surface1,
                                contentColor = YspColors.TextPrimary
                            ) {
                                YspTab.entries.forEach { tab ->
                                    NavigationBarItem(
                                        selected = currentTab == tab,
                                        onClick = { currentTab = tab },
                                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                                        label = { Text(tab.label) },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.primary,
                                            selectedTextColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = YspColors.CrimsonContainer,
                                            unselectedIconColor = YspColors.TextSecondary,
                                            unselectedTextColor = YspColors.TextSecondary
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (showSettings) {
                        SettingsScreen(onBack = { showSettings = false })
                    } else {
                        when (currentTab) {
                            YspTab.HOME -> HomeScreen(
                                onInspectUrl = downloadSheetViewModel::inspectUrl,
                                onOpenInBrowser = { url ->
                                    browserUrl = url
                                    currentTab = YspTab.BROWSER
                                },
                                onOpenSettings = { showSettings = true }
                            )

                            YspTab.BROWSER -> BrowserScreen(
                                initialUrl = browserUrl,
                                onInspectUrl = downloadSheetViewModel::inspectUrl
                            )

                            YspTab.DOWNLOADS -> DownloadsScreen()

                            YspTab.LIBRARY -> LibraryScreen(
                                onReinspectUrl = downloadSheetViewModel::inspectUrl,
                                onOpenSettings = { showSettings = true }
                            )
                        }
                    }
                }
            }
        }

        // Full-Screen Media Player Overlay (Video / Audio / PiP)
        AnimatedVisibility(
            visible = playerState.currentItem != null && (playerState.isFullPlayerOpen || playerState.isInPipMode),
            enter = slideInVertically { it },
            exit = slideOutVertically { it }
        ) {
            FullPlayerScreen(
                state = playerState,
                player = mediaPlayer,
                controller = playerController,
                onRequestPip = onRequestPip,
                onRequestDownload = { url ->
                    playerController.minimizePlayer()
                    downloadSheetViewModel.inspectUrl(url)
                }
            )
        }

        // Global Snaptube-Style Format, Playlist & Stream BottomSheet
        DownloadBottomSheet(
            state = sheetState,
            onDismiss = downloadSheetViewModel::dismiss,
            onRetrySingle = downloadSheetViewModel::inspectSingleMedia,
            onRetryPlaylist = downloadSheetViewModel::inspectPlaylist,
            onChooseSingleVideo = downloadSheetViewModel::inspectSingleMedia,
            onChoosePlaylist = downloadSheetViewModel::inspectPlaylist,
            onDownloadSelected = downloadSheetViewModel::startDownload,
            onPlaylistDownloadSelected = downloadSheetViewModel::startPlaylistDownload,
            onStreamSelected = downloadSheetViewModel::streamNow
        )

        // Automatic App Update Prompt & In-App Installer Dialog
        AppUpdateDialog(
            state = appUpdateState,
            dismissedTag = dismissedUpdateTag,
            onDismiss = appUpdateViewModel::dismissForTag,
            onStartDownload = appUpdateViewModel::startDownload,
            onCancelDownload = appUpdateViewModel::cancelDownload,
            onInstallApk = appUpdateViewModel::installApk,
            onMessage = { msg -> uiScope.launch { snackbarHostState.showSnackbar(msg) } }
        )
    }
}
