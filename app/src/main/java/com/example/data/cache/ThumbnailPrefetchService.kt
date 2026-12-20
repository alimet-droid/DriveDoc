package com.example.data.cache

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.model.BrowserTab
import com.example.data.model.DriveFolder
import com.example.data.model.DriveImage
import com.example.data.model.DriveVideo
import com.example.data.model.FolderCoverState
import com.example.data.model.SortOrder
import com.example.data.model.ThumbnailState
import com.example.data.repository.DriveRepository
import com.example.data.repository.FolderCoverMedia
import com.example.data.repository.SessionExpiredException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Describes which Google Drive folder, tab, or search view to scan and pre-generate thumbnails for.
 */
data class ThumbnailBatchTarget(
    val displayName: String,
    val activeTab: BrowserTab,
    val folderId: String,
    val isRootSharedTab: Boolean,
    val searchQuery: String?,
    val sortOrder: SortOrder,
    val initialFolders: List<DriveFolder>,
    val initialVideos: List<DriveVideo>,
    val initialImages: List<DriveImage>,
    val initialNextPageToken: String?,
    val isGoogleDriveSource: Boolean = true,
    val folderCoverPeeker: (suspend (String) -> FolderCoverMedia?)? = null
)

/**
 * Live state exposed to the Compose UI while background thumbnail pre-generation runs.
 */
