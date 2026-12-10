package com.ysp.player.feature.downloadsheet

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.ysp.player.core.designsystem.YspColors
import com.ysp.player.core.engine.FormatMapper
import com.ysp.player.core.model.ExtractedMediaInfo
import com.ysp.player.core.model.ExtractedPlaylistInfo
import com.ysp.player.core.model.FormatOption
import com.ysp.player.core.model.MediaType
import com.ysp.player.core.model.PlaylistEntryItem
import com.ysp.player.core.util.FormatUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadBottomSheet(
    state: DownloadSheetState,
    onDismiss: () -> Unit,
    onRetrySingle: (String) -> Unit,
    onRetryPlaylist: (String) -> Unit,
    onChooseSingleVideo: (String) -> Unit,
    onChoosePlaylist: (String) -> Unit,
    onDownloadSelected: (ExtractedMediaInfo, FormatOption) -> Unit,
    onPlaylistDownloadSelected: (
        playlist: ExtractedPlaylistInfo,
        selectedEntries: List<PlaylistEntryItem>,
        option: FormatOption,
        createLibraryPlaylist: Boolean,
        skipDuplicates: Boolean,
        useSubfolder: Boolean
    ) -> Unit,
    onStreamSelected: (ExtractedMediaInfo, Boolean) -> Unit
) {
    if (state is DownloadSheetState.Hidden) return

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = YspColors.Surface1
    ) {
        when (state) {
            is DownloadSheetState.HybridChoice -> {
                HybridChoiceContent(
                    videoUrl = state.videoUrl,
                    playlistUrl = state.playlistUrl,
                    onChooseSingleVideo = onChooseSingleVideo,
                    onChoosePlaylist = onChoosePlaylist
                )
            }

            is DownloadSheetState.Loading -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    Text(
                        text = if (state.isPlaylist) {
                            "Carregando faixas da playlist..."
                        } else {
                            "Analisando mídia com yt-dlp..."
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = YspColors.TextPrimary
                    )
                    Text(
                        text = state.url,
                        style = MaterialTheme.typography.bodyMedium,
                        color = YspColors.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            is DownloadSheetState.Error -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(40.dp)
                    )
                    Text(
                        text = if (state.isPlaylist) "Falha ao ler a playlist" else "Falha ao ler o link",
                        style = MaterialTheme.typography.titleLarge,
                        color = YspColors.TextPrimary
                    )
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = YspColors.TextSecondary
                    )
                    Spacer(Modifier.height(4.dp))
                    Button(
                        onClick = {
                            if (state.isPlaylist) onRetryPlaylist(state.url) else onRetrySingle(state.url)
                        }
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Tentar novamente")
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }

            is DownloadSheetState.Ready -> {
                ReadyDownloadSheetContent(
                    info = state.info,
                    onDownloadSelected = onDownloadSelected,
                    onStreamSelected = onStreamSelected
                )
            }

            is DownloadSheetState.PlaylistReady -> {
                PlaylistDownloadSheetContent(
                    playlist = state.playlist,
                    onStartBatchDownload = onPlaylistDownloadSelected
                )
            }

            DownloadSheetState.Hidden -> Unit
        }
    }
}

