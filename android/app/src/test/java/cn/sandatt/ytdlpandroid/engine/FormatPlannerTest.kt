package cn.sandatt.ytdlpandroid.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class FormatPlannerTest {
    @Test
    fun watermarkNoticeKeepsDownloadPlansAndPersistsInQualityLabel() {
        val parsed = FormatPlanner.create(
            sourceUrl = "https://example.com/video", id = "video", title = "视频",
            thumbnailUrl = null, durationSeconds = 1, uploader = null,
            formats = listOf(SourceFormat("mp4", "mp4", null, null, 0, 0, 1, 0, null)),
        )
        val warned = parsed.withWatermarkNotice("仅找到带平台水印的视频源，已继续下载。")
        assertEquals(parsed.options.map { it.selector }, warned.options.map { it.selector })
        assertTrue(warned.options.first { it.id == "best" }.label.contains("带水印源"))
        assertEquals(parsed.options.first { it.isAudio }, warned.options.first { it.isAudio })
        assertEquals(parsed, parsed.withWatermarkNotice(null))
    }

    @Test
    fun createsBest1080p720pAndAudioPlansFromSeparateStreams() {
        val parsed = FormatPlanner.create(
            sourceUrl = "https://example.com/watch/1",
            id = "one",
            title = "测试视频",
            thumbnailUrl = null,
            durationSeconds = 42,
            uploader = null,
            formats = listOf(
                SourceFormat("137", "mp4", "avc1", "none", 1920, 1080, 100, 0, null),
                SourceFormat("136", "mp4", "avc1", "none", 1280, 720, 80, 0, null),
                SourceFormat("140", "m4a", "none", "mp4a", 0, 0, 20, 0, null),
            ),
        )

        assertEquals(listOf("best", "1080p", "720p", "audio"), parsed.options.map { it.id })
        assertEquals(listOf("1080P", "720P"), parsed.availableResolutions)
        assertEquals("best", parsed.options.first().id)
        assertEquals(120, parsed.options.first { it.id == "best" }.expectedBytes)
        assertTrue(parsed.options.first { it.id == "1080p" }.selector.contains("height<=1080"))
    }

    @Test
    fun keepsCodecLessDirectMp4Selectable() {
        val parsed = FormatPlanner.create(
            sourceUrl = "https://example.com/media.mp4",
            id = "media",
            title = "直链视频",
            thumbnailUrl = null,
            durationSeconds = 0,
            uploader = null,
            formats = listOf(
                SourceFormat("mp4", "mp4", null, null, 0, 0, 0, 0, null),
            ),
        )

        assertEquals(listOf("best", "audio"), parsed.options.map { it.id })
        assertEquals("自动选择最佳可用视频", parsed.options.first().detail)
    }

    @Test
    fun extractsOnlyValidHttpLinksFromPastedText() {
        assertEquals(
            "https://example.com/watch?id=1",
            UrlInput.extract("复制的链接： https://example.com/watch?id=1。"),
        )
        assertEquals(null, UrlInput.extract("file:///sdcard/video.mp4"))
        assertNotNull(UrlInput.extract("https://example.com/media.mp4"))
    }

    @Test
    fun extractsDouyinLinkFromCompleteShareText() {
        assertEquals(
            "https://v.douyin.com/abc123/",
            UrlInput.extract("7.26 复制打开抖音，看看【作者的作品】\nhttps://v.douyin.com/abc123/。复制此链接打开抖音"),
        )
        assertEquals(
            "https://www.douyin.com/user/abc?foo=1&modal_id=7704466212453371235",
            UrlInput.extract("【https://www.douyin.com/user/abc?foo=1&modal_id=7704466212453371235】"),
        )
    }
}
