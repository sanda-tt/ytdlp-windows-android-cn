package cn.sandatt.ytdlpandroid.data

import kotlinx.coroutines.flow.Flow
import cn.sandatt.ytdlpandroid.engine.ParsedVideo
import cn.sandatt.ytdlpandroid.engine.QualityPlan

class TaskRepository(private val dao: DownloadTaskDao) {
    fun observeRunning(): Flow<DownloadTaskEntity?> = dao.observeRunning()

    fun observeRecent(): Flow<List<DownloadTaskEntity>> = dao.observeRecent()

    suspend fun get(id: String): DownloadTaskEntity? = dao.get(id)

    suspend fun getNextQueued(): DownloadTaskEntity? = dao.getNextQueued()

    suspend fun getNextPending(): DownloadTaskEntity? = dao.getNextPending()

    suspend fun claimForPrefetch(id: String): Boolean = dao.claimForPrefetch(id, System.currentTimeMillis()) > 0

    suspend fun claimForDownload(id: String): Boolean = dao.claimForDownload(id, System.currentTimeMillis()) > 0

    suspend fun updatePreparedTask(id: String, video: ParsedVideo, plan: QualityPlan) =
        dao.updatePreparedTask(
            id = id,
            title = video.title,
            thumbnailUrl = video.thumbnailUrl,
            selectedLabel = plan.label,
            formatSelector = plan.selector,
            isAudio = plan.isAudio,
            totalBytes = plan.expectedBytes,
            updatedAt = System.currentTimeMillis(),
        )

    suspend fun markPrefetched(id: String, video: ParsedVideo, plan: QualityPlan, infoPath: String, prefetchedAt: Long) =
        dao.markPrefetched(
            id = id,
            title = video.title,
            thumbnailUrl = video.thumbnailUrl,
            selectedLabel = plan.label,
            formatSelector = plan.selector,
            isAudio = plan.isAudio,
            totalBytes = plan.expectedBytes,
            infoPath = infoPath,
            prefetchedAt = prefetchedAt,
            updatedAt = System.currentTimeMillis(),
        )

    suspend fun markPrefetchFallback(id: String) = dao.markPrefetchFallback(id, System.currentTimeMillis())

    suspend fun save(task: DownloadTaskEntity) = dao.upsert(task)

    suspend fun markInterruptedTasks(): Int = dao.markInterruptedTasks(System.currentTimeMillis())

    suspend fun resetInterruptedPrefetches(): Int = dao.resetInterruptedPrefetches(System.currentTimeMillis())

    suspend fun updateState(
        id: String,
        state: DownloadState,
        status: String,
        error: String? = null,
    ) = dao.updateState(id, state.name, status, error, System.currentTimeMillis())

    suspend fun updateProgress(
        id: String,
        state: DownloadState,
        progress: Float,
        downloadedBytes: Long,
        totalBytes: Long,
        speedBytesPerSecond: Long,
        etaSeconds: Long,
        status: String,
    ) = dao.updateProgress(
        id = id,
        state = state.name,
        progress = progress.coerceIn(0f, 100f),
        downloadedBytes = downloadedBytes.coerceAtLeast(0),
        totalBytes = totalBytes.coerceAtLeast(0),
        speedBytesPerSecond = speedBytesPerSecond.coerceAtLeast(0),
        etaSeconds = etaSeconds,
        statusText = status,
        updatedAt = System.currentTimeMillis(),
    )

    suspend fun markCompleted(id: String, outputUri: String, outputDisplayName: String) =
        dao.markCompleted(id, outputUri, outputDisplayName, System.currentTimeMillis())

    suspend fun delete(id: String) = dao.delete(id)
}
