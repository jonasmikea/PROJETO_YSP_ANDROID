package com.ysp.player.core.download

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.ysp.player.MainActivity
import com.ysp.player.R
import com.ysp.player.core.database.DownloadDao
import com.ysp.player.core.database.DownloadEntity
import com.ysp.player.core.datastore.PreferencesRepository
import com.ysp.player.core.engine.YoutubeDLEngine
import com.ysp.player.core.model.DownloadStatus
import com.ysp.player.core.util.FormatUtils
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DownloadQueueCoordinator @Inject constructor(
    private val youtubeDLEngine: YoutubeDLEngine
) {
    private val userCanceledIds = ConcurrentHashMap.newKeySet<String>()
    private val activeJobs = ConcurrentHashMap<String, Job>()

    val wakeSignals = MutableSharedFlow<Unit>(
        replay = 0,
        extraBufferCapacity = 32,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )

    fun notifyQueueUpdated() {
        wakeSignals.tryEmit(Unit)
    }

    fun clearCanceled(downloadId: String) {
        userCanceledIds.remove(downloadId)
    }

    fun isUserCanceled(downloadId: String): Boolean = userCanceledIds.contains(downloadId)

    fun registerActiveJob(downloadId: String, job: Job) {
        activeJobs[downloadId] = job
    }

    fun unregisterActiveJob(downloadId: String) {
        activeJobs.remove(downloadId)
    }

    fun activeCount(): Int = activeJobs.size

    fun activeIds(): Set<String> = activeJobs.keys.toSet()

    fun cancelOne(downloadId: String) {
        userCanceledIds.add(downloadId)
        youtubeDLEngine.cancelProcess(downloadId)
        activeJobs.remove(downloadId)?.cancel()
        notifyQueueUpdated()
    }

    fun cancelAll(ids: Collection<String>) {
        ids.forEach { id ->
            userCanceledIds.add(id)
            youtubeDLEngine.cancelProcess(id)
            activeJobs.remove(id)?.cancel()
        }
        activeJobs.keys.toList().forEach { id ->
            userCanceledIds.add(id)
            youtubeDLEngine.cancelProcess(id)
            activeJobs.remove(id)?.cancel()
        }
        notifyQueueUpdated()
    }
}

object DownloadQueueNotificationFormatter {
    fun formatOngoingTitle(
        activeTitle: String,
        completedCount: Int,
        totalSessionCount: Int
    ): String {
        return if (totalSessionCount > 1) {
            val currentIndex = (completedCount + 1).coerceAtMost(totalSessionCount)
            "Baixando ($currentIndex/$totalSessionCount) · $activeTitle"
        } else {
            activeTitle
        }
    }

    fun formatOngoingText(
        statusLine: String,
        remainingCount: Int,
        activeCount: Int
    ): String {
        val extras = mutableListOf<String>()
        if (activeCount > 1) extras += "$activeCount ativos"
        if (remainingCount > 0) extras += "$remainingCount na fila"
        return if (extras.isEmpty()) statusLine else "$statusLine · ${extras.joinToString(" · ")}"
    }

    fun formatSummaryText(completed: Int, failed: Int, lastSingleTitle: String?): Pair<String, String> {
        return when {
            completed == 1 && failed == 0 && !lastSingleTitle.isNullOrBlank() ->
                lastSingleTitle to "Download concluído · Salvo na biblioteca"
            failed == 0 ->
                "Downloads concluídos" to "$completed arquivo(s) salvos na biblioteca"
            completed == 0 ->
                "Falha nos downloads" to "$failed item(ns) não puderam ser baixados"
            else ->
                "Playlist finalizada" to "$completed concluído(s) · $failed com erro"
        }
    }
}

@AndroidEntryPoint
class DownloadForegroundService : Service() {

    @Inject
    lateinit var downloadDao: DownloadDao

    @Inject
    lateinit var executionEngine: DownloadExecutionEngine

    @Inject
    lateinit var preferencesRepository: PreferencesRepository

    @Inject
    lateinit var coordinator: DownloadQueueCoordinator

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pumpMutex = Mutex()

    private val notificationManager by lazy {
        getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    }
    private val connectivityManager by lazy {
        getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    }

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    private var pumpCollectorJob: Job? = null
    private val activeProgressMap = ConcurrentHashMap<String, Pair<String, Pair<Int, String>>>()
    private val completedInSession = AtomicInteger(0)
    private val failedInSession = AtomicInteger(0)
    @Volatile
    private var lastCompletedTitle: String? = null
    @Volatile
    private var lastNotifUpdateMs: Long = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        acquireLocks()
        registerNetworkWatcher()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Always call startForeground immediately so Android 12-15 never kills the service
        promoteToForeground(
            title = "YSP Downloads",
            status = "Preparando fila em segundo plano...",
            progress = 0,
            indeterminate = true
        )

