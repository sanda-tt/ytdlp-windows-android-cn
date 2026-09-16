package cn.sandatt.ytdlpandroid.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Persistent state is deliberately small: a task can survive a process restart and the UI and
 * foreground service both read the same source of truth.
 */
@Entity(
    tableName = "download_tasks",
    indices = [Index(value = ["createdAt"]), Index(value = ["state"])]
)
data class DownloadTaskEntity(
    @PrimaryKey val id: String,
    val sourceUrl: String,
    val title: String,
    val thumbnailUrl: String?,
    val selectedLabel: String,
    val formatSelector: String,
    val isAudio: Boolean,
    val state: String,
    val progress: Float,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val speedBytesPerSecond: Long,
    val etaSeconds: Long,
    val statusText: String,
    val stagingPath: String?,
    val outputUri: String?,
    val outputDisplayName: String?,
    val errorMessage: String?,
    /** App-private yt-dlp infojson produced by the one-item look-ahead worker. */
    val prefetchInfoPath: String?,
    /** Wall-clock time at which [prefetchInfoPath] was written. */
    val prefetchedAt: Long?,
    val createdAt: Long,
    val updatedAt: Long,
)

enum class DownloadState {
    QUEUED,
    PREFETCHING,
    READY,
    DOWNLOADING,
    MERGING,
    PUBLISHING,
    COMPLETED,
    FAILED,
    CANCELED,
}

fun DownloadTaskEntity.isRunning(): Boolean = state in setOf(
    DownloadState.QUEUED.name,
    DownloadState.PREFETCHING.name,
    DownloadState.READY.name,
    DownloadState.DOWNLOADING.name,
    DownloadState.MERGING.name,
    DownloadState.PUBLISHING.name,
)
