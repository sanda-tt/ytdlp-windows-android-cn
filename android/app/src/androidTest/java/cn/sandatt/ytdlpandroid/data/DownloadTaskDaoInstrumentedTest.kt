package cn.sandatt.ytdlpandroid.data

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DownloadTaskDaoInstrumentedTest {
    private lateinit var database: AppDatabase
    private lateinit var dao: DownloadTaskDao

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = database.downloadTaskDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun progressUpdateCannotOverwriteCompletedTask() = runBlocking {
        dao.upsert(task())
        dao.markCompleted("task", "content://downloads/task", "video.mp4", 2L)

        dao.updateProgress(
            id = "task",
            state = DownloadState.DOWNLOADING.name,
            progress = 82f,
            downloadedBytes = 82,
            totalBytes = 100,
            speedBytesPerSecond = 10,
            etaSeconds = 2,
            statusText = "正在下载",
            updatedAt = 3L,
        )

        val saved = requireNotNull(dao.get("task"))
        assertEquals(DownloadState.COMPLETED.name, saved.state)
        assertEquals(100f, saved.progress)
        assertEquals("已保存到下载目录", saved.statusText)
    }

    @Test
    fun queuedTasksAreClaimedOldestFirstAndCanBeRemoved() = runBlocking {
        dao.upsert(task("new", DownloadState.QUEUED.name, 20L))
        dao.upsert(task("old", DownloadState.QUEUED.name, 10L))

        assertEquals("old", requireNotNull(dao.getNextQueued()).id)
        assertEquals(1, dao.claimForDownload("old", 30L))
        assertEquals("new", requireNotNull(dao.getNextQueued()).id)

        dao.delete("new")
        assertNull(dao.get("new"))
        assertNotNull(dao.get("old"))
    }

    @Test
    fun prefetchedTaskIsReadyAndCanBeClaimedForDownload() = runBlocking {
        dao.upsert(task("task", DownloadState.QUEUED.name))

        assertEquals(1, dao.claimForPrefetch("task", 2L))
        assertEquals(DownloadState.PREFETCHING.name, requireNotNull(dao.get("task")).state)
        assertEquals(
            1,
            dao.markPrefetched(
                id = "task",
                title = "已预解析视频",
                thumbnailUrl = null,
                selectedLabel = "最佳画质",
                formatSelector = "best",
                isAudio = false,
                totalBytes = 100,
                infoPath = "/private/task.info.json",
                prefetchedAt = 3L,
                updatedAt = 3L,
            ),
        )

        val ready = requireNotNull(dao.getNextPending())
        assertEquals(DownloadState.READY.name, ready.state)
        assertEquals("/private/task.info.json", ready.prefetchInfoPath)
        assertEquals(1, dao.claimForDownload("task", 4L))
        assertEquals(DownloadState.DOWNLOADING.name, requireNotNull(dao.get("task")).state)
    }

    @Test
    fun interruptedPrefetchReturnsToQueuedState() = runBlocking {
        dao.upsert(task("prefetch", DownloadState.QUEUED.name))
        assertEquals(1, dao.claimForPrefetch("prefetch", 2L))

        assertEquals(1, dao.resetInterruptedPrefetches(3L))
        val restored = requireNotNull(dao.get("prefetch"))
        assertEquals(DownloadState.QUEUED.name, restored.state)
        assertNull(restored.prefetchInfoPath)
        assertNull(restored.prefetchedAt)
    }

    @Test
    fun migratesVersionOneDatabaseWithoutLosingQueueSchema() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "downloads-migration-${System.nanoTime()}.db"
        context.deleteDatabase(databaseName)
        val legacy = SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(databaseName), null)
        try {
            legacy.execSQL(
                """CREATE TABLE download_tasks (
                    id TEXT NOT NULL,
                    sourceUrl TEXT NOT NULL,
                    title TEXT NOT NULL,
                    thumbnailUrl TEXT,
                    selectedLabel TEXT NOT NULL,
                    formatSelector TEXT NOT NULL,
                    isAudio INTEGER NOT NULL,
                    state TEXT NOT NULL,
                    progress REAL NOT NULL,
                    downloadedBytes INTEGER NOT NULL,
                    totalBytes INTEGER NOT NULL,
                    speedBytesPerSecond INTEGER NOT NULL,
                    etaSeconds INTEGER NOT NULL,
                    statusText TEXT NOT NULL,
                    stagingPath TEXT,
                    outputUri TEXT,
                    outputDisplayName TEXT,
                    errorMessage TEXT,
                    createdAt INTEGER NOT NULL,
                    updatedAt INTEGER NOT NULL,
                    PRIMARY KEY(id)
                )""".trimIndent(),
            )
            legacy.execSQL("CREATE INDEX index_download_tasks_createdAt ON download_tasks(createdAt)")
            legacy.execSQL("CREATE INDEX index_download_tasks_state ON download_tasks(state)")
            legacy.version = 1
        } finally {
            legacy.close()
        }

        val migrated = Room.databaseBuilder(context, AppDatabase::class.java, databaseName)
            .addMigrations(AppDatabase.MIGRATION_1_2)
            .allowMainThreadQueries()
            .build()
        try {
            val names = mutableSetOf<String>()
            migrated.openHelper.writableDatabase.query("PRAGMA table_info(download_tasks)").use { cursor ->
                val nameIndex = cursor.getColumnIndexOrThrow("name")
                while (cursor.moveToNext()) names += cursor.getString(nameIndex)
            }
            assertTrue("migration must add private prefetch metadata", "prefetchInfoPath" in names)
            assertTrue("migration must add prefetch timestamp", "prefetchedAt" in names)
        } finally {
            migrated.close()
            context.deleteDatabase(databaseName)
        }
    }

    private fun task(
        id: String = "task",
        state: String = DownloadState.DOWNLOADING.name,
        createdAt: Long = 1L,
    ) = DownloadTaskEntity(
        id = id,
        sourceUrl = "https://example.com/video.mp4",
        title = "测试视频",
        thumbnailUrl = null,
        selectedLabel = "最佳画质",
        formatSelector = "best",
        isAudio = false,
        state = state,
        progress = 50f,
        downloadedBytes = 50,
        totalBytes = 100,
        speedBytesPerSecond = 10,
        etaSeconds = 5,
        statusText = "正在下载",
        stagingPath = null,
        outputUri = null,
        outputDisplayName = null,
        errorMessage = null,
        prefetchInfoPath = null,
        prefetchedAt = null,
        createdAt = createdAt,
        updatedAt = createdAt,
    )
}
