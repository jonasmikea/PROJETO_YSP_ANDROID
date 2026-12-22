package com.ysp.player.feature.library

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.ysp.player.core.database.MediaEntity
import com.ysp.player.core.database.PlaybackHistoryEntity
import com.ysp.player.core.database.PlaylistWithMedia
import com.ysp.player.core.designsystem.YspColors
import com.ysp.player.core.model.MediaType
import com.ysp.player.core.util.FormatUtils

@Composable
fun LibraryScreen(
    onReinspectUrl: (String) -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: LibraryViewModel = hiltViewModel()
) {
    val videos by viewModel.videos.collectAsState()
    val audioState by viewModel.audioUiState.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val history by viewModel.history.collectAsState()

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var selectedTab by remember { mutableIntStateOf(0) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var mediaPendingPlaylist by remember { mutableStateOf<MediaEntity?>(null) }
    var expandedPlaylist by remember { mutableStateOf<PlaylistWithMedia?>(null) }
    var permissionRequestedOnce by remember { mutableStateOf(false) }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionRequestedOnce = true
        viewModel.refreshAudioPermissionAndScan(force = granted)
    }

    LaunchedEffect(Unit) {
        viewModel.refreshAudioPermissionAndScan(force = false)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshAudioPermissionAndScan(force = false)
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
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Biblioteca",
                style = MaterialTheme.typography.headlineSmall,
                color = YspColors.TextPrimary
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (selectedTab == 1 && audioState.hasAudioPermission) {
                    IconButton(
                        onClick = viewModel::scanDeviceAudio,
                        enabled = !audioState.isScanningDeviceAudio
                    ) {
                        if (audioState.isScanningDeviceAudio) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = "Atualizar músicas do celular",
                                tint = YspColors.TextSecondary
                            )
                        }
                    }
                } else if (selectedTab == 2) {
                    TextButton(onClick = { showCreatePlaylistDialog = true }) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Nova playlist")
                    }
                } else if (selectedTab == 3 && history.isNotEmpty()) {
                    TextButton(onClick = viewModel::clearHistory) {
                        Text("Limpar")
                    }
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Rounded.Settings, contentDescription = "Configurações", tint = YspColors.TextSecondary)
                }
            }
        }

        ScrollableTabRow(
            selectedTabIndex = selectedTab,
            edgePadding = 16.dp,
            containerColor = YspColors.Obsidian,
            contentColor = MaterialTheme.colorScheme.primary
        ) {
            Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Vídeos (${videos.size})") })
            Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Áudios (${audioState.totalCount})") })
            Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Playlists (${playlists.size})") })
            Tab(selected = selectedTab == 3, onClick = { selectedTab = 3 }, text = { Text("Histórico (${history.size})") })
        }

        when (selectedTab) {
            0 -> MediaListTab(
                items = videos,
                emptyIcon = Icons.Rounded.VideoLibrary,
                emptyTitle = "Nenhum vídeo salvo",
                emptySubtitle = "Os vídeos baixados em MP4/MKV aparecerão organizados aqui.",
                onPlay = { viewModel.playMedia(it, videos, forceAudioOnly = false) },
                onPlayBackgroundAudio = { viewModel.playMedia(it, videos, forceAudioOnly = true) },
                onAddToPlaylist = { mediaPendingPlaylist = it },
                onDelete = viewModel::deleteMedia
            )

            1 -> AudioLibraryTab(
                state = audioState,
                showOpenAppSettings = permissionRequestedOnce && !audioState.hasAudioPermission,
                onRequestPermission = {
                    audioPermissionLauncher.launch(viewModel.requiredAudioPermission())
                },
                onOpenAppSettings = {
                    val intent = Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null)
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                },
                onFilterChange = viewModel::setAudioFilter,
                onSearchChange = viewModel::setAudioSearchQuery,
                onRescan = viewModel::scanDeviceAudio,
                onPlayItem = { item ->
                    viewModel.playAudioItems(item, audioState.displayedAudios, shuffle = false)
                },
                onPlayAll = {
                    viewModel.playAudioItems(null, audioState.displayedAudios, shuffle = false)
                },
                onShuffleAll = {
                    viewModel.playAudioItems(null, audioState.displayedAudios, shuffle = true)
                },
                onAddToPlaylist = { mediaPendingPlaylist = it.media },
                onDelete = { item ->
                    if (!item.isDeviceLocal) {
                        viewModel.deleteMedia(item.media)
                    }
                }
            )

            2 -> PlaylistsTab(
                playlists = playlists,
                expandedPlaylist = expandedPlaylist,
                onSelectPlaylist = { expandedPlaylist = it },
                onCreateClick = { showCreatePlaylistDialog = true },
                onPlayPlaylist = { pl, idx -> viewModel.playPlaylist(pl, idx) },
                onDeletePlaylist = {
                    if (expandedPlaylist?.playlist?.id == it) expandedPlaylist = null
                    viewModel.deletePlaylist(it)
                },
                onRemoveFromPlaylist = { plId, mediaId ->
                    viewModel.removeMediaFromPlaylist(plId, mediaId)
                }
            )

            3 -> HistoryTab(
                history = history,
                onResume = { entry -> viewModel.resumeHistoryItem(entry, onReinspectUrl) },
                onRemove = viewModel::removeHistoryItem
            )
        }
    }

    // Create Playlist Dialog
    if (showCreatePlaylistDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreatePlaylistDialog = false },
            containerColor = YspColors.Surface2,
            title = { Text("Nova Playlist") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = { Text("Ex: Treino, Favoritas, Viagem") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.createPlaylist(name)
                        showCreatePlaylistDialog = false
                    },
                    enabled = name.isNotBlank()
                ) {
                    Text("Criar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreatePlaylistDialog = false }) { Text("Cancelar") }
            }
        )
    }

    // Pick Playlist Dialog
    mediaPendingPlaylist?.let { targetMedia ->
        AlertDialog(
            onDismissRequest = { mediaPendingPlaylist = null },
            containerColor = YspColors.Surface2,
            title = { Text("Adicionar à playlist") },
            text = {
                if (playlists.isEmpty()) {
                    Text(
                        "Você ainda não criou nenhuma playlist. Crie uma agora para organizar suas mídias.",
                        color = YspColors.TextSecondary
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        playlists.forEach { pl ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = YspColors.Surface3,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.addMediaToPlaylist(pl.playlist.id, targetMedia)
                                        mediaPendingPlaylist = null
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, contentDescription = null)
                                    Spacer(Modifier.width(10.dp))
                                    Text(pl.playlist.name, modifier = Modifier.weight(1f))
                                    Text("${pl.items.size}", color = YspColors.TextSecondary)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    mediaPendingPlaylist = null
                    showCreatePlaylistDialog = true
                }) {
                    Text("Nova playlist")
                }
            },
            dismissButton = {
                TextButton(onClick = { mediaPendingPlaylist = null }) { Text("Fechar") }
            }
        )
    }
}

