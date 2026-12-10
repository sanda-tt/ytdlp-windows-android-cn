package cn.sandatt.ytdlpandroid

import android.app.Application
import androidx.room.Room
import cn.sandatt.ytdlpandroid.data.AppDatabase
import cn.sandatt.ytdlpandroid.data.TaskRepository
import cn.sandatt.ytdlpandroid.engine.YtDlpEngine
import cn.sandatt.ytdlpandroid.util.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

class YtdApplication : Application() {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    lateinit var logger: AppLogger
        private set
    lateinit var repository: TaskRepository
        private set
    lateinit var engine: YtDlpEngine
        private set
    private lateinit var taskRecovery: Deferred<Unit>

    suspend fun awaitTaskRecovery() = taskRecovery.await()

    override fun onCreate() {
        super.onCreate()
        logger = AppLogger(this)
        val database = Room.databaseBuilder(this, AppDatabase::class.java, "downloads.db")
            .addMigrations(AppDatabase.MIGRATION_1_2)
            .build()
        repository = TaskRepository(database.downloadTaskDao())
        engine = YtDlpEngine(this, logger)
        taskRecovery = applicationScope.async {
            val interrupted = repository.markInterruptedTasks()
            val prefetchInterrupted = repository.resetInterruptedPrefetches()
            if (interrupted > 0) logger.warn("已标记 $interrupted 个被中断的下载任务")
            if (prefetchInterrupted > 0) logger.warn("已重置 $prefetchInterrupted 个被中断的预解析任务")
        }
        logger.info("应用已启动")
    }
}
