package cn.sandatt.ytdlpandroid.download

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationManagerCompat
import cn.sandatt.ytdlpandroid.YtdApplication
import cn.sandatt.ytdlpandroid.data.DownloadState
import cn.sandatt.ytdlpandroid.data.DownloadTaskEntity
import cn.sandatt.ytdlpandroid.engine.DownloadCanceledException
import cn.sandatt.ytdlpandroid.engine.DownloadPhase
import cn.sandatt.ytdlpandroid.engine.EngineException
import cn.sandatt.ytdlpandroid.engine.FormatPlanner
import cn.sandatt.ytdlpandroid.storage.MediaStorePublisher
import cn.sandatt.ytdlpandroid.storage.StorageException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File

/** One media transfer worker, with one bounded look-ahead metadata worker. */
class DownloadForegroundService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var worker: Job? = null
    private var prefetchWorker: Job? = null
    @Volatile private var activeTaskId: String? = null
    @Volatile private var prefetchTaskId: String? = null
    @Volatile private var timeoutTaskId: String? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private val app get() = application as YtdApplication
    private val repository get() = app.repository
    private val engine get() = app.engine
    private val publisher by lazy { MediaStorePublisher(this) }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> start(intent.getStringExtra(EXTRA_TASK_ID), startId)
            ACTION_CANCEL -> cancel(intent.getStringExtra(EXTRA_TASK_ID), startId)
        }
        return START_NOT_STICKY
    }

    private fun start(taskId: String?, startId: Int) {
        if (taskId.isNullOrBlank()) {
            stopSelf(startId)
            return
        }
        synchronized(this) {
            if (worker?.isActive == true) return
            worker = serviceScope.launch { runQueue(startId) }
        }
    }

    private suspend fun runQueue(startId: Int) {
        try {
            // Startup recovery must finish before this process claims any new task;
            // otherwise recovery can mistake a fresh download for an interrupted one.
            app.awaitTaskRecovery()
            while (true) {
                val task = repository.getNextPending() ?: break
                if (task.state == DownloadState.PREFETCHING.name) {
                    val job = prefetchWorker
                    if (job?.isActive == true) {
                        job.join()
                    } else {
                        // A process restart cannot safely reuse a half-written infojson.
                        repository.markPrefetchFallback(task.id)
                    }
                    continue
                }
                if (repository.claimForDownload(task.id)) {
                    val claimedTask = repository.get(task.id)
                    if (claimedTask != null) runTask(claimedTask)
                }
            }
        } finally {
            synchronized(this) { worker = null }
            stopForegroundCompat()
            stopSelf(startId)
        }
    }

    private suspend fun runTask(initialTask: DownloadTaskEntity) {
        val taskId = initialTask.id
        var task = initialTask
        val stagingDirectory = task.stagingPath?.let(::File) ?: createStagingDirectory(taskId)
        stagingDirectory.mkdirs()
        activeTaskId = taskId
        try {
            DownloadNotifications.ensureChannel(this)
            startAsForeground(task)
            acquireWakeLock()
            val reusableInfoPath = task.prefetchInfoPath
                ?.takeIf {
                    val createdAt = task.prefetchedAt ?: return@takeIf false
                    val age = System.currentTimeMillis() - createdAt
                    age in 0..PREFETCH_TTL_MS
                }
                ?.takeIf { File(it).isFile }
            if (reusableInfoPath == null) {
                repository.updateState(taskId, DownloadState.DOWNLOADING, "正在解析视频")
                updateNotification(task, "正在解析视频", 0f)
                val parsedVideo = engine.parse(task.sourceUrl, taskId)
                val plan = FormatPlanner.bestVideoPlan(parsedVideo)
                repository.updatePreparedTask(taskId, parsedVideo, plan)
                task = task.copy(
                    title = parsedVideo.title,
                    thumbnailUrl = parsedVideo.thumbnailUrl,
                    selectedLabel = plan.label,
                    formatSelector = plan.selector,
                    isAudio = plan.isAudio,
                    totalBytes = plan.expectedBytes,
                    statusText = "正在下载",
                    prefetchInfoPath = null,
                    prefetchedAt = null,
                )
            } else {
                repository.updateState(taskId, DownloadState.DOWNLOADING, "正在使用预解析结果")
                updateNotification(task, "正在使用预解析结果", 0f)
            }
            publisher.requireEnoughTemporarySpace(stagingDirectory, task.totalBytes)
            updateNotification(task, "正在准备下载", 0f)
            startOneItemPrefetch()
            var lastDatabaseUpdate = 0L
            val staged = engine.download(
                taskId = taskId,
                sourceUrl = task.sourceUrl,
                formatSelector = task.formatSelector,
                isAudio = task.isAudio,
                stagingDirectory = stagingDirectory,
                prefetchInfoPath = reusableInfoPath,
            ) { update ->
                val state = if (update.phase == DownloadPhase.MERGING) DownloadState.MERGING else DownloadState.DOWNLOADING
                val status = if (state == DownloadState.MERGING) "正在合并音视频" else "正在下载"
                updateNotification(task, status, update.progress)
                val now = System.currentTimeMillis()
                if (now - lastDatabaseUpdate >= PROGRESS_PERSIST_INTERVAL_MS || state == DownloadState.MERGING) {
                    lastDatabaseUpdate = now
                    serviceScope.launch {
                        repository.updateProgress(
                            id = taskId,
                            state = state,
                            progress = update.progress,
                            downloadedBytes = update.downloadedBytes,
                            totalBytes = task.totalBytes,
                            speedBytesPerSecond = update.speedBytesPerSecond,
                            etaSeconds = update.etaSeconds,
                            status = status,
                        )
                    }
                }
            }
            repository.updateState(taskId, DownloadState.PUBLISHING, "正在保存到下载目录")
            updateNotification(task, "正在保存到下载目录", 99f)
            val published = publisher.publish(staged, task.title, task.isAudio)
            repository.markCompleted(taskId, published.uri.toString(), published.displayName)
            app.logger.info("下载完成，已发布媒体库：${published.displayName}")
        } catch (error: DownloadCanceledException) {
            if (timeoutTaskId == taskId) {
                markTimeoutFailure(taskId)
            } else {
                repository.updateState(taskId, DownloadState.CANCELED, "已取消")
            }
            app.logger.info("下载已取消")
        } catch (error: EngineException) {
            if (timeoutTaskId == taskId) {
                markTimeoutFailure(taskId)
            } else {
                repository.updateState(taskId, DownloadState.FAILED, "下载失败", error.message)
            }
            app.logger.warn("下载任务失败", error)
        } catch (error: StorageException) {
            if (timeoutTaskId == taskId) {
                markTimeoutFailure(taskId)
            } else {
                repository.updateState(taskId, DownloadState.FAILED, "保存失败", error.message)
            }
            app.logger.warn("下载任务存储失败", error)
        } catch (error: Exception) {
            if (timeoutTaskId == taskId) {
                markTimeoutFailure(taskId)
            } else {
                repository.updateState(taskId, DownloadState.FAILED, "下载失败", "保存或下载时发生异常，请重试。")
            }
            app.logger.error("下载任务出现未处理异常", error)
        } finally {
            // The finished media was copied into MediaStore; staging never contains user-visible files.
            stagingDirectory.deleteRecursively()
            deletePrefetchDirectory(taskId)
            releaseWakeLock()
            activeTaskId = null
            engine.finishTask(taskId)
            timeoutTaskId = null
        }
    }

    private fun cancel(requestedTaskId: String?, startId: Int) {
        val taskId = requestedTaskId ?: activeTaskId
        if (taskId == null) {
            stopSelf(startId)
            return
        }
        if (taskId != activeTaskId) {
            serviceScope.launch {
                repository.get(taskId)?.let { task ->
                    when (task.state) {
                        DownloadState.PREFETCHING.name -> {
                            engine.cancelPrefetch(taskId)
                            repository.updateState(taskId, DownloadState.CANCELED, "已取消")
                            task.prefetchInfoPath?.let(::File)?.delete()
                            deletePrefetchDirectory(taskId)
                        }
                        DownloadState.QUEUED.name,
                        DownloadState.READY.name -> {
                            task.stagingPath?.let(::File)?.deleteRecursively()
                            task.prefetchInfoPath?.let(::File)?.delete()
                            deletePrefetchDirectory(taskId)
                            repository.updateState(taskId, DownloadState.CANCELED, "已取消")
                        }
                    }
                }
            }
        } else {
            engine.cancel(taskId)
            updateNotificationForCancel()
        }
    }

    private fun startAsForeground(task: DownloadTaskEntity) {
        val notification = DownloadNotifications.build(this, task, "正在准备下载", 0f)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(DownloadNotifications.NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(DownloadNotifications.NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(task: DownloadTaskEntity, status: String, progress: Float) {
        NotificationManagerCompat.from(this).notify(
            DownloadNotifications.NOTIFICATION_ID,
            DownloadNotifications.build(this, task, status, progress),
        )
    }

    private fun updateNotificationForCancel() {
        activeTaskId?.let { id ->
            serviceScope.launch {
                repository.get(id)?.let { task -> updateNotification(task, "正在取消…", task.progress) }
            }
        }
    }

    private suspend fun markTimeoutFailure(taskId: String) {
        repository.updateState(
            taskId,
            DownloadState.FAILED,
            "下载已停止",
            "下载超过 Android 系统允许的最长后台运行时间。",
        )
    }

    private fun createStagingDirectory(taskId: String): File {
        val root = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: filesDir
        return File(root, "staging/$taskId").apply { mkdirs() }
    }

    /** Starts only one look-ahead process, after the active item is ready to transfer bytes. */
    private fun startOneItemPrefetch() {
        if (prefetchWorker?.isActive == true) return
        prefetchWorker = serviceScope.launch {
            val task = repository.getNextQueued() ?: return@launch
            if (!repository.claimForPrefetch(task.id)) return@launch
            prefetchTaskId = task.id
            val prefetchDirectory = createPrefetchDirectory(task.id)
            try {
                val result = engine.prefetch(task.id, task.sourceUrl, prefetchDirectory)
                val updated = repository.markPrefetched(task.id, result.video, result.plan, result.infoPath, result.createdAt)
                if (updated > 0) {
                    app.logger.info("下一任务预解析完成：${result.video.title}")
                } else {
                    // Cancellation can race with the final database write. Never leave metadata
                    // containing signed URLs behind when the task no longer owns it.
                    deletePrefetchDirectory(task.id)
                }
            } catch (error: DownloadCanceledException) {
                deletePrefetchDirectory(task.id)
                repository.updateState(task.id, DownloadState.CANCELED, "已取消")
            } catch (error: Exception) {
                // Prefetch is an accelerator only. The queued media remains downloadable with a
                // normal fresh extraction when it reaches the front of the queue.
                deletePrefetchDirectory(task.id)
                repository.markPrefetchFallback(task.id)
                app.logger.warn("下一任务预解析失败，将在下载时重新解析", error)
            } finally {
                prefetchTaskId = null
            }
        }
    }

    private fun createPrefetchDirectory(taskId: String): File = File(cacheDir, "queue-prefetch/$taskId").apply { mkdirs() }

    private fun deletePrefetchDirectory(taskId: String) {
        File(cacheDir, "queue-prefetch/$taskId").deleteRecursively()
    }

    private fun acquireWakeLock() {
        val power = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "$packageName:download").apply {
            setReferenceCounted(false)
            acquire(MAX_WAKE_LOCK_MS)
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.runCatching { if (isHeld) release() }
        wakeLock = null
    }

    @Suppress("DEPRECATION")
    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            stopForeground(true)
        }
    }

    // Android 15+ dataSync services have a system-enforced time limit; leave a clear task result.
    override fun onTimeout(startId: Int, fgsType: Int) {
        val id = activeTaskId ?: return
        timeoutTaskId = id
        engine.cancel(id)
        serviceScope.launch {
            markTimeoutFailure(id)
            stopForegroundCompat()
            stopSelf(startId)
        }
    }

    override fun onDestroy() {
        activeTaskId?.let(engine::cancel)
        prefetchTaskId?.let(engine::cancelPrefetch)
        releaseWakeLock()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "cn.sandatt.ytdlpandroid.action.START_DOWNLOAD"
        const val ACTION_CANCEL = "cn.sandatt.ytdlpandroid.action.CANCEL_DOWNLOAD"
        const val EXTRA_TASK_ID = "task_id"
        private const val PROGRESS_PERSIST_INTERVAL_MS = 700L
        private const val MAX_WAKE_LOCK_MS = 6L * 60L * 60L * 1000L
        private const val PREFETCH_TTL_MS = 5L * 60L * 1000L
    }
}
