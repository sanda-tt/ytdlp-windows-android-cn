package cn.sandatt.ytdlpandroid.ui

import android.app.Application
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cn.sandatt.ytdlpandroid.YtdApplication
import cn.sandatt.ytdlpandroid.data.DownloadState
import cn.sandatt.ytdlpandroid.data.DownloadTaskEntity
import cn.sandatt.ytdlpandroid.download.DownloadForegroundService
import cn.sandatt.ytdlpandroid.engine.FormatPlanner
import cn.sandatt.ytdlpandroid.engine.UrlInput
import cn.sandatt.ytdlpandroid.storage.MediaStorePublisher
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.util.UUID

data class DownloadUiState(
    val linkText: String = "",
    val isStartingDownload: Boolean = false,
    val runningTask: DownloadTaskEntity? = null,
    val recentTasks: List<DownloadTaskEntity> = emptyList(),
    val feedback: String? = null,
)

class DownloadViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as YtdApplication
    private val repository = app.repository
    private val engine = app.engine
    private val publisher = MediaStorePublisher(application)
    private val _uiState = MutableStateFlow(DownloadUiState())
    val uiState: StateFlow<DownloadUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.observeRunning().collect { task ->
                _uiState.update { it.copy(runningTask = task) }
            }
        }
        viewModelScope.launch {
            repository.observeRecent().collect { tasks ->
                _uiState.update { it.copy(recentTasks = tasks) }
            }
        }
        viewModelScope.launch {
            runCatching { engine.prepare() }
                .onFailure { _uiState.update { state -> state.copy(feedback = "下载引擎准备失败，请重新安装应用后重试。") } }
        }
    }

    fun setLink(value: String) {
        _uiState.update { it.copy(linkText = value, feedback = null) }
    }

    /** Called only after MainActivity has dealt with Android runtime permissions. */
    fun startDownload(context: Context) {
        val state = _uiState.value
        if (state.isStartingDownload) {
            _uiState.update { it.copy(feedback = "正在加入下载队列，请稍候。") }
            return
        }
        val sourceUrl = UrlInput.extract(state.linkText) ?: run {
            _uiState.update { it.copy(feedback = "请输入或粘贴有效的 http/https 视频链接。") }
            return
        }
        createAndStart(context, sourceUrl)
    }

    private fun createAndStart(context: Context, sourceUrl: String) {
        _uiState.update { it.copy(isStartingDownload = true) }
        viewModelScope.launch {
            val taskId = UUID.randomUUID().toString()
            val stagingRoot = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
            val staging = File(stagingRoot, "staging/$taskId").apply { mkdirs() }
            try {
                val now = System.currentTimeMillis()
                val defaultPlan = FormatPlanner.defaultVideoPlan()
                repository.save(
                    DownloadTaskEntity(
                        id = taskId,
                        sourceUrl = sourceUrl,
                        title = "等待解析视频",
                        thumbnailUrl = null,
                        selectedLabel = defaultPlan.label,
                        formatSelector = defaultPlan.selector,
                        isAudio = defaultPlan.isAudio,
                        state = DownloadState.QUEUED.name,
                        progress = 0f,
                        downloadedBytes = 0,
                        totalBytes = defaultPlan.expectedBytes,
                        speedBytesPerSecond = 0,
                        etaSeconds = -1,
                        statusText = "等待开始",
                        stagingPath = staging.absolutePath,
                        outputUri = null,
                        outputDisplayName = null,
                        errorMessage = null,
                        prefetchInfoPath = null,
                        prefetchedAt = null,
                        createdAt = now,
                        updatedAt = now,
                    ),
                )
                ContextCompat.startForegroundService(
                    context,
                    android.content.Intent(context, DownloadForegroundService::class.java)
                        .setAction(DownloadForegroundService.ACTION_START)
                        .putExtra(DownloadForegroundService.EXTRA_TASK_ID, taskId),
                )
                _uiState.update { it.copy(linkText = sourceUrl, isStartingDownload = false, feedback = "已加入下载队列。") }
            } catch (error: Exception) {
                staging.deleteRecursively()
                runCatching {
                    repository.updateState(taskId, DownloadState.FAILED, "无法启动下载", "系统拒绝启动下载服务，请重新打开应用后重试。")
                }
                app.logger.error("无法创建或启动下载任务", error)
                _uiState.update {
                    it.copy(isStartingDownload = false, feedback = "无法启动下载服务，请重新打开应用后重试。")
                }
            }
        }
    }

    fun cancelDownload() {
        val taskId = _uiState.value.runningTask?.id ?: return
        cancelTask(taskId)
    }

    /** Resumes queued work when the app is brought back to the foreground after a process stop. */
    fun resumeQueuedDownloads(context: Context) {
        viewModelScope.launch {
            repository.getNextPending()?.let { task ->
                runCatching {
                    ContextCompat.startForegroundService(
                        context,
                        android.content.Intent(context, DownloadForegroundService::class.java)
                            .setAction(DownloadForegroundService.ACTION_START)
                            .putExtra(DownloadForegroundService.EXTRA_TASK_ID, task.id),
                    )
                }.onFailure { error ->
                    app.logger.warn("无法恢复下载队列", error)
                }
            }
        }
    }

    private fun cancelTask(taskId: String) {
        ContextCompat.startForegroundService(
            getApplication(),
            android.content.Intent(getApplication(), DownloadForegroundService::class.java)
                .setAction(DownloadForegroundService.ACTION_CANCEL)
                .putExtra(DownloadForegroundService.EXTRA_TASK_ID, taskId),
        )
    }

    fun deleteTask(task: DownloadTaskEntity, deleteFile: Boolean) {
        viewModelScope.launch {
            if (task.state in setOf(
                    DownloadState.DOWNLOADING.name,
                    DownloadState.MERGING.name,
                    DownloadState.PUBLISHING.name,
                )
            ) {
                _uiState.update { it.copy(feedback = "正在下载的任务请先取消，再删除记录。") }
                return@launch
            }
            if (task.state in setOf(DownloadState.PREFETCHING.name, DownloadState.READY.name)) {
                cancelTask(task.id)
                _uiState.update { it.copy(feedback = "正在取消并清理预解析任务，请稍后删除记录。") }
                return@launch
            }
            runCatching {
                if (deleteFile) publisher.deleteLocalFiles(task)
                repository.delete(task.id)
            }.onSuccess {
                _uiState.update {
                    it.copy(feedback = if (deleteFile) "已删除下载记录和本地文件。" else "已删除下载记录。")
                }
            }.onFailure { error ->
                _uiState.update { it.copy(feedback = error.message ?: "删除失败，请稍后重试。") }
            }
        }
    }

    fun clearFeedback() {
        _uiState.update { it.copy(feedback = null) }
    }

    fun reportNotice(message: String) {
        _uiState.update { it.copy(feedback = message) }
    }
}