        if (intent?.action == ACTION_CANCEL_ALL) {
            serviceScope.launch {
                val pending = downloadDao.getByStatuses(listOf(DownloadStatus.QUEUED, DownloadStatus.RUNNING))
                coordinator.cancelAll(pending.map { it.id })
                pending.forEach { item ->
                    downloadDao.updateCompletion(
                        id = item.id,
                        status = DownloadStatus.CANCELED,
                        outputPath = null,
                        fileSize = 0L,
                        progress = 0f,
                        errorMessage = "Cancelado na notificação"
                    )
                }
                stopCleanly(postSummary = false)
            }
            return START_NOT_STICKY
        }

        ensurePumpLoopStarted()
        coordinator.notifyQueueUpdated()
        return START_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15+ dataSync FGS safety: cancel active jobs without marking them user-canceled
        coordinator.activeIds().forEach { id ->
            // Do not mark as user-canceled so DownloadExecutionEngine requeues cleanly
            serviceScope.launch {
                downloadDao.updateProgress(
                    id = id,
                    progress = 0f,
                    etaSeconds = -1L,
                    statusLine = "Pausado pelo sistema · Abra o app para continuar",
                    status = DownloadStatus.QUEUED
                )
            }
        }
        stopCleanly(postSummary = false)
    }

    override fun onDestroy() {
        unregisterNetworkWatcher()
        releaseLocks()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun ensurePumpLoopStarted() {
        if (pumpCollectorJob?.isActive == true) return
        pumpCollectorJob = serviceScope.launch {
            // Initial pump immediately
            pumpQueue()
            coordinator.wakeSignals.collect {
                pumpQueue()
            }
        }
    }

    private suspend fun pumpQueue() = pumpMutex.withLock {
        val prefs = preferencesRepository.preferencesFlow.first()
        val maxConcurrent = prefs.playlistMaxConcurrent.coerceIn(1, 2)
        val wifiOnly = prefs.playlistWifiOnly
        val onWifi = isOnUnmeteredNetwork()

        val queued = downloadDao.getQueuedOrdered()
        val activeIds = coordinator.activeIds()
        val candidates = queued.filter { it.id !in activeIds && !coordinator.isUserCanceled(it.id) }

        var waitingForWifiCount = 0
        val runnable = mutableListOf<DownloadEntity>()
        for (item in candidates) {
            val requiresWifi = item.playlistBatchId != null && wifiOnly
            if (requiresWifi && !onWifi) {
                waitingForWifiCount++
                if (item.statusLine != "Aguardando Wi-Fi...") {
                    downloadDao.updateProgress(
                        id = item.id,
                        progress = 0f,
                        etaSeconds = -1L,
                        statusLine = "Aguardando Wi-Fi...",
                        status = DownloadStatus.QUEUED
                    )
                }
            } else {
                runnable += item
            }
        }

        val slotsAvailable = (maxConcurrent - coordinator.activeCount()).coerceAtLeast(0)
        val toLaunch = runnable.take(slotsAvailable)

        for (task in toLaunch) {
            launchTask(task)
        }

        val currentActive = coordinator.activeCount()
        val remainingAfterLaunch = (runnable.size - toLaunch.size).coerceAtLeast(0) + waitingForWifiCount

        if (currentActive == 0 && runnable.isEmpty()) {
            if (waitingForWifiCount > 0) {
                promoteToForeground(
                    title = "YSP · Aguardando Wi-Fi",
                    status = "$waitingForWifiCount item(ns) aguardando conexão Wi-Fi",
                    progress = 0,
                    indeterminate = true
                )
            } else {
                // Small grace wait in case another enqueue arrives in the same millisecond
                delay(400L)
                val recheck = downloadDao.getQueuedOrdered()
                if (recheck.isEmpty() && coordinator.activeCount() == 0) {
                    stopCleanly(postSummary = completedInSession.get() + failedInSession.get() > 0)
                } else {
                    coordinator.notifyQueueUpdated()
                }
            }
        } else {
            refreshOngoingNotification(remainingCount = remainingAfterLaunch, force = true)
        }
    }

    private fun launchTask(task: DownloadEntity) {
        val downloadId = task.id
        activeProgressMap[downloadId] = task.title to (0 to "Iniciando download...")

        val job = serviceScope.launch {
            try {
                val outcome = executionEngine.executeTask(
                    downloadId = downloadId,
                    isUserCanceled = { coordinator.isUserCanceled(downloadId) },
                    onProgress = { pct, statusLine ->
                        activeProgressMap[downloadId] = task.title to (pct to statusLine)
                        serviceScope.launch {
                            val remaining = (downloadDao.getQueuedOrdered().size).coerceAtLeast(0)
                            refreshOngoingNotification(remainingCount = remaining, force = false)
                        }
                    }
                )

                when (outcome) {
                    is DownloadExecutionOutcome.Completed -> {
                        completedInSession.incrementAndGet()
                        lastCompletedTitle = outcome.title
                    }
                    is DownloadExecutionOutcome.Failed -> {
                        failedInSession.incrementAndGet()
                    }
                    else -> Unit
                }
            } finally {
                activeProgressMap.remove(downloadId)
                coordinator.unregisterActiveJob(downloadId)
                coordinator.notifyQueueUpdated()
            }
        }

        coordinator.registerActiveJob(downloadId, job)
    }

    private fun refreshOngoingNotification(remainingCount: Int, force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastNotifUpdateMs < 400L) return
        lastNotifUpdateMs = now

        val entries = activeProgressMap.values.toList()
        val primary = entries.firstOrNull() ?: return
        val activeTitle = primary.first
        val (pct, statusLine) = primary.second

        val completed = completedInSession.get()
        val failed = failedInSession.get()
        val totalSession = completed + failed + entries.size + remainingCount

        val notifTitle = DownloadQueueNotificationFormatter.formatOngoingTitle(
            activeTitle = activeTitle,
            completedCount = completed + failed,
            totalSessionCount = totalSession
        )
        val notifText = DownloadQueueNotificationFormatter.formatOngoingText(
            statusLine = statusLine,
            remainingCount = remainingCount,
            activeCount = entries.size
        )

        promoteToForeground(
            title = notifTitle,
            status = notifText,
            progress = pct,
            indeterminate = pct <= 0
        )
    }

    private fun promoteToForeground(
        title: String,
        status: String,
        progress: Int,
        indeterminate: Boolean
    ) {
        val notification = buildOngoingNotification(title, status, progress, indeterminate)
        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        runCatching {
            ServiceCompat.startForeground(this, ONGOING_NOTIFICATION_ID, notification, serviceType)
        }.onFailure {
            notificationManager.notify(ONGOING_NOTIFICATION_ID, notification)
        }
    }

    private fun buildOngoingNotification(
        title: String,
        status: String,
        progress: Int,
        indeterminate: Boolean
    ): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            101,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelIntent = Intent(this, DownloadForegroundService::class.java).apply {
            action = ACTION_CANCEL_ALL
        }
        val cancelPending = PendingIntent.getService(
            this,
            102,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_DOWNLOADS)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(status)
            .setContentIntent(openPending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setProgress(100, progress.coerceIn(0, 100), indeterminate)
            .addAction(0, "Cancelar fila", cancelPending)
            .build()
    }

    private fun postSummaryNotification() {
        val completed = completedInSession.get()
        val failed = failedInSession.get()
        if (completed == 0 && failed == 0) return

        val (title, text) = DownloadQueueNotificationFormatter.formatSummaryText(
            completed = completed,
            failed = failed,
            lastSingleTitle = lastCompletedTitle
        )
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            103,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(this, CHANNEL_DOWNLOADS)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openPending)
            .setAutoCancel(true)
            .setOngoing(false)
            .build()
        notificationManager.notify(SUMMARY_NOTIFICATION_ID, notif)
    }

    private fun stopCleanly(postSummary: Boolean) {
        if (postSummary) {
            postSummaryNotification()
        }
        completedInSession.set(0)
        failedInSession.set(0)
        lastCompletedTitle = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun acquireLocks() {
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "YSP::DownloadQueueWakeLock").apply {
                setReferenceCounted(false)
                acquire(4L * 60L * 60L * 1000L) // max 4h safety cap
            }
        }
        runCatching {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val lockMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                @Suppress("DEPRECATION")
                WifiManager.WIFI_MODE_FULL_HIGH_PERF
            }
            wifiLock = wm.createWifiLock(lockMode, "YSP::DownloadWifiLock").apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun releaseLocks() {
        runCatching { wakeLock?.let { if (it.isHeld) it.release() } }
        runCatching { wifiLock?.let { if (it.isHeld) it.release() } }
        wakeLock = null
        wifiLock = null
    }

    private fun isOnUnmeteredNetwork(): Boolean {
        val activeNetwork = connectivityManager.activeNetwork ?: return false
        val caps = connectivityManager.getNetworkCapabilities(activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    private fun registerNetworkWatcher() {
        runCatching {
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    coordinator.notifyQueueUpdated()
                }

                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                    if (networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) {
                        coordinator.notifyQueueUpdated()
                    }
                }
            }
            connectivityManager.registerDefaultNetworkCallback(cb)
            networkCallback = cb
        }
    }

    private fun unregisterNetworkWatcher() {
        networkCallback?.let { cb ->
            runCatching { connectivityManager.unregisterNetworkCallback(cb) }
        }
        networkCallback = null
    }

    companion object {
        const val CHANNEL_DOWNLOADS = "ysp_downloads"
        const val ACTION_START_OR_RESUME = "com.ysp.player.action.START_DOWNLOAD_QUEUE"
        const val ACTION_CANCEL_ALL = "com.ysp.player.action.CANCEL_ALL_DOWNLOADS"

        private const val ONGOING_NOTIFICATION_ID = 4100
        private const val SUMMARY_NOTIFICATION_ID = 4101

        fun start(context: Context) {
            val intent = Intent(context, DownloadForegroundService::class.java).apply {
                action = ACTION_START_OR_RESUME
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }
    }
}
