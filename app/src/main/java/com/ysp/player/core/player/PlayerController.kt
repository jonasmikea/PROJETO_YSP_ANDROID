package com.ysp.player.core.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.ysp.player.core.database.PlaybackHistoryDao
import com.ysp.player.core.database.PlaybackHistoryEntity
import com.ysp.player.core.model.MediaType
import com.ysp.player.core.model.PlayableItem
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

data class PlayerUiState(
    val currentItem: PlayableItem? = null,
    val queue: List<PlayableItem> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val shuffleEnabled: Boolean = false,
    val audioOnlyMode: Boolean = false,
    val isFullPlayerOpen: Boolean = false,
    val isInPipMode: Boolean = false
)

@Singleton
class PlayerController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val historyDao: PlaybackHistoryDao
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private val _playerInstance = MutableStateFlow<Player?>(null)
    val playerInstance: StateFlow<Player?> = _playerInstance.asStateFlow()

    private var mediaController: MediaController? = null
    private var progressJob: Job? = null
    private var lastHistorySaveMs = 0L

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _uiState.update { it.copy(isPlaying = isPlaying) }
            if (!isPlaying) persistCurrentProgress(force = true)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            _uiState.update {
                it.copy(
                    isBuffering = playbackState == Player.STATE_BUFFERING,
                    durationMs = mediaController?.duration?.coerceAtLeast(0L) ?: it.durationMs
                )
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val controller = mediaController ?: return
            val index = controller.currentMediaItemIndex
            val queue = _uiState.value.queue
            val item = queue.getOrNull(index)
            _uiState.update {
                it.copy(
                    currentIndex = index,
                    currentItem = item ?: it.currentItem,
                    audioOnlyMode = if (item?.mediaType == MediaType.AUDIO) true else it.audioOnlyMode,
                    durationMs = controller.duration.coerceAtLeast(item?.durationMs ?: 0L)
                )
            }
            persistCurrentProgress(force = true)
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            _uiState.update { it.copy(repeatMode = repeatMode) }
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            _uiState.update { it.copy(shuffleEnabled = shuffleModeEnabled) }
        }

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            _uiState.update { it.copy(playbackSpeed = playbackParameters.speed) }
        }
    }

    suspend fun ensureConnected(): MediaController {
        mediaController?.let { if (it.isConnected) return it }
        val sessionToken = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val controller = MediaController.Builder(context, sessionToken).buildAsync().await()
        controller.addListener(playerListener)
        mediaController = controller
        _playerInstance.value = controller
        startProgressTicker()
        return controller
    }

    fun playItem(
        item: PlayableItem,
        queue: List<PlayableItem> = listOf(item),
        startPositionMs: Long? = null,
        openFullPlayer: Boolean = true,
        forceAudioOnly: Boolean = item.mediaType == MediaType.AUDIO
    ) {
        scope.launch {
            val controller = ensureConnected()
            val normalizedQueue = if (queue.any { it.id == item.id }) queue else listOf(item)
            val startIndex = normalizedQueue.indexOfFirst { it.id == item.id }.coerceAtLeast(0)

            val resumePos = startPositionMs ?: run {
                val saved = historyDao.getByMediaId(item.id)
                if (saved != null && saved.durationMs > 0L &&
                    saved.resumePositionMs in 3_000L..(saved.durationMs - 5_000L)
                ) {
                    saved.resumePositionMs
                } else {
                    0L
                }
            }

            val mediaItems = normalizedQueue.map { it.toMedia3Item() }
            _uiState.update {
                it.copy(
                    queue = normalizedQueue,
                    currentIndex = startIndex,
                    currentItem = item,
                    audioOnlyMode = forceAudioOnly,
                    isFullPlayerOpen = openFullPlayer,
                    positionMs = resumePos,
                    durationMs = item.durationMs
                )
            }

            controller.setMediaItems(mediaItems, startIndex, resumePos)
            controller.prepare()
            controller.playWhenReady = true
            persistCurrentProgress(force = true)
        }
    }

    fun togglePlayPause() {
        val controller = mediaController ?: return
        if (controller.isPlaying) {
            controller.pause()
        } else {
            if (controller.playbackState == Player.STATE_ENDED) {
                controller.seekTo(0L)
            }
            controller.play()
        }
    }

    fun seekTo(positionMs: Long) {
        val controller = mediaController ?: return
        val duration = controller.duration.coerceAtLeast(0L)
        val clamped = if (duration > 0L) positionMs.coerceIn(0L, duration) else positionMs.coerceAtLeast(0L)
        controller.seekTo(clamped)
        _uiState.update { it.copy(positionMs = clamped) }
    }

    fun seekBy(deltaMs: Long) {
        val controller = mediaController ?: return
        seekTo(controller.currentPosition + deltaMs)
    }

    fun skipNext() {
        val controller = mediaController ?: return
        if (controller.hasNextMediaItem()) {
            controller.seekToNextMediaItem()
        }
    }

    fun skipPrevious() {
        val controller = mediaController ?: return
        if (controller.currentPosition > 3_000L) {
            controller.seekTo(0L)
        } else if (controller.hasPreviousMediaItem()) {
            controller.seekToPreviousMediaItem()
        }
    }

    fun playQueueIndex(index: Int) {
        val controller = mediaController ?: return
        if (index in 0 until controller.mediaItemCount) {
            controller.seekToDefaultPosition(index)
            controller.play()
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        mediaController?.setPlaybackSpeed(speed)
        _uiState.update { it.copy(playbackSpeed = speed) }
    }

    fun cycleRepeatMode() {
        val controller = mediaController ?: return
        val next = when (controller.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        controller.repeatMode = next
    }

    fun toggleShuffle() {
        val controller = mediaController ?: return
        controller.shuffleModeEnabled = !controller.shuffleModeEnabled
    }

    fun setAudioOnlyMode(audioOnly: Boolean) {
        _uiState.update { it.copy(audioOnlyMode = audioOnly) }
    }

    fun openFullPlayer() {
        if (_uiState.value.currentItem != null) {
            _uiState.update { it.copy(isFullPlayerOpen = true) }
        }
    }

    fun minimizePlayer() {
        _uiState.update { it.copy(isFullPlayerOpen = false) }
    }

    fun setPipMode(inPip: Boolean) {
        _uiState.update { it.copy(isInPipMode = inPip) }
    }

    fun stopAndDismiss() {
        persistCurrentProgress(force = true)
        mediaController?.stop()
        mediaController?.clearMediaItems()
        _uiState.value = PlayerUiState()
    }

    fun isActivelyPlayingVideo(): Boolean {
        val state = _uiState.value
        return state.currentItem?.mediaType == MediaType.VIDEO &&
            !state.audioOnlyMode &&
            state.isPlaying &&
            state.isFullPlayerOpen
    }

    private fun startProgressTicker() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                val controller = mediaController
                if (controller != null && controller.mediaItemCount > 0) {
                    val pos = controller.currentPosition.coerceAtLeast(0L)
                    val dur = controller.duration.coerceAtLeast(0L)
                    _uiState.update {
                        it.copy(
                            positionMs = pos,
                            durationMs = if (dur > 0L) dur else it.durationMs,
                            isPlaying = controller.isPlaying
                        )
                    }
                    if (controller.isPlaying) {
                        persistCurrentProgress(force = false)
                    }
                }
                delay(500L)
            }
        }
    }

    private fun persistCurrentProgress(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastHistorySaveMs < 5_000L) return
        val state = _uiState.value
        val item = state.currentItem ?: return
        lastHistorySaveMs = now

        scope.launch(Dispatchers.IO) {
            historyDao.upsert(
                PlaybackHistoryEntity(
                    mediaId = item.id,
                    title = item.title,
                    artist = item.artist,
                    uri = item.uri,
                    thumbnailUrl = item.thumbnailUrl,
                    mediaType = item.mediaType,
                    isStream = item.isStream,
                    sourceUrl = item.sourceUrl,
                    resumePositionMs = state.positionMs,
                    durationMs = state.durationMs.coerceAtLeast(item.durationMs),
                    lastPlayedAt = now
                )
            )
        }
    }

    private fun PlayableItem.toMedia3Item(): MediaItem {
        val extras = Bundle().apply {
            putString("media_type", mediaType.name)
            putBoolean("is_stream", isStream)
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setArtworkUri(thumbnailUrl?.let { Uri.parse(it) })
            .setExtras(extras)
            .build()

        return MediaItem.Builder()
            .setMediaId(id)
            .setUri(Uri.parse(uri))
            .setMediaMetadata(metadata)
            .build()
    }
}
