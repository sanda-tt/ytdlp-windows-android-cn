package cn.sandatt.ytdlpandroid.engine

import android.content.Context
import cn.sandatt.ytdlpandroid.util.AppLogger
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Local yt-dlp/QuickJS/FFmpeg bridge. No URL or media byte is sent to an app server. */
class YtDlpEngine(
    private val context: Context,
    private val logger: AppLogger,
) {
    private val initMutex = Mutex()
    private val cancelledIds = ConcurrentHashMap.newKeySet<String>()
    @Volatile private var initialized = false
    private val pluginInstaller = WebstreamPluginInstaller(context)
    private val payloadInstaller = YtDlpPayloadInstaller(context, logger)

    suspend fun prepare() = withContext(Dispatchers.IO) {
        initMutex.withLock {
            if (initialized) return@withLock
            try {
                FFmpeg.getInstance().init(context)
                installFfmpegCxxRuntime()
                Aria2c.getInstance().init(context)
                YoutubeDL.getInstance().init(context)
                payloadInstaller.ensureInstalled()
                initialized = true
                logger.info("本地下载引擎初始化完成")
            } catch (error: Exception) {
                logger.error("本地下载引擎初始化失败", error)
                throw EngineException("下载引擎初始化失败，请重新安装应用后再试。", error)
            }
        }
    }

    suspend fun parse(sourceUrl: String, taskId: String? = null): ParsedVideo = withContext(Dispatchers.IO) {
        prepare()
        try {
            if (taskId != null && cancelledIds.contains(taskId)) throw DownloadCanceledException()
            val request = baseRequest(sourceUrl)
            val downloader = YoutubeDL.getInstance()
            // getInfo() does not register a process ID, so it cannot be interrupted
            // when a queued task is canceled while a website is still responding.
            val response = downloader.execute(
                request.addOption("--dump-single-json"), taskId?.let(::downloadProcessId),
            )
            val metadata = downloader.objectMapper.readTree(response.out)
            val info = downloader.objectMapper.treeToValue(
                metadata, com.yausername.youtubedl_android.mapper.VideoInfo::class.java,
            )
            if (taskId != null && cancelledIds.contains(taskId)) throw DownloadCanceledException()
            val parsed = info.toParsedVideo(sourceUrl)
                .withWatermarkNotice(metadata.path("watermark_notice").asText(null))
            if (parsed.options.isEmpty()) {
                throw EngineException("未发现可下载的视频或音频格式。该页面可能需要登录、受 DRM 保护，或暂不支持。")
            }
            logger.info("视频解析完成：${parsed.title}")
            parsed
        } catch (error: YoutubeDL.CanceledException) {
            throw DownloadCanceledException()
        } catch (error: DownloadCanceledException) {
            throw error
        } catch (error: EngineException) {
            throw error
        } catch (error: Exception) {
            if (taskId != null && cancelledIds.contains(taskId)) throw DownloadCanceledException()
            logger.warn("视频解析失败", error)
            throw EngineException(toUserMessage(error, "解析"), error)
        }
    }

    /**
     * Resolves exactly one queued item while another item transfers media. The complete infojson
     * remains app-private and is consumed only once, shortly afterwards. A normal URL extraction
     * remains the fallback because signed media URLs can expire between the two operations.
     */
    suspend fun prefetch(taskId: String, sourceUrl: String, stagingDirectory: File): PrefetchedVideo = withContext(Dispatchers.IO) {
        prepare()
        stagingDirectory.mkdirs()
        stagingDirectory.listFiles()
            ?.filter { it.name.endsWith(".info.json", ignoreCase = true) }
            ?.forEach { it.delete() }
        try {
            val response = YoutubeDL.getInstance().execute(
                baseRequest(sourceUrl).apply {
                    addOption("--skip-download")
                    addOption("--write-info-json")
                    addOption("--dump-single-json")
                    // --dump-single-json implies simulation. Override it so the requested
                    // app-private metadata file is actually materialized while --skip-download
                    // still prevents any media transfer.
                    addOption("--no-simulate")
                    addOption("-o", File(stagingDirectory, "%(id)s.%(ext)s").absolutePath)
                },
                prefetchProcessId(taskId),
            )
            val mapper = YoutubeDL.getInstance().objectMapper
            val metadata = mapper.readTree(response.out)
            val info = mapper.treeToValue(
                metadata,
                com.yausername.youtubedl_android.mapper.VideoInfo::class.java,
            )
            val video = info.toParsedVideo(sourceUrl)
                .withWatermarkNotice(metadata.path("watermark_notice").asText(null))
            if (video.options.isEmpty()) {
                throw EngineException("未发现可下载的视频或音频格式。")
            }
            val infoFile = newestInfoFile(stagingDirectory)
                ?: throw EngineException("预解析完成，但未生成可用的媒体信息。")
            PrefetchedVideo(video, FormatPlanner.bestVideoPlan(video), infoFile.absolutePath, System.currentTimeMillis())
        } catch (error: YoutubeDL.CanceledException) {
            throw DownloadCanceledException()
        } catch (error: DownloadCanceledException) {
            throw error
        } catch (error: EngineException) {
            throw error
        } catch (error: Exception) {
            logger.warn("队列预解析失败", error)
            throw EngineException(toUserMessage(error, "预解析"), error)
        }
    }

    suspend fun download(
        taskId: String,
        sourceUrl: String,
        formatSelector: String,
        isAudio: Boolean,
        stagingDirectory: File,
        prefetchInfoPath: String?,
        onProgress: (DownloadProgress) -> Unit,
    ): StagedMedia = withContext(Dispatchers.IO) {
        prepare()
        // A cancel between parsing and transfer must not be cleared here.
        if (cancelledIds.contains(taskId)) throw DownloadCanceledException()
        stagingDirectory.mkdirs()
        try {
            val prefetchedInfo = prefetchInfoPath?.let(::File)?.takeIf(File::isFile)
            if (prefetchedInfo != null) {
                try {
                    executeDownload(
                        request = buildDownloadRequest(
                            sourceUrl = sourceUrl,
                            formatSelector = formatSelector,
                            isAudio = isAudio,
                            stagingDirectory = stagingDirectory,
                            useAria2 = true,
                            infoFile = prefetchedInfo,
                        ),
                        taskId = taskId,
                        onProgress = onProgress,
                    )
                    logger.info("已复用队列预解析结果")
                } catch (error: Exception) {
                    if (cancelledIds.contains(taskId) || error is YoutubeDL.CanceledException) throw error
                    // A cached infojson may contain a short-lived signed media URL. Falling back
                    // to the original page is more reliable than reporting a cache-only failure.
                    logger.warn("预解析缓存不可用，正在重新解析原始链接", error)
                    stagingDirectory.listFiles()?.forEach { it.deleteRecursively() }
                    executeDownloadWithAriaFallback(taskId, sourceUrl, formatSelector, isAudio, stagingDirectory, onProgress)
                }
            } else {
                executeDownloadWithAriaFallback(taskId, sourceUrl, formatSelector, isAudio, stagingDirectory, onProgress)
            }
            if (cancelledIds.contains(taskId)) throw DownloadCanceledException()
            val output = newestMediaFile(stagingDirectory)
                ?: throw EngineException("下载已结束，但没有找到可保存的媒体文件。")
            StagedMedia(output.absolutePath, output.name, mimeFor(output))
        } catch (error: YoutubeDL.CanceledException) {
            throw DownloadCanceledException()
        } catch (error: DownloadCanceledException) {
            throw error
        } catch (error: Exception) {
            if (cancelledIds.contains(taskId)) throw DownloadCanceledException()
            logger.warn("下载失败", error)
            throw EngineException(toUserMessage(error, "下载"), error)
        } finally {
            cancelledIds.remove(taskId)
        }
    }

    private fun executeDownloadWithAriaFallback(
        taskId: String,
        sourceUrl: String,
        formatSelector: String,
        isAudio: Boolean,
        stagingDirectory: File,
        onProgress: (DownloadProgress) -> Unit,
    ) {
        try {
            executeDownload(
                request = buildDownloadRequest(sourceUrl, formatSelector, isAudio, stagingDirectory, useAria2 = true),
                taskId = taskId,
                onProgress = onProgress,
            )
        } catch (error: Exception) {
            if (cancelledIds.contains(taskId) || error is YoutubeDL.CanceledException || !isAria2Failure(error)) {
                throw error
            }
            // A minority of CDNs reject range requests or aria2's TLS handshake. Keep the
            // download usable by clearing the app-private staging files and retrying once
            // with yt-dlp's native HTTP downloader.
            logger.warn("aria2c 下载失败，正在回退到原生下载器", error)
            stagingDirectory.listFiles()?.forEach { it.deleteRecursively() }
            executeDownload(
                request = buildDownloadRequest(sourceUrl, formatSelector, isAudio, stagingDirectory, useAria2 = false),
                taskId = taskId,
                onProgress = onProgress,
            )
        }
    }

    private fun buildDownloadRequest(
        sourceUrl: String,
        formatSelector: String,
        isAudio: Boolean,
        stagingDirectory: File,
        useAria2: Boolean,
        infoFile: File? = null,
    ): YoutubeDLRequest = baseRequest(sourceUrl.takeIf { infoFile == null }).apply {
        infoFile?.let { addOption("--load-info-json", it.absolutePath) }
        addOption("-f", formatSelector)
        addOption("-o", File(stagingDirectory, "%(id)s.%(ext)s").absolutePath)
        addOption("--newline")
        addOption("--no-part")
        addOption("--no-write-info-json")
        addOption("--no-write-thumbnail")
        // Select downloaders by the final media protocol, rather than the web page type:
        // direct HTTP(S) files use embedded aria2c; HLS/DASH stay native and get their own
        // fragment parallelism. This also handles pages offering both kinds of source.
        if (useAria2) {
            addOption("--downloader", "libaria2c.so")
            addOption("--downloader-args", "aria2c:-x 8 -s 8 -k 1M --file-allocation=none --summary-interval=1 --console-log-level=warn")
            logger.info("下载策略：直链使用 aria2c 8 连接，HLS/DASH 使用原生 16 分片")
        } else {
            logger.info("下载策略：aria2c 回退，直链改用原生下载器")
        }
        addOption("--downloader", "dash,m3u8:native")
        // Sixteen concurrent fragments improve throughput for short HLS segments while
        // remaining within the request volume accepted by the tested HLS origin.
        addOption("--concurrent-fragments", "16")
        if (isAudio) {
            addOption("--extract-audio")
            addOption("--audio-format", "m4a")
        } else {
            addOption("--merge-output-format", "mp4")
        }
    }

    private fun executeDownload(
        request: YoutubeDLRequest,
        taskId: String,
        onProgress: (DownloadProgress) -> Unit,
    ) {
        if (cancelledIds.contains(taskId)) throw DownloadCanceledException()
        var aria2ConnectionsReported = false
        YoutubeDL.getInstance().execute(request, downloadProcessId(taskId)) { progress, eta, line ->
            if (!aria2ConnectionsReported && aria2ConnectionPattern.containsMatchIn(line)) {
                aria2ConnectionsReported = true
                logger.info("aria2c 多连接下载已启用：${aria2ConnectionPattern.find(line)?.value}")
            }
            val phase = if (line.contains("ffmpeg", true) || line.contains("Merging", true)) {
                DownloadPhase.MERGING
            } else {
                DownloadPhase.DOWNLOADING
            }
            onProgress(
                DownloadProgress(
                    progress = if (phase == DownloadPhase.MERGING) progress.coerceAtLeast(99f) else progress,
                    etaSeconds = eta,
                    speedBytesPerSecond = parseSpeed(line),
                    downloadedBytes = 0,
                    totalBytes = 0,
                    phase = phase,
                    line = line,
                )
            )
        }
    }

    fun cancel(taskId: String) {
        cancelledIds.add(taskId)
        YoutubeDL.getInstance().destroyProcessById(downloadProcessId(taskId))
        logger.info("用户请求取消下载")
    }

    fun finishTask(taskId: String) {
        cancelledIds.remove(taskId)
    }

    fun cancelPrefetch(taskId: String) {
        YoutubeDL.getInstance().destroyProcessById(prefetchProcessId(taskId))
        logger.info("用户请求取消队列预解析")
    }

    /**
     * youtubedl-android unpacks FFmpeg's shared objects into its private package directory.
     * Its FFmpeg launcher needs libc++_shared.so in that same linker path, while the AAR does
     * not supply it. The APK includes the ABI-matched NDK runtime under nativeLibraryDir.
     */
    private fun installFfmpegCxxRuntime() {
        val source = File(context.applicationInfo.nativeLibraryDir, "libc++_shared.so")
        if (!source.isFile || source.length() <= 0) {
            throw IllegalStateException("缺少 FFmpeg 所需的 C++ 运行时")
        }
        val destination = File(
            context.noBackupFilesDir,
            "youtubedl-android/packages/ffmpeg/usr/lib/libc++_shared.so",
        )
        destination.parentFile?.mkdirs()
        if (!destination.isFile || destination.length() != source.length()) {
            source.copyTo(destination, overwrite = true)
        }
    }

    private fun baseRequest(url: String?): YoutubeDLRequest = (url?.let(::YoutubeDLRequest)
        ?: YoutubeDLRequest(emptyList<String>())).apply {
        addOption("--no-config-locations")
        addOption("--no-playlist")
        addOption("--socket-timeout", "30")
        addOption("--plugin-dirs", pluginInstaller.ensureInstalled().absolutePath)
    }

    private fun newestMediaFile(directory: File): File? = directory.walkTopDown()
        .filter { it.isFile }
        .filterNot { file ->
            val name = file.name.lowercase()
            name.endsWith(".part") || name.endsWith(".ytdl") || name.endsWith(".json") || name.endsWith(".description")
        }
        .filter { it.extension.lowercase() in mediaExtensions }
        .maxByOrNull { it.lastModified() }

    private fun newestInfoFile(directory: File): File? = directory.walkTopDown()
        .filter { it.isFile && it.name.endsWith(".info.json", ignoreCase = true) }
        .maxByOrNull { it.lastModified() }

    private fun downloadProcessId(taskId: String) = "download:$taskId"

    private fun prefetchProcessId(taskId: String) = "prefetch:$taskId"

    private fun parseSpeed(line: String): Long {
        val match = speedPattern.find(line) ?: return 0
        val value = match.groupValues[1].toDoubleOrNull() ?: return 0
        val unit = match.groupValues[2].lowercase()
        val multiplier = when {
            unit.startsWith("g") -> 1024L * 1024L * 1024L
            unit.startsWith("m") -> 1024L * 1024L
            unit.startsWith("k") -> 1024L
            else -> 1L
        }
        return (value * multiplier).toLong()
    }

    private fun isAria2Failure(error: Throwable): Boolean {
        val detail = generateSequence(error) { it.cause }
            .mapNotNull { it.message }
            .joinToString(" ")
            .lowercase()
        return "aria2" in detail || "libaria2c" in detail || "external downloader" in detail
    }

    private fun mimeFor(file: File): String = when (file.extension.lowercase()) {
        "mp4", "m4v" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "3gp" -> "video/3gpp"
        "m4a" -> "audio/mp4"
        "mp3" -> "audio/mpeg"
        "opus" -> "audio/opus"
        "ogg" -> "audio/ogg"
        "wav" -> "audio/wav"
        else -> "application/octet-stream"
    }

    private fun toUserMessage(error: Throwable, action: String): String {
        val detail = generateSequence(error) { it.cause }.mapNotNull { it.message }.joinToString(" ").lowercase()
        return when {
            "快手" in detail -> "快手未返回公开视频。请重新复制视频分享链接，确认可公开播放后再试。"
            "分享链接未跳转" in detail -> "分享短链没有跳转到视频，请粘贴完整的视频网页地址。"
            "抖音图文分享" in detail -> "这是抖音图文分享，暂不支持下载图集。请分享视频链接。"
            "抖音分享" in detail || "fresh cookies" in detail ->
                "抖音未返回可下载的视频。请确认视频可公开播放，重新复制分享链接后重试；也可切换网络或稍后再试。"
            "program alignment (4096)" in detail ->
                "此设备启用了 16 KB 内存页，当前内嵌 FFmpeg 无法进行合并或转码。可先选择非分离格式，或在兼容更新后重试。"
            "drm" in detail -> "该内容受 DRM 保护，无法下载。"
            "sign in" in detail || "login" in detail || "private video" in detail -> "该内容需要登录或没有访问权限。"
            "http error 403" in detail || "forbidden" in detail -> "网站拒绝了本次访问（403）。可稍后重试，或确认链接可公开打开。"
            "http error 404" in detail || "not found" in detail -> "链接不存在或已失效（404）。"
            "http error 412" in detail || "precondition failed" in detail ->
                "网站拒绝了播放信息请求（412）。请更新应用后重试，或确认当前网络可正常打开该视频。"
            "connection refused" in detail || "errno 111" in detail ->
                "当前手机网络拒绝连接此网站。请切换到可正常打开该网页的网络后重试。"
            "unable to download webpage" in detail || "network" in detail || "timed out" in detail -> "网络连接异常，请检查网络后重试。"
            else -> "${action}失败：该链接暂不支持，或网页没有公开可下载的媒体流。"
        }
    }

    private companion object {
        val speedPattern = Regex("(?:\\bat\\s*|\\bDL:)([0-9.]+)\\s*([KMG]?i?B/s)", RegexOption.IGNORE_CASE)
        val aria2ConnectionPattern = Regex("\\bCN:\\d+")
        val mediaExtensions = setOf("mp4", "m4v", "mkv", "webm", "3gp", "m4a", "mp3", "opus", "ogg", "wav", "aac", "flac")
    }
}
