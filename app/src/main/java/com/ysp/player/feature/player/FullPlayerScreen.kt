package com.ysp.player.feature.player

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.drawable.BitmapDrawable
import android.media.AudioManager
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.palette.graphics.Palette
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.ysp.player.core.designsystem.YspColors
import com.ysp.player.core.model.MediaType
import com.ysp.player.core.player.PlayerController
import com.ysp.player.core.player.PlayerUiState
import com.ysp.player.core.util.FormatUtils
import kotlinx.coroutines.delay

@Composable
fun FullPlayerScreen(
    state: PlayerUiState,
    player: Player?,
    controller: PlayerController,
    onRequestPip: () -> Unit,
    onRequestDownload: (String) -> Unit
) {
    val item = state.currentItem ?: return
    val context = LocalContext.current
    val activity = context as? Activity

    var isLandscape by remember { mutableStateOf(false) }

    BackHandler(enabled = !state.isInPipMode) {
        if (isLandscape) {
            isLandscape = false
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        } else {
            controller.minimizePlayer()
        }
    }

    DisposableEffect(isLandscape) {
        val window = activity?.window
        if (window != null) {
            val insetsController = WindowCompat.getInsetsController(window, window.decorView)
            if (isLandscape) {
                insetsController.hide(WindowInsetsCompat.Type.systemBars())
                insetsController.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                insetsController.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity?.window?.let { w ->
                WindowCompat.getInsetsController(w, w.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    val showVideoSurface = item.mediaType == MediaType.VIDEO && !state.audioOnlyMode

    if (showVideoSurface) {
        VideoPlayerSurface(
            state = state,
            player = player,
            controller = controller,
            isLandscape = isLandscape,
            onToggleLandscape = {
                isLandscape = !isLandscape
                activity?.requestedOrientation = if (isLandscape) {
                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                } else {
                    ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                }
            },
            onRequestPip = onRequestPip,
            onRequestDownload = onRequestDownload
        )
    } else {
        AudioPlayerSurface(
            state = state,
            controller = controller,
            canSwitchToVideo = item.mediaType == MediaType.VIDEO,
            onRequestDownload = onRequestDownload
        )
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoPlayerSurface(
    state: PlayerUiState,
    player: Player?,
    controller: PlayerController,
    isLandscape: Boolean,
    onToggleLandscape: () -> Unit,
    onRequestPip: () -> Unit,
    onRequestDownload: (String) -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val item = state.currentItem ?: return

    var controlsVisible by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var showSpeedMenu by remember { mutableStateOf(false) }
    var hudMessage by remember { mutableStateOf<Pair<String, String>?>(null) } // type -> text

    var brightnessLevel by remember {
        mutableFloatStateOf(
            activity?.window?.attributes?.screenBrightness?.takeIf { it >= 0f } ?: 0.5f
        )
    }

    LaunchedEffect(controlsVisible, state.isPlaying, isLocked) {
        if (controlsVisible && state.isPlaying && !isLocked) {
            delay(3500L)
            controlsVisible = false
        }
    }

    LaunchedEffect(hudMessage) {
        if (hudMessage != null) {
            delay(1100L)
            hudMessage = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(isLocked, state.isInPipMode) {
                if (state.isInPipMode) return@pointerInput
                detectTapGestures(
                    onTap = { controlsVisible = !controlsVisible },
                    onDoubleTap = { offset ->
                        if (isLocked) return@detectTapGestures
                        if (offset.x < size.width / 2f) {
                            controller.seekBy(-10_000L)
                            hudMessage = "seek_back" to "-10s"
                        } else {
                            controller.seekBy(10_000L)
                            hudMessage = "seek_fwd" to "+10s"
                        }
                    }
                )
            }
            .pointerInput(isLocked, state.isInPipMode) {
                if (isLocked || state.isInPipMode) return@pointerInput
                detectVerticalDragGestures { change, dragAmount ->
                    val width = size.width.toFloat().coerceAtLeast(1f)
                    val height = size.height.toFloat().coerceAtLeast(1f)
                    val deltaFraction = -dragAmount / (height * 0.65f)

                    if (change.position.x < width / 2f) {
                        // Left side: Screen brightness
                        brightnessLevel = (brightnessLevel + deltaFraction).coerceIn(0.05f, 1f)
                        activity?.window?.let { window ->
                            val attrs = window.attributes
                            attrs.screenBrightness = brightnessLevel
                            window.attributes = attrs
                        }
                        hudMessage = "brightness" to "Brilho ${(brightnessLevel * 100).toInt()}%"
                    } else {
                        // Right side: Media volume
                        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                            .coerceAtLeast(1)
                        val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                        val step = if (dragAmount < -18f) 1 else if (dragAmount > 18f) -1 else 0
                        if (step != 0) {
                            val next = (curVol + step).coerceIn(0, maxVol)
                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0)
                            val pct = ((next.toFloat() / maxVol) * 100).toInt()
                            hudMessage = "volume" to "Volume $pct%"
                        }
                    }
                }
            }
    ) {
        if (player != null) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        keepScreenOn = true
                        this.player = player
                        this.resizeMode = resizeMode
                    }
                },
                update = { view ->
                    if (view.player != player) view.player = player
                    view.resizeMode = resizeMode
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        if (state.isBuffering && !state.isInPipMode) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = MaterialTheme.colorScheme.primary
            )
        }

        // Gesture HUD Pill
        AnimatedVisibility(
            visible = hudMessage != null && !state.isInPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 64.dp)
        ) {
            hudMessage?.let { (type, text) ->
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color.Black.copy(alpha = 0.78f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val icon = when (type) {
                            "brightness" -> Icons.Rounded.Brightness6
                            "volume" -> Icons.AutoMirrored.Rounded.VolumeUp
                            "seek_back" -> Icons.Rounded.FastRewind
                            else -> Icons.Rounded.FastForward
                        }
                        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Text(text, color = Color.White, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        // Video Overlay Controls (hidden in PiP)
        AnimatedVisibility(
            visible = controlsVisible && !state.isInPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            if (isLocked) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    FilledIconButton(
                        onClick = { isLocked = false },
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = Color.Black.copy(alpha = 0.7f),
                            contentColor = Color.White
                        )
                    ) {
                        Icon(Icons.Rounded.Lock, contentDescription = "Desbloquear controles")
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = 0.72f),
                                    Color.Transparent,
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.85f)
                                )
                            )
                        )
                ) {
                    // Top Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { controller.minimizePlayer() }) {
                            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Minimizar", tint = Color.White)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                color = Color.White,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (item.isStream) "${item.artist} · Streaming" else item.artist,
                                color = Color.White.copy(alpha = 0.72f),
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (item.isStream && !item.sourceUrl.isNullOrBlank()) {
                            IconButton(onClick = { onRequestDownload(item.sourceUrl) }) {
                                Icon(Icons.Rounded.Download, contentDescription = "Baixar", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        IconButton(onClick = { controller.setAudioOnlyMode(true) }) {
                            Icon(Icons.Rounded.Headphones, contentDescription = "Ouvir em segundo plano", tint = Color.White)
                        }
                        IconButton(onClick = onRequestPip) {
                            Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = "Modo PiP", tint = Color.White)
                        }
                    }

                    // Center Playback Controls
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { controller.seekBy(-10_000L) },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Rounded.FastRewind, contentDescription = "-10s", tint = Color.White, modifier = Modifier.size(34.dp))
                        }
                        FilledIconButton(
                            onClick = { controller.togglePlayPause() },
                            modifier = Modifier.size(64.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = Color.White
                            )
                        ) {
                            Icon(
                                imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (state.isPlaying) "Pausar" else "Reproduzir",
                                modifier = Modifier.size(36.dp)
                            )
                        }
                        IconButton(
                            onClick = { controller.seekBy(10_000L) },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Rounded.FastForward, contentDescription = "+10s", tint = Color.White, modifier = Modifier.size(34.dp))
                        }
                    }

                    // Bottom Scrubber & Quick Actions
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        var scrubbingPos by remember(state.positionMs) {
                            mutableFloatStateOf(state.positionMs.toFloat())
                        }
                        var isScrubbing by remember { mutableStateOf(false) }
                        val durationFloat = state.durationMs.coerceAtLeast(1L).toFloat()

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = FormatUtils.formatDurationMs(
                                    if (isScrubbing) scrubbingPos.toLong() else state.positionMs
                                ),
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium
                            )
                            Text(
                                text = FormatUtils.formatDurationMs(state.durationMs),
                                color = Color.White.copy(alpha = 0.72f),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }

                        Slider(
                            value = (if (isScrubbing) scrubbingPos else state.positionMs.toFloat())
                                .coerceIn(0f, durationFloat),
                            onValueChange = {
                                isScrubbing = true
                                scrubbingPos = it
                            },
                            onValueChangeFinished = {
                                controller.seekTo(scrubbingPos.toLong())
                                isScrubbing = false
                            },
                            valueRange = 0f..durationFloat,
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary,
                                inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                            )
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                IconButton(onClick = { isLocked = true }) {
                                    Icon(Icons.Rounded.LockOpen, contentDescription = "Travar tela", tint = Color.White)
                                }
                                Box {
                                    TextButton(onClick = { showSpeedMenu = true }) {
                                        Icon(Icons.Rounded.Speed, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("${state.playbackSpeed}x", color = Color.White)
                                    }
                                    DropdownMenu(
                                        expanded = showSpeedMenu,
                                        onDismissRequest = { showSpeedMenu = false }
                                    ) {
                                        listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { speed ->
                                            DropdownMenuItem(
                                                text = { Text("${speed}x") },
                                                onClick = {
                                                    controller.setPlaybackSpeed(speed)
                                                    showSpeedMenu = false
                                                }
                                            )
                                        }
                                    }
                                }
                                IconButton(onClick = {
                                    resizeMode = when (resizeMode) {
                                        AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                        AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                                        else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                                    }
                                }) {
                                    Icon(Icons.Rounded.AspectRatio, contentDescription = "Proporção", tint = Color.White)
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                IconButton(onClick = { controller.skipPrevious() }) {
                                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Anterior", tint = Color.White)
                                }
                                IconButton(onClick = { controller.skipNext() }) {
                                    Icon(Icons.Rounded.SkipNext, contentDescription = "Próximo", tint = Color.White)
                                }
                                IconButton(onClick = onToggleLandscape) {
                                    Icon(
                                        Icons.Rounded.ScreenRotation,
                                        contentDescription = if (isLandscape) "Retrato" else "Paisagem",
                                        tint = Color.White
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AudioPlayerSurface(
    state: PlayerUiState,
    controller: PlayerController,
    canSwitchToVideo: Boolean,
    onRequestDownload: (String) -> Unit
) {
    val item = state.currentItem ?: return
    val context = LocalContext.current

    var ambientColor by remember { mutableStateOf(Color(0xFF28131A)) }
    val animatedAmbient by animateColorAsState(ambientColor, label = "audioAmbient")

    var showQueueSheet by remember { mutableStateOf(false) }
    var showSpeedMenu by remember { mutableStateOf(false) }

    LaunchedEffect(item.thumbnailUrl) {
        val url = item.thumbnailUrl
        if (url.isNullOrBlank()) {
            ambientColor = Color(0xFF28131A)
            return@LaunchedEffect
        }
        val loadedColor = runCatching {
            val loader = ImageLoader(context)
            val request = ImageRequest.Builder(context)
                .data(url)
                .allowHardware(false)
                .build()
            val result = loader.execute(request) as? SuccessResult
            val bitmap = (result?.drawable as? BitmapDrawable)?.bitmap
            if (bitmap != null) {
                val palette = Palette.from(bitmap).generate()
                val swatch = palette.darkVibrantSwatch
                    ?: palette.vibrantSwatch
                    ?: palette.darkMutedSwatch
                swatch?.let { Color(it.rgb).copy(alpha = 0.65f) }
            } else {
                null
            }
        }.getOrNull()
        ambientColor = loadedColor ?: Color(0xFF28131A)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        animatedAmbient,
                        YspColors.Obsidian,
                        YspColors.Obsidian
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = { controller.minimizePlayer() }) {
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Minimizar", tint = YspColors.TextPrimary)
                }
                Text(
                    text = if (item.isStream) "Reproduzindo Stream" else "Player de Áudio",
                    style = MaterialTheme.typography.labelLarge,
                    color = YspColors.TextSecondary
                )
                Row {
                    if (canSwitchToVideo) {
                        IconButton(onClick = { controller.setAudioOnlyMode(false) }) {
                            Icon(Icons.Rounded.Videocam, contentDescription = "Ver vídeo", tint = YspColors.TextPrimary)
                        }
                    }
                    if (item.isStream && !item.sourceUrl.isNullOrBlank()) {
                        IconButton(onClick = { onRequestDownload(item.sourceUrl) }) {
                            Icon(Icons.Rounded.Download, contentDescription = "Baixar", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }

            Spacer(Modifier.weight(0.6f))

            // Cover Art
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.84f)
                    .aspectRatio(1f),
                shape = RoundedCornerShape(22.dp),
                color = YspColors.Surface2,
                shadowElevation = 14.dp
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(
                        imageVector = Icons.Rounded.Headphones,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(72.dp)
                    )
                    if (!item.thumbnailUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = item.thumbnailUrl,
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }

            Spacer(Modifier.height(28.dp))

            // Track Metadata
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = YspColors.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = item.artist,
                    style = MaterialTheme.typography.bodyLarge,
                    color = YspColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.height(20.dp))

            // Progress Scrubber
            var scrubbingPos by remember(state.positionMs) {
                mutableFloatStateOf(state.positionMs.toFloat())
            }
            var isScrubbing by remember { mutableStateOf(false) }
            val durationFloat = state.durationMs.coerceAtLeast(1L).toFloat()

            Slider(
                value = (if (isScrubbing) scrubbingPos else state.positionMs.toFloat())
                    .coerceIn(0f, durationFloat),
                onValueChange = {
                    isScrubbing = true
                    scrubbingPos = it
                },
                onValueChangeFinished = {
                    controller.seekTo(scrubbingPos.toLong())
                    isScrubbing = false
                },
                valueRange = 0f..durationFloat,
                colors = SliderDefaults.colors(
                    thumbColor = YspColors.TextPrimary,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    inactiveTrackColor = YspColors.Surface3
                )
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = FormatUtils.formatDurationMs(
                        if (isScrubbing) scrubbingPos.toLong() else state.positionMs
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = YspColors.TextSecondary
                )
                Text(
                    text = FormatUtils.formatDurationMs(state.durationMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = YspColors.TextSecondary
                )
            }

            Spacer(Modifier.height(16.dp))

            // Transport Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { controller.toggleShuffle() }) {
                    Icon(
                        imageVector = Icons.Rounded.Shuffle,
                        contentDescription = "Aleatório",
                        tint = if (state.shuffleEnabled) MaterialTheme.colorScheme.primary else YspColors.TextSecondary
                    )
                }
                IconButton(
                    onClick = { controller.skipPrevious() },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Anterior", tint = YspColors.TextPrimary, modifier = Modifier.size(34.dp))
                }
                FilledIconButton(
                    onClick = { controller.togglePlayPause() },
                    modifier = Modifier.size(72.dp),
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = Color.White
                    )
                ) {
                    if (state.isBuffering) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(28.dp),
                            color = Color.White,
                            strokeWidth = 2.5.dp
                        )
                    } else {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (state.isPlaying) "Pausar" else "Reproduzir",
                            modifier = Modifier.size(38.dp)
                        )
                    }
                }
                IconButton(
                    onClick = { controller.skipNext() },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Próximo", tint = YspColors.TextPrimary, modifier = Modifier.size(34.dp))
                }
                IconButton(onClick = { controller.cycleRepeatMode() }) {
                    val repeatIcon = if (state.repeatMode == Player.REPEAT_MODE_ONE) {
                        Icons.Rounded.RepeatOne
                    } else {
                        Icons.Rounded.Repeat
                    }
                    Icon(
                        imageVector = repeatIcon,
                        contentDescription = "Repetir",
                        tint = if (state.repeatMode != Player.REPEAT_MODE_OFF) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            YspColors.TextSecondary
                        }
                    )
                }
            }

            Spacer(Modifier.weight(1f))

            // Footer Actions (Speed + Queue)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box {
                    TextButton(onClick = { showSpeedMenu = true }) {
                        Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Velocidade ${state.playbackSpeed}x")
                    }
                    DropdownMenu(expanded = showSpeedMenu, onDismissRequest = { showSpeedMenu = false }) {
                        listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { speed ->
                            DropdownMenuItem(
                                text = { Text("${speed}x") },
                                onClick = {
                                    controller.setPlaybackSpeed(speed)
                                    showSpeedMenu = false
                                }
                            )
                        }
                    }
                }

                TextButton(onClick = { showQueueSheet = true }) {
                    Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Fila (${state.queue.size})")
                }
            }
        }
    }

    if (showQueueSheet) {
        ModalBottomSheet(
            onDismissRequest = { showQueueSheet = false },
            containerColor = YspColors.Surface1
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "Fila de Reprodução",
                    style = MaterialTheme.typography.titleLarge,
                    color = YspColors.TextPrimary
                )
                Spacer(Modifier.height(12.dp))
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(state.queue) { index, queueItem ->
                        val isCurrent = index == state.currentIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isCurrent) YspColors.CrimsonContainer else YspColors.Surface2)
                                .clickable {
                                    controller.playQueueIndex(index)
                                    showQueueSheet = false
                                }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = queueItem.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isCurrent) MaterialTheme.colorScheme.primary else YspColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = queueItem.artist,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = YspColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isCurrent) {
                                Text(
                                    text = "Tocando",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}