data class ThumbnailBatchProgress(
    val isRunning: Boolean = false,
    val isScanningPages: Boolean = false,
    val targetName: String = "",
    val scannedPages: Int = 0,
    val completedCount: Int = 0,
    val totalCount: Int = 0,
    val failedCount: Int = 0
) {
    val fraction: Float
        get() = if (totalCount > 0) {
            (completedCount.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
}

sealed interface ThumbnailBatchEvent {
    data class MediaThumbnailReady(
        val itemId: String,
        val state: ThumbnailState.Ready
    ) : ThumbnailBatchEvent

    data class FolderCoverReady(
        val folderId: String,
        val coverState: FolderCoverState.Ready
    ) : ThumbnailBatchEvent

    data class Finished(
        val message: String,
        val sessionExpired: Boolean = false
    ) : ThumbnailBatchEvent
}

/**
 * Process-scoped coordinator bridging [DriveCineViewModel] and [ThumbnailPrefetchService].
 * Keeps running in the same process while the foreground service keeps the app alive in the
 * background when the user switches apps or locks the screen.
 */
object ThumbnailPrefetchCoordinator {

    @Volatile
    internal var repository: DriveRepository? = null

    @Volatile
    internal var thumbnailEngine: VideoThumbnailEngine? = null

    @Volatile
    internal var pendingTarget: ThumbnailBatchTarget? = null

    private val _progress = MutableStateFlow(ThumbnailBatchProgress())
    val progress: StateFlow<ThumbnailBatchProgress> = _progress.asStateFlow()

    private val _events = MutableSharedFlow<ThumbnailBatchEvent>(extraBufferCapacity = 256)
    val events: SharedFlow<ThumbnailBatchEvent> = _events.asSharedFlow()

    fun configure(
        repository: DriveRepository,
        thumbnailEngine: VideoThumbnailEngine
    ) {
        this.repository = repository
        this.thumbnailEngine = thumbnailEngine
    }

    fun start(context: Context, target: ThumbnailBatchTarget) {
        pendingTarget = target
        val intent = Intent(context, ThumbnailPrefetchService::class.java).apply {
            action = ThumbnailPrefetchService.ACTION_START
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun stop(context: Context) {
        val intent = Intent(context, ThumbnailPrefetchService::class.java).apply {
            action = ThumbnailPrefetchService.ACTION_STOP
        }
        runCatching { context.startService(intent) }
        _progress.value = ThumbnailBatchProgress()
    }

    internal fun updateProgress(transform: (ThumbnailBatchProgress) -> ThumbnailBatchProgress) {
        _progress.update(transform)
    }

    internal fun resetProgress() {
        _progress.value = ThumbnailBatchProgress()
    }

    internal fun emitEvent(event: ThumbnailBatchEvent) {
        _events.tryEmit(event)
    }
}

/**
 * Google Play-compliant `dataSync` Foreground Service that fetches all pages of a Google Drive
 * folder and pre-generates cached thumbnails in the background without stopping when minimized.
 */
class ThumbnailPrefetchService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var batchJob: Job? = null
    private var lastNotificationUpdateMs: Long = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                cancelAndStop(
                    finishedMessage = getString(R.string.thumb_batch_stopped)
                )
                return START_NOT_STICKY
            }

            ACTION_START -> {
                ensureNotificationChannel()
                val target = ThumbnailPrefetchCoordinator.pendingTarget
                if (target == null) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                startForegroundSafe(
                    buildNotification(
                        title = getString(R.string.thumb_batch_notif_title, target.displayName),
                        content = getString(R.string.thumb_batch_scanning),
                        progress = 0,
                        max = 0,
                        indeterminate = true
                    )
                )
                launchBatchGeneration(target)
                return START_NOT_STICKY
            }

            else -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        cancelAndStop(
            finishedMessage = getString(R.string.thumb_batch_timeout)
        )
    }

    private fun launchBatchGeneration(target: ThumbnailBatchTarget) {
        batchJob?.cancel()
        val repository = ThumbnailPrefetchCoordinator.repository
        val engine = ThumbnailPrefetchCoordinator.thumbnailEngine
        if (repository == null || engine == null) {
            cancelAndStop(finishedMessage = null)
            return
        }

        batchJob = serviceScope.launch {
            try {
                ThumbnailPrefetchCoordinator.updateProgress {
                    ThumbnailBatchProgress(
                        isRunning = true,
                        isScanningPages = true,
                        targetName = target.displayName,
                        scannedPages = 1
                    )
                }

                // 1. Collect all remaining pages in the folder/view so every item is included
                val allFolders = linkedMapOf<String, DriveFolder>().apply {
                    target.initialFolders.forEach { put(it.id, it) }
                }
                val allVideos = linkedMapOf<String, DriveVideo>().apply {
                    target.initialVideos.forEach { put(it.id, it) }
                }
                val allImages = linkedMapOf<String, DriveImage>().apply {
                    target.initialImages.forEach { put(it.id, it) }
                }

                var nextToken = if (target.isGoogleDriveSource) target.initialNextPageToken else null
                var pageCount = 1
                while (!nextToken.isNullOrBlank() && pageCount < MAX_SCAN_PAGES && isActive) {
                    val pageResult = when {
                        !target.searchQuery.isNullOrBlank() -> {
                            repository.searchDrive(target.searchQuery, target.sortOrder, nextToken)
                        }
                        target.activeTab == BrowserTab.ALL_VIDEOS -> {
                            repository.listAllVideos(target.sortOrder, nextToken)
                        }
                        target.isRootSharedTab -> {
                            repository.listSharedItems(target.sortOrder, nextToken)
                        }
                        else -> {
                            repository.listFolderContents(target.folderId, target.sortOrder, nextToken)
                        }
                    }

                    pageResult.folders.forEach { allFolders[it.id] = it }
                    pageResult.videos.forEach { allVideos[it.id] = it }
                    pageResult.images.forEach { allImages[it.id] = it }
                    nextToken = pageResult.nextPageToken
                    pageCount++

                    val discoveredTotal = allVideos.size + allImages.size + allFolders.size
                    ThumbnailPrefetchCoordinator.updateProgress { current ->
                        current.copy(
                            isScanningPages = true,
                            scannedPages = pageCount,
                            totalCount = discoveredTotal
                        )
                    }
                    postNotificationThrottled(
                        title = getString(R.string.thumb_batch_notif_title, target.displayName),
                        content = getString(R.string.thumb_batch_scanning_count, discoveredTotal),
                        progress = 0,
                        max = 0,
                        indeterminate = true
                    )
                }

                val videosList = allVideos.values.toList()
                val imagesList = allImages.values.toList()
                val foldersList = allFolders.values.toList()
                val totalWorkItems = videosList.size + imagesList.size + foldersList.size

                if (totalWorkItems == 0) {
                    ThumbnailPrefetchCoordinator.resetProgress()
                    ThumbnailPrefetchCoordinator.emitEvent(
                        ThumbnailBatchEvent.Finished(
                            message = getString(R.string.thumb_batch_empty)
                        )
                    )
                    stopServiceGracefully()
                    return@launch
                }

                // Separate already-cached media items so progress starts accurately
                val completedCounter = AtomicInteger(0)
                val failedCounter = AtomicInteger(0)

                val uncachedVideos = mutableListOf<DriveVideo>()
                videosList.forEach { video ->
                    val cached = engine.getCachedThumbnail(video.id)
                    if (cached != null) {
                        completedCounter.incrementAndGet()
                        ThumbnailPrefetchCoordinator.emitEvent(
                            ThumbnailBatchEvent.MediaThumbnailReady(video.id, cached)
                        )
                    } else {
                        uncachedVideos.add(video)
                    }
                }

                val uncachedImages = mutableListOf<DriveImage>()
                imagesList.forEach { image ->
                    val cached = engine.getCachedThumbnail(image.id)
                    if (cached != null) {
                        completedCounter.incrementAndGet()
                        ThumbnailPrefetchCoordinator.emitEvent(
                            ThumbnailBatchEvent.MediaThumbnailReady(image.id, cached)
                        )
                    } else {
                        uncachedImages.add(image)
                    }
                }

                ThumbnailPrefetchCoordinator.updateProgress {
                    ThumbnailBatchProgress(
                        isRunning = true,
                        isScanningPages = false,
                        targetName = target.displayName,
                        scannedPages = pageCount,
                        completedCount = completedCounter.get(),
                        totalCount = totalWorkItems,
                        failedCount = 0
                    )
                }
                postNotificationThrottled(
                    title = getString(R.string.thumb_batch_notif_title, target.displayName),
                    content = getString(
                        R.string.thumb_batch_notif_progress,
                        completedCounter.get(),
                        totalWorkItems
                    ),
                    progress = completedCounter.get(),
                    max = totalWorkItems,
                    indeterminate = false,
                    force = true
                )

                // 2. Process images, videos, and folder covers with bounded parallelism
                val workerSemaphore = Semaphore(permits = WORKER_CONCURRENCY)

                fun notifyProgressTick() {
                    val done = completedCounter.get()
                    val failed = failedCounter.get()
                    ThumbnailPrefetchCoordinator.updateProgress { current ->
                        current.copy(
                            completedCount = done,
                            failedCount = failed
                        )
                    }
                    postNotificationThrottled(
                        title = getString(R.string.thumb_batch_notif_title, target.displayName),
                        content = getString(
                            R.string.thumb_batch_notif_progress,
                            done,
                            totalWorkItems
                        ),
                        progress = done,
                        max = totalWorkItems,
                        indeterminate = false
                    )
                }

                coroutineScope {
                    // Images first (fastest HTTP thumbnails)
                    val imageJobs = uncachedImages.map { image ->
                        async {
                            workerSemaphore.withPermit {
                                if (!isActive) return@withPermit
                                val result = engine.loadOrFetchImageThumbnail(image)
                                if (result is ThumbnailState.Ready) {
                                    ThumbnailPrefetchCoordinator.emitEvent(
                                        ThumbnailBatchEvent.MediaThumbnailReady(image.id, result)
                                    )
                                } else {
                                    failedCounter.incrementAndGet()
                                }
                                completedCounter.incrementAndGet()
                                notifyProgressTick()
                            }
                        }
                    }

                    // Videos (uses Drive thumbnail when available, otherwise MediaMetadataRetriever)
                    val videoJobs = uncachedVideos.map { video ->
                        async {
                            workerSemaphore.withPermit {
                                if (!isActive) return@withPermit
                                val result = engine.loadOrExtractThumbnail(video)
                                if (result is ThumbnailState.Ready) {
                                    ThumbnailPrefetchCoordinator.emitEvent(
                                        ThumbnailBatchEvent.MediaThumbnailReady(video.id, result)
                                    )
                                } else {
                                    failedCounter.incrementAndGet()
                                }
                                completedCounter.incrementAndGet()
                                notifyProgressTick()
                            }
                        }
                    }

                    // Folder covers
                    val folderJobs = foldersList.map { folder ->
                        async {
                            workerSemaphore.withPermit {
                                if (!isActive) return@withPermit
                                val coverMedia = if (target.folderCoverPeeker != null) {
                                    target.folderCoverPeeker.invoke(folder.id)
                                } else {
                                    repository.peekFirstMediaInFolder(folder.id)
                                }
                                when (coverMedia) {
                                    is FolderCoverMedia.Video -> {
                                        val result = engine.loadOrExtractThumbnail(coverMedia.video)
                                        if (result is ThumbnailState.Ready) {
                                            ThumbnailPrefetchCoordinator.emitEvent(
                                                ThumbnailBatchEvent.MediaThumbnailReady(coverMedia.video.id, result)
                                            )
                                            ThumbnailPrefetchCoordinator.emitEvent(
                                                ThumbnailBatchEvent.FolderCoverReady(
                                                    folder.id,
                                                    FolderCoverState.Ready(result.localFilePath, isFromVideo = true)
                                                )
                                            )
                                        }
                                    }
                                    is FolderCoverMedia.Image -> {
                                        val result = engine.loadOrFetchImageThumbnail(coverMedia.image)
                                        if (result is ThumbnailState.Ready) {
                                            ThumbnailPrefetchCoordinator.emitEvent(
                                                ThumbnailBatchEvent.MediaThumbnailReady(coverMedia.image.id, result)
                                            )
                                            ThumbnailPrefetchCoordinator.emitEvent(
                                                ThumbnailBatchEvent.FolderCoverReady(
                                                    folder.id,
                                                    FolderCoverState.Ready(result.localFilePath, isFromVideo = false)
                                                )
                                            )
                                        }
                                    }
                                    null -> Unit
                                }
                                completedCounter.incrementAndGet()
                                notifyProgressTick()
                            }
                        }
                    }

                    (imageJobs + videoJobs + folderJobs).awaitAll()
                }

                val readyCount = (totalWorkItems - failedCounter.get()).coerceAtLeast(0)
                ThumbnailPrefetchCoordinator.resetProgress()
                ThumbnailPrefetchCoordinator.emitEvent(
                    ThumbnailBatchEvent.Finished(
                        message = getString(
                            R.string.thumb_batch_completed_fmt,
                            readyCount,
                            totalWorkItems
                        )
                    )
                )
                stopServiceGracefully()
            } catch (_: CancellationException) {
                // Handled by cancelAndStop
            } catch (_: SessionExpiredException) {
                ThumbnailPrefetchCoordinator.resetProgress()
                ThumbnailPrefetchCoordinator.emitEvent(
                    ThumbnailBatchEvent.Finished(
                        message = getString(R.string.error_session_expired),
                        sessionExpired = true
                    )
                )
                stopServiceGracefully()
            } catch (e: Exception) {
                ThumbnailPrefetchCoordinator.resetProgress()
                ThumbnailPrefetchCoordinator.emitEvent(
                    ThumbnailBatchEvent.Finished(
                        message = e.localizedMessage ?: getString(R.string.thumb_batch_error)
                    )
                )
                stopServiceGracefully()
            }
        }
    }

    private fun cancelAndStop(finishedMessage: String?) {
        batchJob?.cancel()
        batchJob = null
        ThumbnailPrefetchCoordinator.resetProgress()
        if (!finishedMessage.isNullOrBlank()) {
            ThumbnailPrefetchCoordinator.emitEvent(
                ThumbnailBatchEvent.Finished(message = finishedMessage)
            )
        }
        stopServiceGracefully()
    }

    private fun stopServiceGracefully() {
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
        stopSelf()
    }

    private fun startForegroundSafe(notification: Notification) {
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
    }

    private fun postNotificationThrottled(
        title: String,
        content: String,
        progress: Int,
        max: Int,
        indeterminate: Boolean,
        force: Boolean = false
    ) {
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastNotificationUpdateMs < NOTIF_THROTTLE_MS) return
        lastNotificationUpdateMs = now
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        runCatching {
            nm.notify(
                NOTIFICATION_ID,
                buildNotification(title, content, progress, max, indeterminate)
            )
        }
    }

    private fun buildNotification(
        title: String,
        content: String,
        progress: Int,
        max: Int,
        indeterminate: Boolean
    ): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            REQ_OPEN_APP,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, ThumbnailPrefetchService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            REQ_STOP_SERVICE,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(content)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setProgress(max, progress, indeterminate)
            .setContentIntent(openPendingIntent)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(
                0,
                getString(R.string.thumb_batch_stop_action),
                stopPendingIntent
            )
            .build()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.thumb_batch_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = getString(R.string.thumb_batch_channel_desc)
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    override fun onDestroy() {
        batchJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.example.action.START_THUMB_PREFETCH"
        const val ACTION_STOP = "com.example.action.STOP_THUMB_PREFETCH"

        private const val CHANNEL_ID = "drivecine_thumb_prefetch"
        private const val NOTIFICATION_ID = 4102
        private const val REQ_OPEN_APP = 4103
        private const val REQ_STOP_SERVICE = 4104
        private const val NOTIF_THROTTLE_MS = 450L
        private const val WORKER_CONCURRENCY = 4
        private const val MAX_SCAN_PAGES = 60
    }
}
