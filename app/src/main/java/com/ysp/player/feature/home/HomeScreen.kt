package com.ysp.player.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import com.ysp.player.core.designsystem.YspColors
import com.ysp.player.core.engine.UrlDetector
import com.ysp.player.core.model.SearchResultItem
import com.ysp.player.core.util.FormatUtils

private data class SiteShortcut(
    val name: String,
    val url: String,
    val accent: Color
)

private val platformShortcuts = listOf(
    SiteShortcut("YouTube", "https://m.youtube.com", Color(0xFFFF0033)),
    SiteShortcut("YT Music", "https://music.youtube.com", Color(0xFFFF3B5C)),
    SiteShortcut("Spotify", "https://open.spotify.com", Color(0xFF1DB954)),
    SiteShortcut("Instagram", "https://www.instagram.com", Color(0xFFE1306C)),
    SiteShortcut("TikTok", "https://www.tiktok.com", Color(0xFF25F4EE)),
    SiteShortcut("SoundCloud", "https://m.soundcloud.com", Color(0xFFFF6600)),
    SiteShortcut("Vimeo", "https://vimeo.com", Color(0xFF1AB7EA))
)

@Composable
fun HomeScreen(
    onInspectUrl: (String) -> Unit,
    onOpenInBrowser: (String) -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsState()
    val history by viewModel.searchHistory.collectAsState()
    val clipboard = LocalClipboardManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    var dismissedClipboardUrl by remember { mutableStateOf<String?>(null) }
    val clipboardUrl = remember(clipboard.getText()) {
        UrlDetector.extractFirstUrl(clipboard.getText()?.text)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(YspColors.Obsidian),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Brand Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primary
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier
                                .padding(6.dp)
                                .size(20.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "YSP",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = YspColors.TextPrimary
                        )
                        Text(
                            text = "You Save Play",
                            style = MaterialTheme.typography.labelMedium,
                            color = YspColors.TextSecondary
                        )
                    }
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "Configurações",
                        tint = YspColors.TextSecondary
                    )
                }
            }
        }

        // Unified Search & Paste URL Field
        item {
            OutlinedTextField(
                value = state.query,
                onValueChange = viewModel::onQueryChange,
                modifier = Modifier.fillMaxWidth(),
                placeholder = {
                    Text(
                        text = "Buscar no YouTube ou colar link...",
                        color = YspColors.TextMuted
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = if (UrlDetector.extractFirstUrl(state.query) != null) {
                            Icons.Rounded.Link
                        } else {
                            Icons.Rounded.Search
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (state.query.isNotEmpty()) {
                            IconButton(onClick = { viewModel.clearResults() }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Limpar", tint = YspColors.TextSecondary)
                            }
                        } else {
                            IconButton(
                                onClick = {
                                    val pasted = clipboard.getText()?.text.orEmpty()
                                    if (pasted.isNotBlank()) {
                                        viewModel.onQueryChange(pasted)
                                        UrlDetector.extractFirstUrl(pasted)?.let(onInspectUrl)
                                    }
                                }
                            ) {
                                Icon(Icons.Rounded.ContentPaste, contentDescription = "Colar link", tint = YspColors.TextSecondary)
                            }
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = YspColors.Surface2,
                    unfocusedContainerColor = YspColors.Surface1,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = YspColors.Border,
                    focusedTextColor = YspColors.TextPrimary,
                    unfocusedTextColor = YspColors.TextPrimary
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        keyboard?.hide()
                        viewModel.submitQuery(onDirectUrl = onInspectUrl)
                    }
                )
            )
        }

        // Clipboard Quick-Detect Banner
        if (!clipboardUrl.isNullOrBlank() && clipboardUrl != dismissedClipboardUrl) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = YspColors.CrimsonContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onInspectUrl(clipboardUrl) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Link,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Link detectado na área de transferência",
                                style = MaterialTheme.typography.labelLarge,
                                color = YspColors.TextPrimary
                            )
                            Text(
                                text = clipboardUrl,
                                style = MaterialTheme.typography.bodyMedium,
                                color = YspColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TextButton(onClick = { onInspectUrl(clipboardUrl) }) {
                            Text("Baixar", fontWeight = FontWeight.Bold)
                        }
                        IconButton(
                            onClick = { dismissedClipboardUrl = clipboardUrl },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Dispensar", tint = YspColors.TextSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        // Platform Quick Shortcuts (Snaptube-style fast browser launch)
        if (!state.hasSearched) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Sites rápidos no navegador",
                        style = MaterialTheme.typography.titleMedium,
                        color = YspColors.TextPrimary
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(platformShortcuts) { site ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = YspColors.Surface1,
                                modifier = Modifier
                                    .border(1.dp, YspColors.Border, RoundedCornerShape(14.dp))
                                    .clickable { onOpenInBrowser(site.url) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(site.accent)
                                    )
                                    Text(
                                        text = site.name,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = YspColors.TextPrimary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Recent Searches
            if (history.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Buscas recentes",
                            style = MaterialTheme.typography.titleMedium,
                            color = YspColors.TextPrimary
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(history, key = { it.query }) { item ->
                                InputChip(
                                    selected = false,
                                    onClick = {
                                        keyboard?.hide()
                                        viewModel.performSearch(item.query)
                                    },
                                    label = { Text(item.query, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(16.dp))
                                    },
                                    trailingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Remover",
                                            modifier = Modifier
                                                .size(16.dp)
                                                .clickable { viewModel.deleteHistoryItem(item.query) }
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Helpful entry hint
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = YspColors.Surface1,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, YspColors.Border, RoundedCornerShape(16.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Public,
                            contentDescription = null,
                            tint = YspColors.Amber,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = "Mais de 1.000 sites suportados",
                                style = MaterialTheme.typography.titleSmall,
                                color = YspColors.TextPrimary
                            )
                            Text(
                                text = "Busque acima, navegue pela aba Navegador ou compartilhe qualquer link direto para o YSP para assistir via streaming ou salvar em MP4/MP3.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = YspColors.TextSecondary
                            )
                        }
                    }
                }
            }
        }

        // Loading Indicator
        if (state.isSearching) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 40.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        Text(
                            text = "Buscando resultados...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = YspColors.TextSecondary
                        )
                    }
                }
            }
        }

        // Error message
        state.errorMessage?.let { err ->
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = YspColors.Surface2,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }

        // Search Results
        items(state.results, key = { it.id }) { item ->
            SearchResultRow(
                item = item,
                onInspect = { onInspectUrl(item.webpageUrl) }
            )
        }

        item { Spacer(Modifier.height(80.dp)) }
    }
}

@Composable
private fun SearchResultRow(
    item: SearchResultItem,
    onInspect: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(YspColors.Surface1)
            .clickable(onClick = onInspect)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(124.dp)
                .height(72.dp)
                .clip(RoundedCornerShape(10.dp))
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
            if (item.durationSec > 0L) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp),
                    shape = RoundedCornerShape(4.dp),
                    color = Color.Black.copy(alpha = 0.8f)
                ) {
                    Text(
                        text = FormatUtils.formatDurationSeconds(item.durationSec),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleSmall,
                color = YspColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val views = FormatUtils.formatViewCount(item.viewCount)
            Text(
                text = if (views != null) "${item.uploader} · $views" else item.uploader,
                style = MaterialTheme.typography.bodyMedium,
                color = YspColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(Modifier.width(8.dp))

        FilledIconButton(
            onClick = onInspect,
            modifier = Modifier.size(38.dp),
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = Color.White
            )
        ) {
            Icon(
                imageVector = Icons.Rounded.Download,
                contentDescription = "Baixar ou Reproduzir",
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
