package com.ysp.player.feature.downloads

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.ysp.player.core.database.DownloadEntity
import com.ysp.player.core.designsystem.YspColors
import com.ysp.player.core.download.BatteryOptimizationHelper
import com.ysp.player.core.model.DownloadStatus
import com.ysp.player.core.model.MediaType
import com.ysp.player.core.util.FormatUtils

@Composable
fun DownloadsScreen(
    viewModel: DownloadsViewModel = hiltViewModel()
) {
    val active by viewModel.activeDownloads.collectAsState()
    val completed by viewModel.completedDownloads.collectAsState()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var selectedTab by remember { mutableIntStateOf(0) }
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
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Downloads",
                style = MaterialTheme.typography.headlineSmall,
                color = YspColors.TextPrimary
            )
            if (selectedTab == 1 && completed.isNotEmpty()) {
                TextButton(onClick = viewModel::clearCompleted) {
                    Text("Limpar lista")
                }
            }
        }

        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = YspColors.Obsidian,
            contentColor = MaterialTheme.colorScheme.primary
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Em andamento (${active.size})") }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Concluídos (${completed.size})") }
            )
        }

        val items = if (selectedTab == 0) active else completed
        if (items.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(32.dp)
                ) {
                    Icon(
                        imageVector = if (selectedTab == 0) Icons.Rounded.Downloading else Icons.Rounded.DownloadDone,
                        contentDescription = null,
                        tint = YspColors.TextMuted,
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        text = if (selectedTab == 0) {
                            "Nenhum download em andamento"
                        } else {
                            "Nenhum download concluído ainda"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = YspColors.TextSecondary
                    )
                    Text(
                        text = "Busque um vídeo na aba Início ou use o Navegador para salvar vídeos e músicas.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = YspColors.TextMuted
                    )
                }
            }
        } else {
            val runningOrQueuedCount = active.count {
                it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.RUNNING
            }
            val failedOrCanceledCount = active.count {
                it.status == DownloadStatus.FAILED || it.status == DownloadStatus.CANCELED
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (selectedTab == 0 && runningOrQueuedCount > 0 && !ignoringBatteryOpt) {
                    item(key = "battery_opt_banner") {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = YspColors.Surface2,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.BatteryChargingFull,
                                    contentDescription = null,
                                    tint = YspColors.Amber,
                                    modifier = Modifier.size(22.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Baixar com tela apagada",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = YspColors.TextPrimary
                                    )
                                    Text(
                                        text = "Libere o YSP da economia de bateria para playlists longas não pausarem em 2º plano.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = YspColors.TextSecondary
                                    )
                                }
                                FilledTonalButton(
                                    onClick = { BatteryOptimizationHelper.requestIgnoreBatteryOptimizations(context) }
                                ) {
                                    Text("Liberar")
                                }
                            }
                        }
                    }
                }
                if (selectedTab == 0 && active.size > 1) {
                    item(key = "batch_controls") {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = YspColors.Surface2,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = buildString {
                                        if (runningOrQueuedCount > 0) append("$runningOrQueuedCount na fila")
                                        if (runningOrQueuedCount > 0 && failedOrCanceledCount > 0) append(" · ")
                                        if (failedOrCanceledCount > 0) append("$failedOrCanceledCount com erro")
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = YspColors.TextSecondary
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (failedOrCanceledCount > 0) {
                                        TextButton(onClick = viewModel::retryAllFailed) {
                                            Text("Tentar falhas")
                                        }
                                    }
                                    if (runningOrQueuedCount > 0) {
                                        TextButton(onClick = viewModel::cancelAllActive) {
                                            Text("Cancelar tudo", color = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                items(items, key = { it.id }) { entity ->
                    DownloadItemCard(
                        item = entity,
                        onCancel = { viewModel.cancel(entity.id) },
                        onRetry = { viewModel.retry(entity.id) },
                        onRemove = { viewModel.removeRecord(entity.id) },
                        onPlay = { viewModel.playCompleted(entity) }
                    )
                }
                item { Spacer(Modifier.height(80.dp)) }
            }
        }
    }
}

@Composable
private fun DownloadItemCard(
    item: DownloadEntity,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onRemove: () -> Unit,
    onPlay: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = YspColors.Surface1,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = item.status == DownloadStatus.COMPLETED, onClick = onPlay)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(width = 88.dp, height = 56.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(YspColors.Surface3)
                ) {
                    if (!item.thumbnailUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = item.thumbnailUrl,
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.matchParentSize()
                        )
                    }
                }

                Spacer(Modifier.width(12.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = YspColors.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val badgeColor = if (item.mediaType == MediaType.AUDIO) {
                            YspColors.AmberContainer
                        } else {
                            YspColors.CrimsonContainer
                        }
                        val badgeText = if (item.mediaType == MediaType.AUDIO) {
                            YspColors.Amber
                        } else {
                            MaterialTheme.colorScheme.primary
                        }
                        Surface(shape = RoundedCornerShape(5.dp), color = badgeColor) {
                            Text(
                                text = item.formatLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = badgeText,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        if (item.fileSizeBytes > 0L) {
                            Text(
                                text = FormatUtils.formatFileSize(item.fileSizeBytes),
                                style = MaterialTheme.typography.labelMedium,
                                color = YspColors.TextSecondary
                            )
                        }
                        if (!item.playlistName.isNullOrBlank()) {
                            Text(
                                text = "· ${item.playlistName}",
                                style = MaterialTheme.typography.labelMedium,
                                color = YspColors.TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                when (item.status) {
                    DownloadStatus.QUEUED, DownloadStatus.RUNNING -> {
                        IconButton(onClick = onCancel) {
                            Icon(Icons.Rounded.Cancel, contentDescription = "Cancelar", tint = YspColors.TextSecondary)
                        }
                    }
                    DownloadStatus.FAILED, DownloadStatus.CANCELED -> {
                        IconButton(onClick = onRetry) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Tentar novamente", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = onRemove) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remover", tint = YspColors.TextSecondary)
                        }
                    }
                    DownloadStatus.COMPLETED -> {
                        IconButton(onClick = onPlay) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Reproduzir", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = onRemove) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remover registro", tint = YspColors.TextMuted)
                        }
                    }
                }
            }

            if (item.status == DownloadStatus.QUEUED || item.status == DownloadStatus.RUNNING) {
                Spacer(Modifier.height(10.dp))
                if (item.progress > 0f) {
                    LinearProgressIndicator(
                        progress = { item.progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = YspColors.Surface3
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = YspColors.Surface3
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = item.statusLine.ifBlank { "Processando..." },
                    style = MaterialTheme.typography.labelMedium,
                    color = YspColors.TextSecondary
                )
            } else if (item.status == DownloadStatus.FAILED || item.status == DownloadStatus.CANCELED) {
                var showErrorDialog by remember { mutableStateOf(false) }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = item.errorMessage ?: "Download interrompido",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable { showErrorDialog = true }
                )
                if (showErrorDialog) {
                    AlertDialog(
                        onDismissRequest = { showErrorDialog = false },
                        containerColor = YspColors.Surface2,
                        title = { Text("Detalhes do erro") },
                        text = {
                            Text(
                                text = item.errorMessage ?: "Erro desconhecido no download.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = YspColors.TextPrimary
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                showErrorDialog = false
                                onRetry()
                            }) {
                                Text("Tentar novamente")
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showErrorDialog = false }) {
                                Text("Fechar")
                            }
                        }
                    )
                }
            } else if (item.status == DownloadStatus.COMPLETED) {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = YspColors.Emerald,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "Salvo na biblioteca · Toque para reproduzir",
                        style = MaterialTheme.typography.labelMedium,
                        color = YspColors.Emerald
                    )
                }
            }
        }
    }
}