@Composable
private fun AudioLibraryTab(
    state: AudioLibraryUiState,
    showOpenAppSettings: Boolean,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onFilterChange: (AudioSourceFilter) -> Unit,
    onSearchChange: (String) -> Unit,
    onRescan: () -> Unit,
    onPlayItem: (LibraryAudioItem) -> Unit,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
    onAddToPlaylist: (LibraryAudioItem) -> Unit,
    onDelete: (LibraryAudioItem) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (!state.hasAudioPermission) {
            item(key = "permission_banner") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = YspColors.Surface1,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = YspColors.CrimsonContainer,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.LibraryMusic,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Acessar músicas do celular",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = YspColors.TextPrimary
                                )
                                Text(
                                    text = "Escute, pesquise e adicione às playlists as músicas já salvas no aparelho (Download, Music, etc.).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = YspColors.TextSecondary
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = onRequestPermission,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Permitir acesso")
                            }
                            if (showOpenAppSettings) {
                                OutlinedButton(
                                    onClick = onOpenAppSettings,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Configurações")
                                }
                            }
                        }
                    }
                }
            }
        }

        if (state.totalCount > 0 || state.hasAudioPermission) {
            item(key = "audio_controls") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (state.totalCount > 0) {
                        OutlinedTextField(
                            value = state.searchQuery,
                            onValueChange = onSearchChange,
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("Buscar música, artista ou pasta...") },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            trailingIcon = {
                                if (state.searchQuery.isNotBlank()) {
                                    IconButton(onClick = { onSearchChange("") }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Limpar busca")
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp)
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = state.filter == AudioSourceFilter.ALL,
                            onClick = { onFilterChange(AudioSourceFilter.ALL) },
                            label = { Text("Todas (${state.totalCount})") }
                        )
                        FilterChip(
                            selected = state.filter == AudioSourceFilter.DEVICE_ONLY,
                            onClick = { onFilterChange(AudioSourceFilter.DEVICE_ONLY) },
                            label = { Text("No celular (${state.deviceCount})") }
                        )
                        FilterChip(
                            selected = state.filter == AudioSourceFilter.YSP_ONLY,
                            onClick = { onFilterChange(AudioSourceFilter.YSP_ONLY) },
                            label = { Text("Baixadas no YSP (${state.yspCount})") }
                        )
                    }

                    if (state.displayedAudios.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            FilledTonalButton(
                                onClick = onPlayAll,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Tocar tudo")
                            }
                            OutlinedButton(
                                onClick = onShuffleAll,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Aleatório")
                            }
                        }
                    }
                }
            }
        }

        if (state.isScanningDeviceAudio && state.displayedAudios.isEmpty()) {
            item(key = "scanning_indicator") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("Procurando músicas no celular...", color = YspColors.TextSecondary)
                }
            }
        } else if (state.displayedAudios.isEmpty()) {
            item(key = "empty_audio") {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = YspColors.TextMuted,
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        text = if (state.searchQuery.isNotBlank()) {
                            "Nenhuma música encontrada"
                        } else {
                            "Nenhum áudio listado"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = YspColors.TextSecondary
                    )
                    Text(
                        text = when {
                            state.searchQuery.isNotBlank() ->
                                "Tente outro nome de faixa, artista ou pasta."
                            state.hasAudioPermission ->
                                "Músicas salvas em Download/Music ou baixadas pelo YSP aparecerão aqui."
                            else ->
                                "Libere o acesso acima para carregar as músicas do seu celular ou baixe áudios pelo YSP."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = YspColors.TextMuted
                    )
                    if (state.hasAudioPermission && state.searchQuery.isBlank()) {
                        TextButton(onClick = onRescan) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Reescanear celular")
                        }
                    }
                }
            }
        } else {
            items(state.displayedAudios, key = { it.media.id }) { item ->
                val media = item.media
                var menuExpanded by remember { mutableStateOf(false) }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(YspColors.Surface1)
                        .clickable { onPlayItem(item) }
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 56.dp, height = 58.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(YspColors.Surface3),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Headphones,
                            contentDescription = null,
                            tint = if (item.isDeviceLocal) YspColors.Amber else YspColors.TextSecondary
                        )
                        if (!media.thumbnailUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = media.thumbnailUrl,
                                contentDescription = media.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.matchParentSize()
                            )
                        }
                        if (media.durationMs > 0L) {
                            Surface(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(3.dp),
                                shape = RoundedCornerShape(4.dp),
                                color = Color.Black.copy(alpha = 0.78f)
                            ) {
                                Text(
                                    text = FormatUtils.formatDurationMs(media.durationMs),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.width(12.dp))

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = media.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = YspColors.TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = buildString {
                                append(media.artist)
                                append(" · ")
                                append(media.container.uppercase())
                                append(" · ")
                                append(FormatUtils.formatFileSize(media.fileSizeBytes))
                                if (item.isDeviceLocal && !item.folderName.isNullOrBlank()) {
                                    append(" · ")
                                    append(item.folderName)
                                }
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = YspColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "Opções", tint = YspColors.TextSecondary)
                        }
                        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                            DropdownMenuItem(
                                text = { Text("Adicionar à playlist") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onAddToPlaylist(item)
                                }
                            )
                            if (!item.isDeviceLocal) {
                                DropdownMenuItem(
                                    text = { Text("Excluir arquivo") },
                                    leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onDelete(item)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(80.dp)) }
    }
}

