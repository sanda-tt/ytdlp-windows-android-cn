package cn.sandatt.ytdlpandroid.engine

/**
 * Keeps selection syntax in one place. yt-dlp chooses exact format ids at download time so
 * expiring direct media URLs are never persisted between parsing and downloading.
 */
object FormatPlanner {
    private const val BEST_VIDEO = "bestvideo[ext=mp4]+bestaudio[ext=m4a]/best[ext=mp4]/bestvideo+bestaudio/best"
    private const val BEST_AUDIO = "bestaudio[ext=m4a]/bestaudio"

    fun defaultVideoPlan() = QualityPlan(
        id = "best",
        label = "最佳画质",
        detail = "自动选择最佳可用视频",
        selector = BEST_VIDEO,
        isAudio = false,
        expectedBytes = 0,
        isStreaming = false,
    )

    fun bestVideoPlan(video: ParsedVideo): QualityPlan =
        video.options.firstOrNull { it.id == "best" }
            ?: throw EngineException("未发现可下载的视频格式。")

    fun create(
        sourceUrl: String,
        id: String,
        title: String,
        thumbnailUrl: String?,
        durationSeconds: Int,
        uploader: String?,
        formats: List<SourceFormat>,
    ): ParsedVideo {
        val videoFormats = formats.filter { it.hasVideo }
        val audioFormats = formats.filter { it.hasAudio }
        val maxHeight = videoFormats.maxOfOrNull { it.height } ?: 0
        val resolutions = videoFormats.mapNotNull { format ->
            format.height.takeIf { it > 0 }?.let { "${it}P" }
        }.distinct().sortedByDescending { it.removeSuffix("P").toIntOrNull() ?: 0 }
        val containers = formats.mapNotNull { it.ext?.uppercase() }.distinct().take(6)
        val plans = mutableListOf<QualityPlan>()

        if (videoFormats.isNotEmpty()) {
            plans += defaultVideoPlan().copy(
                detail = if (maxHeight > 0) "最高可达 ${maxHeight}P" else "自动选择最佳可用视频",
                expectedBytes = estimate(videoFormats, audioFormats, maxHeight),
                isStreaming = videoFormats.any { it.streaming },
            )
            if (maxHeight >= 1080) plans += videoPlan(1080, videoFormats, audioFormats)
            if (maxHeight >= 720) plans += videoPlan(720, videoFormats, audioFormats)
        }
        if (audioFormats.isNotEmpty()) {
            plans += QualityPlan(
                id = "audio",
                label = "仅音频",
                detail = "优先保存为 M4A",
                selector = BEST_AUDIO,
                isAudio = true,
                expectedBytes = audioFormats.maxOfOrNull { it.effectiveSize } ?: 0,
                isStreaming = audioFormats.any { it.streaming },
            )
        }

        return ParsedVideo(
            sourceUrl = sourceUrl,
            id = id,
            title = title,
            thumbnailUrl = thumbnailUrl,
            durationSeconds = durationSeconds,
            uploader = uploader,
            options = plans,
            availableResolutions = resolutions,
            availableContainers = containers,
        )
    }

    private fun videoPlan(
        height: Int,
        videos: List<SourceFormat>,
        audio: List<SourceFormat>,
    ): QualityPlan {
        val bestAtLimit = videos.filter { it.height <= height }.maxByOrNull { it.height }
        val expected = (bestAtLimit?.effectiveSize ?: 0) + (audio.maxOfOrNull { it.effectiveSize } ?: 0)
        return QualityPlan(
            id = "${height}p",
            label = "${height}P",
            detail = "不超过 ${height}P，优先 MP4",
            selector = "bestvideo[height<=${height}][ext=mp4]+bestaudio[ext=m4a]/best[height<=${height}][ext=mp4]/bestvideo[height<=${height}]+bestaudio/best[height<=${height}]",
            isAudio = false,
            expectedBytes = expected,
            isStreaming = bestAtLimit?.streaming == true,
        )
    }

    private fun estimate(
        videoFormats: List<SourceFormat>,
        audioFormats: List<SourceFormat>,
        maxHeight: Int,
    ): Long {
        val video = videoFormats.filter { it.height == maxHeight }.maxOfOrNull { it.effectiveSize } ?: 0
        val audio = audioFormats.maxOfOrNull { it.effectiveSize } ?: 0
        return video + audio
    }
}