@Composable
private fun HybridChoiceContent(
    videoUrl: String,
    playlistUrl: String,
    onChooseSingleVideo: (String) -> Unit,
    onChoosePlaylist: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Este link faz parte de uma playlist",
            style = MaterialTheme.typography.titleLarge,
            color = YspColors.TextPrimary
        )
        Text(
            text = "Escolha se deseja baixar ou assistir apenas este vídeo ou abrir a playlist inteira para download em lote.",
            style = MaterialTheme.typography.bodyMedium,
            color = YspColors.TextSecondary
        )
        Spacer(Modifier.height(4.dp))

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = YspColors.CrimsonContainer,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onChoosePlaylist(playlistUrl) }
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Baixar playlist inteira",
                        style = MaterialTheme.typography.titleMedium,
                        color = YspColors.TextPrimary
                    )
                    Text(
                        text = "Selecione as faixas, formato e sincronize na Biblioteca",
                        style = MaterialTheme.typography.bodyMedium,
                        color = YspColors.TextSecondary
                    )
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = YspColors.Surface2,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, YspColors.Border, RoundedCornerShape(14.dp))
                .clickable { onChooseSingleVideo(videoUrl) }
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = YspColors.TextPrimary,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Apenas este vídeo",
                        style = MaterialTheme.typography.titleMedium,
                        color = YspColors.TextPrimary
                    )
                    Text(
                        text = "Baixar ou reproduzir via streaming só o item atual",
                        style = MaterialTheme.typography.bodyMedium,
                        color = YspColors.TextSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaylistDownloadSheetContent(
    playlist: ExtractedPlaylistInfo,
    onStartBatchDownload: (
        playlist: ExtractedPlaylistInfo,
        selectedEntries: List<PlaylistEntryItem>,
        option: FormatOption,
        createLibraryPlaylist: Boolean,
        skipDuplicates: Boolean,
        useSubfolder: Boolean
    ) -> Unit
) {
    val audioOptions = remember { FormatMapper.buildAudioOptions(0L) }
    val videoOptions = remember { FormatMapper.buildBatchVideoOptions() }

    var mediaTypeTab by remember { mutableIntStateOf(0) } // 0 = Somente Áudio, 1 = Vídeo
    var selectedAudioOption by remember { mutableStateOf(audioOptions[1]) } // Default MP3 192 kbps
    var selectedVideoOption by remember { mutableStateOf(videoOptions.firstOrNull { it.height == 720 } ?: videoOptions.first()) }

    var createLibraryPlaylist by remember { mutableStateOf(true) }
    var skipDuplicates by remember { mutableStateOf(true) }
    var useSubfolder by remember { mutableStateOf(true) }
    var filterQuery by remember { mutableStateOf("") }

    var selectedIds by remember(playlist.sourceUrl) {
        mutableStateOf(playlist.entries.map { it.id }.toSet())
    }

    val filteredEntries = remember(playlist.entries, filterQuery) {
        val q = filterQuery.trim()
        if (q.isEmpty()) playlist.entries
        else playlist.entries.filter {
            it.title.contains(q, ignoreCase = true) || it.uploader.contains(q, ignoreCase = true)
        }
    }

    val activeOption = if (mediaTypeTab == 0) selectedAudioOption else selectedVideoOption
    val selectedEntries = remember(playlist.entries, selectedIds) {
        playlist.entries.filter { it.id in selectedIds }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 20.dp)
    ) {
        // Playlist Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(width = 96.dp, height = 60.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(YspColors.Surface3),
                contentAlignment = Alignment.Center
            ) {
                if (!playlist.thumbnailUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = playlist.thumbnailUrl,
                        contentDescription = playlist.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize()
                    )
                } else {
                    Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, contentDescription = null, tint = YspColors.TextSecondary)
                }
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp),
                    shape = RoundedCornerShape(4.dp),
                    color = Color.Black.copy(alpha = 0.8f)
                ) {
                    Text(
                        text = "${playlist.entries.size}",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = playlist.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = YspColors.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${playlist.uploader} · ${playlist.entries.size} faixas disponíveis",
                    style = MaterialTheme.typography.bodyMedium,
                    color = YspColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        // Batch Format Type Tabs
        TabRow(
            selectedTabIndex = mediaTypeTab,
            containerColor = YspColors.Surface1,
            contentColor = MaterialTheme.colorScheme.primary
        ) {
            Tab(
                selected = mediaTypeTab == 0,
                onClick = { mediaTypeTab = 0 },
                text = { Text("Somente Áudio") },
                icon = { Icon(Icons.Rounded.MusicNote, contentDescription = null, modifier = Modifier.size(18.dp)) }
            )
            Tab(
                selected = mediaTypeTab == 1,
                onClick = { mediaTypeTab = 1 },
                text = { Text("Vídeo") },
                icon = { Icon(Icons.Rounded.Videocam, contentDescription = null, modifier = Modifier.size(18.dp)) }
            )
        }

        Spacer(Modifier.height(10.dp))

        // Quality Chips
        val options = if (mediaTypeTab == 0) audioOptions else videoOptions
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(options, key = { it.id }) { opt ->
                val isSelected = opt.id == activeOption.id
                FilterChip(
                    selected = isSelected,
                    onClick = {
                        if (mediaTypeTab == 0) selectedAudioOption = opt else selectedVideoOption = opt
                    },
                    label = { Text(opt.label) }
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        // Playlist Smart Options (Library sync, Skip duplicates, Subfolder)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                FilterChip(
                    selected = createLibraryPlaylist,
                    onClick = { createLibraryPlaylist = !createLibraryPlaylist },
                    leadingIcon = if (createLibraryPlaylist) {
                        { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    } else null,
                    label = { Text("Salvar na Biblioteca") }
                )
            }
            item {
                FilterChip(
                    selected = skipDuplicates,
                    onClick = { skipDuplicates = !skipDuplicates },
                    leadingIcon = if (skipDuplicates) {
                        { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    } else null,
                    label = { Text("Pular duplicados") }
                )
            }
            item {
                FilterChip(
                    selected = useSubfolder,
                    onClick = { useSubfolder = !useSubfolder },
                    leadingIcon = if (useSubfolder) {
                        { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    } else null,
                    label = { Text("Subpasta") }
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        // Filter & Select All Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "${selectedEntries.size} de ${playlist.entries.size} selecionados",
                style = MaterialTheme.typography.labelLarge,
                color = YspColors.TextSecondary
            )
            val allSelected = selectedIds.size == playlist.entries.size
            TextButton(
                onClick = {
                    selectedIds = if (allSelected) emptySet() else playlist.entries.map { it.id }.toSet()
                }
            ) {
                Text(if (allSelected) "Desmarcar tudo" else "Selecionar tudo")
            }
        }

        if (playlist.entries.size > 6) {
            OutlinedTextField(
                value = filterQuery,
                onValueChange = { filterQuery = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Filtrar faixas...", color = YspColors.TextMuted) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = YspColors.Surface2,
                    unfocusedContainerColor = YspColors.Surface2,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = YspColors.Border
                )
            )
            Spacer(Modifier.height(8.dp))
        }

        // Scrollable Track Checklist
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .height(230.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(filteredEntries, key = { it.id }) { entry ->
                val checked = entry.id in selectedIds
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (checked) YspColors.Surface2 else YspColors.Obsidian)
                        .clickable {
                            selectedIds = if (checked) selectedIds - entry.id else selectedIds + entry.id
                        }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = checked,
                        onCheckedChange = { isChecked ->
                            selectedIds = if (isChecked) selectedIds + entry.id else selectedIds - entry.id
                        },
                        colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.primary)
                    )
                    Box(
                        modifier = Modifier
                            .size(width = 64.dp, height = 38.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(YspColors.Surface3)
                    ) {
                        if (!entry.thumbnailUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = entry.thumbnailUrl,
                                contentDescription = entry.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.matchParentSize()
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${entry.index}. ${entry.title}",
                            style = MaterialTheme.typography.titleSmall,
                            color = YspColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = buildString {
                                append(entry.uploader)
                                if (entry.durationSec > 0L) {
                                    append(" · ${FormatUtils.formatDurationSeconds(entry.durationSec)}")
                                }
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = YspColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Sticky Primary Action CTA
        Button(
            onClick = {
                onStartBatchDownload(
                    playlist,
                    selectedEntries,
                    activeOption,
                    createLibraryPlaylist,
                    skipDuplicates,
                    useSubfolder
                )
            },
            enabled = selectedEntries.isNotEmpty(),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            shape = RoundedCornerShape(14.dp)
        ) {
            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = "Baixar ${selectedEntries.size} itens (${activeOption.label})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun ReadyDownloadSheetContent(
    info: ExtractedMediaInfo,
    onDownloadSelected: (ExtractedMediaInfo, FormatOption) -> Unit,
    onStreamSelected: (ExtractedMediaInfo, Boolean) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Vídeo, 1 = Áudio

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp)
    ) {
        // Media Preview Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(116.dp)
                    .height(68.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(YspColors.Surface3)
            ) {
                if (!info.thumbnailUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = info.thumbnailUrl,
                        contentDescription = info.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize()
                    )
                }
                if (info.durationSec > 0L) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp),
                        shape = RoundedCornerShape(4.dp),
                        color = Color.Black.copy(alpha = 0.78f)
                    ) {
                        Text(
                            text = FormatUtils.formatDurationSeconds(info.durationSec),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.width(14.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = info.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = YspColors.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${info.uploader} · ${info.extractor}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = YspColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // Instant Streaming Row (Watch / Listen before downloading)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FilledTonalButton(
                onClick = { onStreamSelected(info, false) },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = YspColors.Surface2,
                    contentColor = YspColors.TextPrimary
                )
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Assistir agora")
            }
            OutlinedButton(
                onClick = { onStreamSelected(info, true) },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Rounded.Headphones, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Ouvir áudio")
            }
        }

        Spacer(Modifier.height(16.dp))

        // Video / Audio Tabs
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = YspColors.Surface1,
            contentColor = MaterialTheme.colorScheme.primary
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Vídeo") },
                icon = { Icon(Icons.Rounded.Videocam, contentDescription = null, modifier = Modifier.size(18.dp)) }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Somente Áudio") },
                icon = { Icon(Icons.Rounded.MusicNote, contentDescription = null, modifier = Modifier.size(18.dp)) }
            )
        }

        Spacer(Modifier.height(12.dp))

        val options = if (selectedTab == 0) info.videoOptions else info.audioOptions
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .height(270.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(options, key = { it.id }) { option ->
                FormatOptionRow(
                    option = option,
                    onClick = { onDownloadSelected(info, option) }
                )
            }
        }
    }
}

@Composable
private fun FormatOptionRow(
    option: FormatOption,
    onClick: () -> Unit
) {
    val badgeColor = if (option.mediaType == MediaType.AUDIO) {
        YspColors.AmberContainer
    } else {
        YspColors.CrimsonContainer
    }
    val badgeTextColor = if (option.mediaType == MediaType.AUDIO) {
        YspColors.Amber
    } else {
        MaterialTheme.colorScheme.primary
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(YspColors.Surface2)
            .border(1.dp, YspColors.Border, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = badgeColor
        ) {
            Text(
                text = option.container.uppercase(),
                style = MaterialTheme.typography.labelLarge,
                color = badgeTextColor,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = option.label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = YspColors.TextPrimary
            )
            Text(
                text = option.subLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = YspColors.TextSecondary
            )
        }

        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = FormatUtils.formatFileSize(option.estimatedSizeBytes),
                style = MaterialTheme.typography.labelMedium,
                color = YspColors.TextSecondary
            )
            Spacer(Modifier.height(2.dp))
            Icon(
                imageVector = Icons.Rounded.Download,
                contentDescription = "Baixar",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