@Composable
private fun MediaListTab(
    items: List<MediaEntity>,
    emptyIcon: ImageVector,
    emptyTitle: String,
    emptySubtitle: String,
    onPlay: (MediaEntity) -> Unit,
    onPlayBackgroundAudio: ((MediaEntity) -> Unit)?,
    onAddToPlaylist: (MediaEntity) -> Unit,
    onDelete: (MediaEntity) -> Unit
) {
    if (items.isEmpty()) {
        EmptyLibraryState(icon = emptyIcon, title = emptyTitle, subtitle = emptySubtitle)
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(items, key = { it.id }) { media ->
            var menuExpanded by remember { mutableStateOf(false) }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(YspColors.Surface1)
                    .clickable { onPlay(media) }
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(
                            width = if (media.mediaType == MediaType.VIDEO) 104.dp else 56.dp,
                            height = 58.dp
                        )
                        .clip(RoundedCornerShape(10.dp))
                        .background(YspColors.Surface3),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (media.mediaType == MediaType.AUDIO) Icons.Rounded.Headphones else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = YspColors.TextSecondary
                    )
                    if (!media.thumbnailUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = media.thumbnailUrl,
                            contentDescription = media.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.matchParentSize()
                        )
                    }
                    if (media.durationMs > 0L) {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(3.dp),
                            shape = RoundedCornerShape(4.dp),
                            color = Color.Black.copy(alpha = 0.78f)
                        ) {
                            Text(
                                text = FormatUtils.formatDurationMs(media.durationMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.width(12.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = media.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = YspColors.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${media.artist} · ${media.container.uppercase()} · ${FormatUtils.formatFileSize(media.fileSizeBytes)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = YspColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "Opções", tint = YspColors.TextSecondary)
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        if (onPlayBackgroundAudio != null) {
                            DropdownMenuItem(
                                text = { Text("Ouvir em segundo plano") },
                                leadingIcon = { Icon(Icons.Rounded.Headphones, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onPlayBackgroundAudio(media)
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Adicionar à playlist") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onAddToPlaylist(media)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Excluir arquivo") },
                            leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onDelete(media)
                            }
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(80.dp)) }
    }
}

@Composable
private fun PlaylistsTab(
    playlists: List<PlaylistWithMedia>,
    expandedPlaylist: PlaylistWithMedia?,
    onSelectPlaylist: (PlaylistWithMedia?) -> Unit,
    onCreateClick: () -> Unit,
    onPlayPlaylist: (PlaylistWithMedia, Int) -> Unit,
    onDeletePlaylist: (Long) -> Unit,
    onRemoveFromPlaylist: (Long, String) -> Unit
) {
    val active = expandedPlaylist?.let { cur ->
        playlists.firstOrNull { it.playlist.id == cur.playlist.id }
    }

    if (active != null) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(active.playlist.name, style = MaterialTheme.typography.titleLarge, color = YspColors.TextPrimary)
                    Text("${active.items.size} itens", style = MaterialTheme.typography.bodyMedium, color = YspColors.TextSecondary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (active.items.isNotEmpty()) {
                        FilledTonalButton(onClick = { onPlayPlaylist(active, 0) }) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Tocar tudo")
                        }
                    }
                    TextButton(onClick = { onSelectPlaylist(null) }) { Text("Voltar") }
                }
            }
            if (active.items.isEmpty()) {
                EmptyLibraryState(
                    icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                    title = "Playlist vazia",
                    subtitle = "Use o menu de três pontos em qualquer Vídeo ou Áudio para adicionar aqui."
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(active.items, key = { _, it -> it.id }) { idx, media ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(YspColors.Surface1)
                                .clickable { onPlayPlaylist(active, idx) }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(media.title, style = MaterialTheme.typography.titleSmall, color = YspColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(media.artist, style = MaterialTheme.typography.bodyMedium, color = YspColors.TextSecondary, maxLines = 1)
                            }
                            IconButton(onClick = { onRemoveFromPlaylist(active.playlist.id, media.id) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remover da playlist", tint = YspColors.TextSecondary)
                            }
                        }
                    }
                    item { Spacer(Modifier.height(80.dp)) }
                }
            }
        }
        return
    }

    if (playlists.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(32.dp)
            ) {
                Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, contentDescription = null, tint = YspColors.TextMuted, modifier = Modifier.size(48.dp))
                Text("Nenhuma playlist criada", style = MaterialTheme.typography.titleMedium, color = YspColors.TextSecondary)
                FilledTonalButton(onClick = onCreateClick) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Criar primeira playlist")
                }
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(playlists, key = { it.playlist.id }) { pl ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = YspColors.Surface1,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelectPlaylist(pl) }
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = YspColors.CrimsonContainer,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(pl.playlist.name, style = MaterialTheme.typography.titleMedium, color = YspColors.TextPrimary)
                        Text("${pl.items.size} mídias", style = MaterialTheme.typography.bodyMedium, color = YspColors.TextSecondary)
                    }
                    if (pl.items.isNotEmpty()) {
                        IconButton(onClick = { onPlayPlaylist(pl, 0) }) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Tocar", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    IconButton(onClick = { onDeletePlaylist(pl.playlist.id) }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Excluir", tint = YspColors.TextMuted)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(80.dp)) }
    }
}

