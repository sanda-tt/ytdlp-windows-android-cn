package cn.sandatt.ytdlpandroid.engine

import com.yausername.youtubedl_android.mapper.VideoFormat
import com.yausername.youtubedl_android.mapper.VideoInfo

data class ParsedVideo(
    val sourceUrl: String,
    val id: String,
    val title: String,
    val thumbnailUrl: String?,
    val durationSeconds: Int,
    val uploader: String?,
    val options: List<QualityPlan>,
    val availableResolutions: List<String>,
    val availableContainers: List<String>,
)

data class SourceFormat(
    val formatId: String?,
    val ext: String?,
    val vcodec: String?,
    val acodec: String?,
    val width: Int,
    val height: Int,
    val fileSize: Long,
    val fileSizeApproximate: Long,
    val manifestUrl: String?,
) {
    private val hasVideoCodec: Boolean
        get() = !vcodec.isNullOrBlank() && !vcodec.equals("none", true)
    private val hasAudioCodec: Boolean
        get() = !acodec.isNullOrBlank() && !acodec.equals("none", true)
    private val lacksCodecMetadata: Boolean
        get() = !hasVideoCodec && !hasAudioCodec
    private val normalizedExt: String
        get() = ext?.lowercase().orEmpty()

    val hasVideo: Boolean
        // GenericIE represents a direct media URL as one format but omits codecs and
        // dimensions. The file extension is then the only reliable local signal.
        get() = hasVideoCodec || (lacksCodecMetadata && normalizedExt in VIDEO_CONTAINERS)
    val hasAudio: Boolean
        // A direct video container can be downloaded and audio-extracted by yt-dlp,
        // even when GenericIE does not report an audio codec separately.
        get() = hasAudioCodec || (lacksCodecMetadata && normalizedExt in AUDIO_CONTAINERS + VIDEO_CONTAINERS)
    val effectiveSize: Long
        get() = fileSize.takeIf { it > 0 } ?: fileSizeApproximate
    val streaming: Boolean
        get() = !manifestUrl.isNullOrBlank()

    companion object {
        private val VIDEO_CONTAINERS = setOf(
            "mp4", "m4v", "mov", "mkv", "webm", "avi", "flv", "3gp", "ts", "m2ts",
        )
        private val AUDIO_CONTAINERS = setOf("m4a", "mp3", "aac", "ogg", "opus", "wav", "flac")

        fun from(format: VideoFormat) = SourceFormat(
            formatId = format.formatId,
            ext = format.ext,
            vcodec = format.vcodec,
            acodec = format.acodec,
            width = format.width,
            height = format.height,
            fileSize = format.fileSize,
            fileSizeApproximate = format.fileSizeApproximate,
            manifestUrl = format.manifestUrl,
        )
    }
}

data class QualityPlan(
    val id: String,
    val label: String,
    val detail: String,
    val selector: String,
    val isAudio: Boolean,
    val expectedBytes: Long,
    val isStreaming: Boolean,
)

data class DownloadProgress(
    val progress: Float,
    val etaSeconds: Long,
    val speedBytesPerSecond: Long,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val phase: DownloadPhase,
    val line: String,
)

enum class DownloadPhase { DOWNLOADING, MERGING }

data class StagedMedia(
    val filePath: String,
    val displayName: String,
    val mimeType: String,
)

/** A short-lived, app-private extraction result used only by the next queue item. */
data class PrefetchedVideo(
    val video: ParsedVideo,
    val plan: QualityPlan,
    val infoPath: String,
    val createdAt: Long,
)

class EngineException(message: String, cause: Throwable? = null) : Exception(message, cause)

class DownloadCanceledException : Exception()

/** Keep the notice in the existing persisted quality label, including prefetched tasks. */
fun ParsedVideo.withWatermarkNotice(notice: String?): ParsedVideo =
    if (notice.isNullOrBlank()) this else copy(options = options.map { plan ->
        if (plan.isAudio) plan else plan.copy(label = "${plan.label} · 带水印源", detail = notice)
    })

fun VideoInfo.toParsedVideo(sourceUrl: String): ParsedVideo {
    val rawFormats = formats.orEmpty().map(SourceFormat::from)
    return FormatPlanner.create(
        sourceUrl = sourceUrl,
        id = id.orEmpty().ifBlank { "video" },
        title = (fulltitle ?: title ?: "未命名视频").trim(),
        thumbnailUrl = thumbnail,
        durationSeconds = duration,
        uploader = uploader,
        formats = rawFormats,
    )
}
