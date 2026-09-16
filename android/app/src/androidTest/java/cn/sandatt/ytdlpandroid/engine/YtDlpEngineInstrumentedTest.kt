package cn.sandatt.ytdlpandroid.engine

import android.system.Os
import android.system.OsConstants
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.sandatt.ytdlpandroid.YtdApplication
import cn.sandatt.ytdlpandroid.storage.MediaStorePublisher
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import java.util.Collections
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class YtDlpEngineInstrumentedTest {
    @Test
    fun arm64RuntimeProvidesBrowserImpersonation() = runBlocking {
        assumeTrue(android.os.Build.SUPPORTED_ABIS.first() == "arm64-v8a")
        val application = InstrumentationRegistry.getInstrumentation()
            .targetContext.applicationContext as YtdApplication
        application.engine.prepare()
        val result = YoutubeDL.getInstance().execute(
            YoutubeDLRequest(emptyList<String>()).addOption("--list-impersonate-targets"),
        )
        assertTrue("Chrome must be usable, not merely listed as unavailable", result.out.lineSequence().any {
            it.trimStart().startsWith("Chrome", ignoreCase = true) &&
                it.contains("curl_cffi") && !it.contains("unavailable", ignoreCase = true)
        })
    }

    @Test
    fun parsesParityUrlWhenProvided() = runBlocking {
        val sourceUrl = InstrumentationRegistry.getArguments().getString("parityUrl")
        assumeTrue("A Windows-parity URL was not provided", !sourceUrl.isNullOrBlank())
        val application = InstrumentationRegistry.getInstrumentation()
            .targetContext.applicationContext as YtdApplication

        val parsed = withTimeout(90_000) { application.engine.parse(requireNotNull(sourceUrl)) }

        assertTrue("a successfully parsed page must expose at least one quality option", parsed.options.isNotEmpty())
    }

    @Test
    fun downloadsParityUrlWhenProvided() = runBlocking {
        val sourceUrl = InstrumentationRegistry.getArguments().getString("parityDownloadUrl")
        assumeTrue("A Windows-parity download URL was not provided", !sourceUrl.isNullOrBlank())
        val url = requireNotNull(sourceUrl)
        val application = InstrumentationRegistry.getInstrumentation()
            .targetContext.applicationContext as YtdApplication
        val staging = File(application.cacheDir, "parity-download-${System.nanoTime()}")
        var publishedUri: android.net.Uri? = null

        try {
            val parsed = withTimeout(90_000) { application.engine.parse(url) }
            val plan = parsed.options.first { it.id == "best" }
            val staged = withTimeout(180_000) {
                application.engine.download(
                    taskId = "parity-${System.nanoTime()}",
                    sourceUrl = url,
                    formatSelector = plan.selector,
                    isAudio = plan.isAudio,
                    stagingDirectory = staging,
                    prefetchInfoPath = null,
                    onProgress = {},
                )
            }
            assertTrue("downloaded media must be non-empty", File(staged.filePath).length() > 0)
            val published = MediaStorePublisher(application).publish(staged, "站点兼容测试", isAudio = plan.isAudio)
            publishedUri = published.uri
            application.contentResolver.openFileDescriptor(published.uri, "r")!!.use { descriptor ->
                assertTrue("published media must be non-empty", descriptor.statSize > 0)
            }
        } finally {
            publishedUri?.let { application.contentResolver.delete(it, null, null) }
            staging.deleteRecursively()
        }
    }

    @Test
    fun recordsRawFormatFieldsForDirectMp4() = runBlocking {
        val application = InstrumentationRegistry.getInstrumentation()
            .targetContext.applicationContext as YtdApplication
        application.engine.prepare()

        val info = withTimeout(90_000) {
            YoutubeDL.getInstance().getInfo(YoutubeDLRequest(TEST_DOWNLOAD_URL))
        }

        val format = info.formats.orEmpty().firstOrNull()
        assertTrue("GenericIE must expose the direct MP4 format", format != null)
        val sourceFormat = SourceFormat.from(requireNotNull(format))
        assertTrue("a codec-less direct MP4 must still be selectable as video", sourceFormat.hasVideo)
        assertTrue("a codec-less direct MP4 must allow audio extraction", sourceFormat.hasAudio)
    }

    @Test
    fun parsesPublicHlsWithBundledEngine() = runBlocking {
        val application = InstrumentationRegistry.getInstrumentation()
            .targetContext.applicationContext as YtdApplication

        val parsed = withTimeout(90_000) {
            application.engine.parse(TEST_MEDIA_URL)
        }

        assertEquals(TEST_MEDIA_URL, parsed.sourceUrl)
        assertTrue("yt-dlp should expose at least one user-selectable format", parsed.options.isNotEmpty())
        assertTrue(parsed.options.any { it.id == "best" })
    }

    @Test
    fun fallsBackFromInvalidPrefetchedInfoAndPublishesPublicMp4() = runBlocking {
        val application = InstrumentationRegistry.getInstrumentation()
            .targetContext.applicationContext as YtdApplication
        val staging = File(application.cacheDir, "instrumented-download-${System.nanoTime()}")
        var publishedUri: android.net.Uri? = null

        try {
            val parsed = withTimeout(90_000) { application.engine.parse(TEST_DOWNLOAD_URL) }
            val plan = parsed.options.first { it.id == "best" }
            val invalidInfo = File(staging, "invalid.info.json").apply {
                parentFile?.mkdirs()
                writeText("{}")
            }
            val staged = withTimeout(120_000) {
                application.engine.download(
                    taskId = "instrumented-${System.nanoTime()}",
                    sourceUrl = TEST_DOWNLOAD_URL,
                    formatSelector = plan.selector,
                    isAudio = plan.isAudio,
                    stagingDirectory = staging,
                    prefetchInfoPath = invalidInfo.absolutePath,
                    onProgress = {},
                )
            }

            val published = MediaStorePublisher(application).publish(staged, "Android 集成测试", isAudio = false)
            publishedUri = published.uri
            application.contentResolver.openFileDescriptor(published.uri, "r")!!.use { descriptor ->
                assertTrue("published media must be non-empty", descriptor.statSize > 0)
            }
            application.contentResolver.query(
                published.uri,
                arrayOf(android.provider.MediaStore.MediaColumns.RELATIVE_PATH),
                null,
                null,
                null,
            )!!.use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(
                    "Download/${MediaStorePublisher.OUTPUT_FOLDER}/",
                    cursor.getString(0),
                )
            }
        } finally {
            publishedUri?.let { application.contentResolver.delete(it, null, null) }
            staging.deleteRecursively()
        }
    }

    @Test
    fun downloadsUsingFreshPrefetchedInfoJson() = runBlocking {
        val application = InstrumentationRegistry.getInstrumentation()
            .targetContext.applicationContext as YtdApplication
        val staging = File(application.cacheDir, "prefetch-download-${System.nanoTime()}")
        val taskId = "prefetch-${System.nanoTime()}"

        try {
            val prefetched = withTimeout(90_000) {
                application.engine.prefetch(taskId, TEST_DOWNLOAD_URL, staging)
            }
            assertTrue("prefetch must write an app-private infojson", File(prefetched.infoPath).isFile)

            val staged = withTimeout(120_000) {
                application.engine.download(
                    taskId = taskId,
                    sourceUrl = TEST_DOWNLOAD_URL,
                    formatSelector = prefetched.plan.selector,
                    isAudio = prefetched.plan.isAudio,
                    stagingDirectory = staging,
                    prefetchInfoPath = prefetched.infoPath,
                    onProgress = {},
                )
            }
            assertTrue("infojson-backed download must produce media", File(staged.filePath).length() > 0)
        } finally {
            staging.deleteRecursively()
        }
    }

    @Test
    fun downloadsHlsWithFfmpegAndPublishesWhenNativePageSizeIsSupported() = runBlocking {
        assumeTrue(
            "bundled FFmpeg currently requires 4 KB native pages",
            Os.sysconf(OsConstants._SC_PAGESIZE) <= 4_096,
        )
        val application = InstrumentationRegistry.getInstrumentation()
            .targetContext.applicationContext as YtdApplication
        val staging = File(application.cacheDir, "instrumented-hls-${System.nanoTime()}")
        var publishedUri: android.net.Uri? = null

        try {
            val hlsUrl = InstrumentationRegistry.getArguments().getString("hlsUrl") ?: TEST_MEDIA_URL
            val parsed = withTimeout(90_000) { application.engine.parse(hlsUrl) }
            val plan = parsed.options.first { it.id == "best" }
            val staged = withTimeout(180_000) {
                application.engine.download(
                    taskId = "hls-${System.nanoTime()}",
                    sourceUrl = hlsUrl,
                    formatSelector = plan.selector,
                    isAudio = plan.isAudio,
                    stagingDirectory = staging,
                    prefetchInfoPath = null,
                    onProgress = {},
                )
            }

            assertTrue("HLS output must be non-empty", File(staged.filePath).length() > 0)
            assertEquals("video/mp4", staged.mimeType)
            val published = MediaStorePublisher(application).publish(staged, "HLS FFmpeg 集成测试", isAudio = false)
            publishedUri = published.uri
            application.contentResolver.openFileDescriptor(published.uri, "r")!!.use { descriptor ->
                assertTrue("published HLS media must be non-empty", descriptor.statSize > 0)
            }
        } finally {
            publishedUri?.let { application.contentResolver.delete(it, null, null) }
            staging.deleteRecursively()
        }
    }

    @Test
    fun mergesSeparateDashStreamsWithFfmpegWhenFixtureIsProvided() = runBlocking {
        assumeTrue(
            "bundled FFmpeg currently requires 4 KB native pages",
            Os.sysconf(OsConstants._SC_PAGESIZE) <= 4_096,
        )
        val dashUrl = InstrumentationRegistry.getArguments().getString("dashUrl")
        assumeTrue("DASH merge fixture URL was not provided", !dashUrl.isNullOrBlank())
        val fixtureUrl = requireNotNull(dashUrl)
        val application = InstrumentationRegistry.getInstrumentation()
            .targetContext.applicationContext as YtdApplication
        val staging = File(application.cacheDir, "instrumented-dash-${System.nanoTime()}")
        val phases = Collections.synchronizedList(mutableListOf<DownloadPhase>())
        var publishedUri: android.net.Uri? = null

        try {
            val parsed = withTimeout(90_000) { application.engine.parse(fixtureUrl) }
            val plan = parsed.options.first { it.id == "best" }
            val staged = withTimeout(90_000) {
                application.engine.download(
                    taskId = "dash-${System.nanoTime()}",
                    sourceUrl = fixtureUrl,
                    formatSelector = plan.selector,
                    isAudio = plan.isAudio,
                    stagingDirectory = staging,
                    prefetchInfoPath = null,
                    onProgress = { progress -> phases += progress.phase },
                )
            }

            assertTrue("DASH output must be non-empty", File(staged.filePath).length() > 0)
            assertEquals("video/mp4", staged.mimeType)
            assertTrue("separate DASH streams must enter FFmpeg merge phase", DownloadPhase.MERGING in phases)
            val published = MediaStorePublisher(application).publish(staged, "DASH FFmpeg 合并测试", isAudio = false)
            publishedUri = published.uri
            application.contentResolver.openFileDescriptor(published.uri, "r")!!.use { descriptor ->
                assertTrue("published merged DASH media must be non-empty", descriptor.statSize > 0)
            }
        } finally {
            publishedUri?.let { application.contentResolver.delete(it, null, null) }
            staging.deleteRecursively()
        }
    }

    private companion object {
        const val TEST_MEDIA_URL = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8"
        const val TEST_DOWNLOAD_URL = "https://test-videos.co.uk/vids/bigbuckbunny/mp4/h264/720/Big_Buck_Bunny_720_10s_1MB.mp4"
    }
}