@Composable
private fun HistoryTab(
    history: List<PlaybackHistoryEntity>,
    onResume: (PlaybackHistoryEntity) -> Unit,
    onRemove: (String) -> Unit
) {
    if (history.isEmpty()) {
        EmptyLibraryState(
            icon = Icons.Rounded.History,
            title = "Histórico vazio",
            subtitle = "Vídeos e músicas reproduzidos aparecem aqui para você continuar exatamente de onde parou."
        )
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(history, key = { it.mediaId }) { entry ->
            val progress = if (entry.durationMs > 0L) {
                (entry.resumePositionMs.toFloat() / entry.durationMs.toFloat()).coerceIn(0f, 1f)
            } else 0f

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = YspColors.Surface1,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onResume(entry) }
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(width = 88.dp, height = 54.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(YspColors.Surface3),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = YspColors.TextSecondary)
                            if (!entry.thumbnailUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = entry.thumbnailUrl,
                                    contentDescription = entry.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.matchParentSize()
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(entry.title, style = MaterialTheme.typography.titleSmall, color = YspColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = buildString {
                                    append(entry.artist)
                                    if (entry.isStream) append(" · Stream")
                                    append(" · ${FormatUtils.formatDurationMs(entry.resumePositionMs)}")
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = YspColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { onRemove(entry.mediaId) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remover", tint = YspColors.TextMuted)
                        }
                    }
                    if (progress > 0.02f) {
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp)),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = YspColors.Surface3
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(80.dp)) }
    }
}

@Composable
private fun EmptyLibraryState(
    icon: ImageVector,
    title: String,
    subtitle: String
) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(32.dp)
        ) {
            Icon(icon, contentDescription = null, tint = YspColors.TextMuted, modifier = Modifier.size(48.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, color = YspColors.TextSecondary)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = YspColors.TextMuted)
        }
    }
}
