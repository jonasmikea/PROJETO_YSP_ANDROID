package com.ysp.player.feature.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.ysp.player.core.designsystem.YspColors
import com.ysp.player.core.update.AppUpdateStatus
import com.ysp.player.core.update.AppUpdateUiState
import com.ysp.player.core.update.InstallLaunchResult
import com.ysp.player.core.util.FormatUtils

@Composable
fun AppUpdateDialog(
    state: AppUpdateUiState,
    dismissedTag: String?,
    onDismiss: (String) -> Unit,
    onStartDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onInstallApk: (android.content.Context) -> InstallLaunchResult,
    onMessage: (String) -> Unit
) {
    val info = state.info ?: return
    val visible = when (state.status) {
        AppUpdateStatus.AVAILABLE -> dismissedTag != info.tagName
        AppUpdateStatus.DOWNLOADING, AppUpdateStatus.READY_TO_INSTALL -> true
        else -> false
    }
    if (!visible) return

    val context = LocalContext.current

    AlertDialog(
        onDismissRequest = {
            if (state.status != AppUpdateStatus.DOWNLOADING) {
                onDismiss(info.tagName)
            }
        },
        containerColor = YspColors.Surface1,
        titleContentColor = YspColors.TextPrimary,
        textContentColor = YspColors.TextSecondary,
        title = {
            Text(
                text = when (state.status) {
                    AppUpdateStatus.READY_TO_INSTALL -> "Atualização pronta (v${info.latestVersion})"
                    AppUpdateStatus.DOWNLOADING -> "Baixando YSP v${info.latestVersion}"
                    else -> "Nova versão disponível: v${info.latestVersion}"
                },
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Versão atual: v${info.currentVersion} → Nova: v${info.latestVersion}" +
                        if (info.fileSizeBytes > 0L) " (${FormatUtils.formatFileSize(info.fileSizeBytes)})" else "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = YspColors.TextPrimary
                )

                if (info.notes.isNotBlank() && state.status != AppUpdateStatus.DOWNLOADING) {
                    Text(
                        text = info.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = YspColors.TextSecondary
                    )
                }

                if (state.status == AppUpdateStatus.DOWNLOADING) {
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { state.progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    val pct = (state.progress * 100).toInt()
                    Text(
                        text = "$pct% · ${FormatUtils.formatFileSize(state.downloadedBytes)} / ${FormatUtils.formatFileSize(state.totalBytes)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = YspColors.TextSecondary
                    )
                }

                if (state.status == AppUpdateStatus.READY_TO_INSTALL) {
                    Text(
                        text = "APK baixado com sucesso. Toque em Instalar APK para atualizar mantendo seus dados e biblioteca.",
                        style = MaterialTheme.typography.bodySmall,
                        color = YspColors.TextSecondary
                    )
                }
            }
        },
        confirmButton = {
            when (state.status) {
                AppUpdateStatus.AVAILABLE -> {
                    Button(onClick = onStartDownload) {
                        Text("Baixar agora")
                    }
                }
                AppUpdateStatus.READY_TO_INSTALL -> {
                    Button(onClick = {
                        when (onInstallApk(context)) {
                            InstallLaunchResult.NEEDS_PERMISSION ->
                                onMessage("Permita 'Instalar apps desconhecidos' para o YSP e toque em Instalar novamente.")
                            InstallLaunchResult.MISSING_FILE ->
                                onMessage("APK não encontrado. Baixe a atualização novamente.")
                            InstallLaunchResult.FAILED ->
                                onMessage("Não foi possível abrir o instalador do Android.")
                            InstallLaunchResult.LAUNCHED -> Unit
                        }
                    }) {
                        Text("Instalar APK")
                    }
                }
                else -> Unit
            }
        },
        dismissButton = {
            when (state.status) {
                AppUpdateStatus.DOWNLOADING -> {
                    TextButton(onClick = onCancelDownload) {
                        Text("Cancelar")
                    }
                }
                else -> {
                    TextButton(onClick = { onDismiss(info.tagName) }) {
                        Text("Depois")
                    }
                }
            }
        }
    )
}
