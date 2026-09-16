package cn.sandatt.ytdlpandroid.download

import android.content.Intent
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.sandatt.ytdlpandroid.YtdApplication
import cn.sandatt.ytdlpandroid.data.DownloadState
import cn.sandatt.ytdlpandroid.data.DownloadTaskEntity
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DownloadForegroundServiceInstrumentedTest {
    @Test
    fun foregroundServiceDownloadsPublishesAndCompletesTask() = runBlocking {
        val application = InstrumentationRegistry.getInstrumentation()
            .targetContext.applicationContext as YtdApplication
        val taskId = "service-${System.nanoTime()}"
        var outputUri: Uri? = null

        try {
            application.repository.save(
                DownloadTaskEntity(
                    id = taskId,
                    sourceUrl = TEST_DOWNLOAD_URL,
                    title = "前台服务下载测试",
                    thumbnailUrl = null,
                    selectedLabel = "最佳画质",
                    formatSelector = "best",
                    isAudio = false,
                    state = DownloadState.QUEUED.name,
                    progress = 0f,
                    downloadedBytes = 0,
                    totalBytes = 1_000_000,
                    speedBytesPerSecond = 0,
                    etaSeconds = -1,
                    statusText = "等待下载",
                    stagingPath = null,
                    outputUri = null,
                    outputDisplayName = null,
                    errorMessage = null,
                    prefetchInfoPath = null,
                    prefetchedAt = null,
                    createdAt = System.currentTimeMillis(),
                    updatedAt = System.currentTimeMillis(),
                ),
            )
            val start = Intent(application, DownloadForegroundService::class.java)
                .setAction(DownloadForegroundService.ACTION_START)
                .putExtra(DownloadForegroundService.EXTRA_TASK_ID, taskId)
            ContextCompat.startForegroundService(application, start)

            val completed = withTimeout<DownloadTaskEntity>(120_000) {
                while (true) {
                    val task = requireNotNull(application.repository.get(taskId))
                    when (task.state) {
                        DownloadState.COMPLETED.name -> return@withTimeout task
                        DownloadState.FAILED.name,
                        DownloadState.CANCELED.name -> error("service task ended unexpectedly: ${task.state} ${task.errorMessage}")
                    }
                    delay(250)
                }
                error("unreachable")
            }

            assertEquals(DownloadState.COMPLETED.name, completed.state)
            outputUri = Uri.parse(completed.outputUri)
            assertNotNull(completed.outputDisplayName)
            application.contentResolver.openFileDescriptor(requireNotNull(outputUri), "r")!!.use { descriptor ->
                assertTrue("foreground-service output must be non-empty", descriptor.statSize > 0)
            }
        } finally {
            application.startService(
                Intent(application, DownloadForegroundService::class.java)
                    .setAction(DownloadForegroundService.ACTION_CANCEL)
                    .putExtra(DownloadForegroundService.EXTRA_TASK_ID, taskId),
            )
            outputUri?.let { application.contentResolver.delete(it, null, null) }
        }
    }

    private companion object {
        const val TEST_DOWNLOAD_URL = "https://test-videos.co.uk/vids/bigbuckbunny/mp4/h264/720/Big_Buck_Bunny_720_10s_1MB.mp4"
    }
}
