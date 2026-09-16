package cn.sandatt.ytdlpandroid.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadTaskDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(task: DownloadTaskEntity)

    @Query("SELECT * FROM download_tasks WHERE id = :id LIMIT 1")
    suspend fun get(id: String): DownloadTaskEntity?

    @Query("SELECT * FROM download_tasks WHERE state IN ('DOWNLOADING', 'MERGING', 'PUBLISHING') ORDER BY updatedAt DESC LIMIT 1")
    fun observeRunning(): Flow<DownloadTaskEntity?>

    @Query("SELECT * FROM download_tasks WHERE state = 'QUEUED' ORDER BY createdAt ASC LIMIT 1")
    suspend fun getNextQueued(): DownloadTaskEntity?

    @Query("SELECT * FROM download_tasks WHERE state IN ('QUEUED', 'PREFETCHING', 'READY') ORDER BY createdAt ASC LIMIT 1")
    suspend fun getNextPending(): DownloadTaskEntity?

    @Query("UPDATE download_tasks SET state = 'PREFETCHING', statusText = '正在预解析下一任务', updatedAt = :updatedAt WHERE id = :id AND state = 'QUEUED'")
    suspend fun claimForPrefetch(id: String, updatedAt: Long): Int

    @Query("UPDATE download_tasks SET state = 'DOWNLOADING', statusText = '正在准备下载', updatedAt = :updatedAt WHERE id = :id AND state IN ('QUEUED', 'READY')")
    suspend fun claimForDownload(id: String, updatedAt: Long): Int

    @Query("""
        UPDATE download_tasks
        SET title = :title,
            thumbnailUrl = :thumbnailUrl,
            selectedLabel = :selectedLabel,
            formatSelector = :formatSelector,
            isAudio = :isAudio,
            totalBytes = :totalBytes,
            statusText = '正在下载',
            updatedAt = :updatedAt
        WHERE id = :id
          AND state IN ('DOWNLOADING', 'PREFETCHING')
    """)
    suspend fun updatePreparedTask(
        id: String,
        title: String,
        thumbnailUrl: String?,
        selectedLabel: String,
        formatSelector: String,
        isAudio: Boolean,
        totalBytes: Long,
        updatedAt: Long,
    )

    @Query("""
        UPDATE download_tasks
        SET state = 'READY',
            title = :title,
            thumbnailUrl = :thumbnailUrl,
            selectedLabel = :selectedLabel,
            formatSelector = :formatSelector,
            isAudio = :isAudio,
            totalBytes = :totalBytes,
            statusText = '预解析完成，等待下载',
            errorMessage = NULL,
            prefetchInfoPath = :infoPath,
            prefetchedAt = :prefetchedAt,
            updatedAt = :updatedAt
        WHERE id = :id
          AND state = 'PREFETCHING'
    """)
    suspend fun markPrefetched(
        id: String,
        title: String,
        thumbnailUrl: String?,
        selectedLabel: String,
        formatSelector: String,
        isAudio: Boolean,
        totalBytes: Long,
        infoPath: String,
        prefetchedAt: Long,
        updatedAt: Long,
    ): Int

    @Query("""
        UPDATE download_tasks
        SET state = 'READY',
            statusText = '预解析未完成，下载时将重新解析',
            errorMessage = NULL,
            prefetchInfoPath = NULL,
            prefetchedAt = NULL,
            updatedAt = :updatedAt
        WHERE id = :id
          AND state = 'PREFETCHING'
    """)
    suspend fun markPrefetchFallback(id: String, updatedAt: Long): Int

    @Query("SELECT * FROM download_tasks ORDER BY createdAt DESC LIMIT :limit")
    fun observeRecent(limit: Int = 20): Flow<List<DownloadTaskEntity>>

    @Query("""
        UPDATE download_tasks
        SET state = 'FAILED',
            statusText = '下载被系统或应用中断',
            errorMessage = '下载没有在后台自动续传，请重新解析链接后再试。',
            updatedAt = :updatedAt
        WHERE state IN ('DOWNLOADING', 'MERGING', 'PUBLISHING')
    """)
    suspend fun markInterruptedTasks(updatedAt: Long): Int

    @Query("""
        UPDATE download_tasks
        SET state = 'QUEUED',
            statusText = '预解析被中断，等待重新预解析',
            prefetchInfoPath = NULL,
            prefetchedAt = NULL,
            updatedAt = :updatedAt
        WHERE state = 'PREFETCHING'
    """)
    suspend fun resetInterruptedPrefetches(updatedAt: Long): Int

    @Query("UPDATE download_tasks SET state = :state, statusText = :statusText, errorMessage = :errorMessage, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateState(
        id: String,
        state: String,
        statusText: String,
        errorMessage: String?,
        updatedAt: Long,
    )

    @Query("""
        UPDATE download_tasks
        SET state = :state,
            progress = :progress,
            downloadedBytes = :downloadedBytes,
            totalBytes = :totalBytes,
            speedBytesPerSecond = :speedBytesPerSecond,
            etaSeconds = :etaSeconds,
            statusText = :statusText,
            updatedAt = :updatedAt
        WHERE id = :id
          AND state IN ('QUEUED', 'DOWNLOADING', 'MERGING')
    """)
    suspend fun updateProgress(
        id: String,
        state: String,
        progress: Float,
        downloadedBytes: Long,
        totalBytes: Long,
        speedBytesPerSecond: Long,
        etaSeconds: Long,
        statusText: String,
        updatedAt: Long,
    )

    @Query("""
        UPDATE download_tasks
        SET state = 'COMPLETED',
            progress = 100,
            statusText = '已保存到下载目录',
            outputUri = :outputUri,
            outputDisplayName = :outputDisplayName,
            errorMessage = NULL,
            updatedAt = :updatedAt
        WHERE id = :id
    """)
    suspend fun markCompleted(id: String, outputUri: String, outputDisplayName: String, updatedAt: Long)

    @Query("DELETE FROM download_tasks WHERE id = :id")
    suspend fun delete(id: String)
}
