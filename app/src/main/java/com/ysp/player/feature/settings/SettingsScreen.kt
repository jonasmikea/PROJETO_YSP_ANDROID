package com.ysp.player.feature.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ysp.player.core.designsystem.YspColors
import com.ysp.player.core.download.BatteryOptimizationHelper
import com.ysp.player.core.update.AppUpdateStatus
import com.ysp.player.core.update.InstallLaunchResult
import com.ysp.player.core.util.FormatUtils

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val prefs by viewModel.preferences.collectAsState()
    val engine by viewModel.engineState.collectAsState()
    val appUpdate by viewModel.appUpdateState.collectAsState()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var installHint by remember { mutableStateOf<String?>(null) }
    var ignoringBatteryOpt by remember {
        mutableStateOf(BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                ignoringBatteryOpt = BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(YspColors.Obsidian)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Voltar", tint = YspColors.TextPrimary)
            }
            Text(
                text = "Configurações",
                style = MaterialTheme.typography.headlineSmall,
                color = YspColors.TextPrimary
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // App Auto-Update Card (GitHub Releases APK updater)
            item {
                SettingsSectionCard(title = "Atualização do Aplicativo (YSP)") {
                    Text(
                        text = "Versão instalada: v${appUpdate.currentVersion}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = YspColors.TextSecondary
                    )

                    appUpdate.info?.let { info ->
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Nova versão disponível: v${info.latestVersion}" +
                                if (info.fileSizeBytes > 0L) " (${FormatUtils.formatFileSize(info.fileSizeBytes)})" else "",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (info.notes.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = info.notes,
                                style = MaterialTheme.typography.bodySmall,
                                color = YspColors.TextSecondary
                            )
                        }
                    }

                    (installHint ?: appUpdate.message)?.let { msg ->
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (appUpdate.status == AppUpdateStatus.UP_TO_DATE) {
                                YspColors.Emerald
                            } else {
                                YspColors.TextSecondary
                            }
                        )
                    }

                    if (appUpdate.status == AppUpdateStatus.DOWNLOADING) {
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = { appUpdate.progress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(4.dp))
                        val pct = (appUpdate.progress * 100).toInt()
                        Text(
                            text = "$pct% · ${FormatUtils.formatFileSize(appUpdate.downloadedBytes)} / ${FormatUtils.formatFileSize(appUpdate.totalBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = YspColors.TextSecondary
                        )
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = {
                                installHint = null
                                viewModel.checkForAppUpdate()
                            },
                            enabled = appUpdate.status != AppUpdateStatus.CHECKING &&
                                appUpdate.status != AppUpdateStatus.DOWNLOADING,
                            modifier = Modifier.weight(1f)
                        ) {
                            if (appUpdate.status == AppUpdateStatus.CHECKING) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text("Verificar")
                        }

                        when (appUpdate.status) {
                            AppUpdateStatus.AVAILABLE -> {
                                Button(
                                    onClick = {
                                        installHint = null
                                        viewModel.downloadAppUpdate()
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Baixar APK")
                                }
                            }
                            AppUpdateStatus.DOWNLOADING -> {
                                OutlinedButton(
                                    onClick = { viewModel.cancelAppUpdateDownload() },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Cancelar")
                                }
                            }
                            AppUpdateStatus.READY_TO_INSTALL -> {
                                Button(
                                    onClick = {
                                        installHint = when (viewModel.installAppUpdate(context)) {
                                            InstallLaunchResult.NEEDS_PERMISSION ->
                                                "Permita 'Instalar apps desconhecidos' para o YSP e toque em Instalar novamente."
                                            InstallLaunchResult.MISSING_FILE ->
                                                "Arquivo APK não encontrado. Baixe novamente."
                                            InstallLaunchResult.FAILED ->
                                                "Não foi possível abrir o instalador do Android."
                                            InstallLaunchResult.LAUNCHED -> null
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.SystemUpdateAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Instalar APK")
                                }
                            }
                            else -> Unit
                        }
                    }
                }
            }

            // yt-dlp Engine Card (YTDLnis style updater)
            item {
                SettingsSectionCard(title = "Motor de Download (yt-dlp + FFmpeg)") {
                    Text(
                        text = "Versão atual: ${engine.ytDlpVersion}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = YspColors.TextSecondary
                    )
                    engine.statusMessage?.let { msg ->
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { viewModel.updateYtDlp(nightly = false) },
                            enabled = !engine.isUpdating,
                            modifier = Modifier.weight(1f)
                        ) {
                            if (engine.isUpdating) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.SystemUpdateAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text("Atualizar Estável")
                        }
                        OutlinedButton(
                            onClick = { viewModel.updateYtDlp(nightly = true) },
                            enabled = !engine.isUpdating,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Canal Nightly")
                        }
                    }
                }
            }

            // Download Preferences
            item {
                SettingsSectionCard(title = "Preferências de Download") {
                    Text("Qualidade padrão de vídeo", style = MaterialTheme.typography.labelLarge, color = YspColors.TextSecondary)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("2160", "1080", "720", "480").forEach { q ->
                            FilterChip(
                                selected = prefs.defaultVideoQuality == q,
                                onClick = { viewModel.setVideoQuality(q) },
                                label = { Text("${q}p") }
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Text("Formato padrão de áudio", style = MaterialTheme.typography.labelLarge, color = YspColors.TextSecondary)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("mp3", "m4a", "opus").forEach { fmt ->
                            FilterChip(
                                selected = prefs.defaultAudioFormat == fmt,
                                onClick = { viewModel.setAudioFormat(fmt) },
                                label = { Text(fmt.uppercase()) }
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    SettingsSwitchRow(
                        title = "Embutir capa e metadados",
                        subtitle = "Adiciona título, artista e thumbnail no arquivo MP3/M4A/MP4",
                        checked = prefs.embedThumbnailAndMetadata,
                        onCheckedChange = viewModel::setEmbedMetadata
                    )
                    SettingsSwitchRow(
                        title = "Aceleração multi-conexão (Aria2c)",
                        subtitle = "Usa 8 conexões paralelas para acelerar downloads compatíveis",
                        checked = prefs.useAria2c,
                        onCheckedChange = viewModel::setUseAria2c
                    )
                }
            }

            // Playlist Download Preferences
            item {
                SettingsSectionCard(title = "Downloads de Playlist") {
                    SettingsSwitchRow(
                        title = "Baixar playlists apenas no Wi-Fi",
                        subtitle = "Pausa automaticamente a fila de playlists quando estiver em dados móveis",
                        checked = prefs.playlistWifiOnly,
                        onCheckedChange = viewModel::setPlaylistWifiOnly
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Downloads simultâneos por lote",
                        style = MaterialTheme.typography.labelLarge,
                        color = YspColors.TextSecondary
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = prefs.playlistMaxConcurrent == 1,
                            onClick = { viewModel.setPlaylistMaxConcurrent(1) },
                            label = { Text("1 · Sequencial (Seguro)") }
                        )
                        FilterChip(
                            selected = prefs.playlistMaxConcurrent == 2,
                            onClick = { viewModel.setPlaylistMaxConcurrent(2) },
                            label = { Text("2 · Paralelo") }
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = if (ignoringBatteryOpt) {
                            "Segundo plano liberado (sem restrição de bateria)"
                        } else {
                            "Restrição de bateria ativa: o Android pode pausar playlists longas com a tela bloqueada."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (ignoringBatteryOpt) YspColors.Emerald else YspColors.TextSecondary
                    )
                    if (!ignoringBatteryOpt) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { BatteryOptimizationHelper.requestIgnoreBatteryOptimizations(context) }
                        ) {
                            Icon(Icons.Rounded.BatteryChargingFull, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Permitir downloads em 2º plano")
                        }
                    }
                }
            }

            // Player & Visual Preferences
            item {
                SettingsSectionCard(title = "Reprodutor & Aparência") {
                    SettingsSwitchRow(
                        title = "Picture-in-Picture automático",
                        subtitle = "Abre janela flutuante ao sair do app durante reprodução de vídeo",
                        checked = prefs.autoPipOnLeave,
                        onCheckedChange = viewModel::setAutoPip
                    )
                    SettingsSwitchRow(
                        title = "Material You (Cores Dinâmicas)",
                        subtitle = "Adapta o tema escuro às cores do papel de parede (Android 12+)",
                        checked = prefs.useDynamicColor,
                        onCheckedChange = viewModel::setDynamicColor
                    )
                }
            }

            // Storage & Cache
            item {
                SettingsSectionCard(title = "Armazenamento") {
                    Text(
                        text = "Vídeos salvos em Movies/YSP · Áudios salvos em Music/YSP",
                        style = MaterialTheme.typography.bodyMedium,
                        color = YspColors.TextSecondary
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(onClick = viewModel::clearTempCache) {
                        Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Limpar cache temporário")
                    }
                }
            }

            // SAC / Bug Report & Suggestions
            item {
                SettingsSectionCard(title = "SAC — Sugestões & Relatar Bug") {
                    Text(
                        text = "Encontrou um erro ou quer sugerir uma melhoria? O formulário já abre preenchido com sua versão (v${appUpdate.currentVersion}).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = YspColors.TextSecondary
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                val ver = Uri.encode(appUpdate.currentVersion)
                                val url = "https://jonasmikea.github.io/Projetos_DEV_JM/sac.html?app=ysp-android&platform=Android&v=$ver&kind=bug"
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Relatar Bug")
                        }
                        OutlinedButton(
                            onClick = {
                                val ver = Uri.encode(appUpdate.currentVersion)
                                val url = "https://jonasmikea.github.io/Projetos_DEV_JM/sac.html?app=ysp-android&platform=Android&v=$ver&kind=sugestao"
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Sugestão")
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(80.dp)) }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = YspColors.Surface1,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = YspColors.TextPrimary
            )
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = YspColors.TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = YspColors.TextSecondary)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
