package cn.sandatt.ytdlpandroid.storage

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import cn.sandatt.ytdlpandroid.engine.StagedMedia
import cn.sandatt.ytdlpandroid.data.DownloadTaskEntity
import java.io.File
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

data class PublishedMedia(val uri: Uri, val displayName: String)

class StorageException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * yt-dlp only writes into the app-specific staging directory. This class is the one place that
 * writes user-visible storage, using MediaStore on Android 10+ and the legacy route on 7–9.
 */
class MediaStorePublisher(private val context: Context) {
    /** Removes both app-private staging data and the user-visible published file, when present. */
    fun deleteLocalFiles(task: DownloadTaskEntity) {
        task.stagingPath?.let { path ->
            val staging = File(path)
            if (staging.exists() && !staging.deleteRecursively()) {
                throw StorageException("无法删除临时下载文件。")
            }
        }
        task.outputUri?.let { rawUri ->
            val uri = runCatching { Uri.parse(rawUri) }.getOrNull()
                ?: throw StorageException("下载文件地址无效。")
            val deleted = when (uri.scheme?.lowercase(Locale.ROOT)) {
                "file" -> uri.path?.let(::File)?.let { file -> !file.exists() || file.delete() } ?: false
                else -> context.contentResolver.delete(uri, null, null) > 0
            }
            if (deleted != true) throw StorageException("无法删除下载目录中的文件。")
        }
    }

    fun requireEnoughTemporarySpace(stagingRoot: File, expectedDownloadBytes: Long) {
        val available = StatFs(stagingRoot.absolutePath).availableBytes
        // A staged download and a pending MediaStore copy coexist briefly. Unknown sizes use 128 MiB.
        val needed = if (expectedDownloadBytes > 0) {
            expectedDownloadBytes.coerceAtMost(Long.MAX_VALUE / 2) * 2 + SAFETY_MARGIN_BYTES
        } else {
            UNKNOWN_SIZE_MINIMUM_BYTES
        }
        if (available < needed) {
            throw StorageException("手机可用空间不足。请至少预留 ${humanBytes(needed)} 后重试。")
        }
    }

    fun publish(staged: StagedMedia, videoTitle: String, isAudio: Boolean): PublishedMedia {
        val source = File(staged.filePath)
        if (!source.isFile || source.length() <= 0) throw StorageException("临时下载文件不存在或为空。")
        val displayName = finalDisplayName(videoTitle, source.extension)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            publishScoped(source, displayName, staged.mimeType)
        } else {
            publishLegacy(source, displayName, staged.mimeType)
        }
    }

    private fun publishScoped(source: File, displayName: String, mimeType: String): PublishedMedia {
        val resolver = context.contentResolver
        // The Video and Audio collections reject Download/ on current Android releases.
        // Downloads is the scoped-storage collection that owns this user-requested destination.
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(
                MediaStore.MediaColumns.RELATIVE_PATH,
                Environment.DIRECTORY_DOWNLOADS + File.separator + OUTPUT_FOLDER,
            )
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values)
            ?: throw StorageException("无法在下载目录创建文件。")
        try {
            resolver.openOutputStream(uri, "w")?.use { output ->
                source.inputStream().use { input -> input.copyTo(output, COPY_BUFFER_BYTES) }
            } ?: throw StorageException("无法写入下载目录。")
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            return PublishedMedia(uri, displayName)
        } catch (error: Exception) {
            resolver.delete(uri, null, null)
            throw if (error is StorageException) error else StorageException("保存到下载目录失败。", error)
        }
    }

    @Suppress("DEPRECATION")
    private fun publishLegacy(source: File, displayName: String, mimeType: String): PublishedMedia {
        if (!Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState(), true)) {
            throw StorageException("外部存储当前不可用。")
        }
        val folder = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), OUTPUT_FOLDER)
        if (!folder.exists() && !folder.mkdirs()) throw StorageException("无法创建下载目录。")
        val target = uniqueFile(folder, displayName)
        try {
            source.copyTo(target)
        } catch (error: Exception) {
            target.delete()
            throw StorageException("保存到下载目录失败。", error)
        }
        val latch = CountDownLatch(1)
        var scannedUri: Uri? = null
        MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), arrayOf(mimeType)) { _, uri ->
            scannedUri = uri
            latch.countDown()
        }
        latch.await(3, TimeUnit.SECONDS)
        return PublishedMedia(scannedUri ?: Uri.fromFile(target), target.name)
    }

    private fun finalDisplayName(title: String, extension: String): String {
        val safeTitle = title
            .replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]"), "_")
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { "视频下载" }
            .take(100)
        val normalizedExtension = extension.lowercase(Locale.ROOT).takeIf { it.isNotBlank() } ?: "mp4"
        return "$safeTitle.$normalizedExtension"
    }

    private fun uniqueFile(folder: File, desiredName: String): File {
        val base = desiredName.substringBeforeLast('.', desiredName)
        val extension = desiredName.substringAfterLast('.', "")
        var attempt = File(folder, desiredName)
        var index = 2
        while (attempt.exists()) {
            attempt = File(folder, "$base ($index)${if (extension.isBlank()) "" else ".${extension}"}")
            index += 1
        }
        return attempt
    }

    private fun humanBytes(bytes: Long): String {
        val units = arrayOf("B", "KB", "MB", "GB")
        var value = bytes.toDouble()
        var unit = 0
        while (value >= 1024 && unit < units.lastIndex) {
            value /= 1024
            unit += 1
        }
        return String.format(Locale.CHINA, "%.1f %s", value, units[unit])
    }

    companion object {
        const val OUTPUT_FOLDER = "视频下载器"
        private const val COPY_BUFFER_BYTES = 256 * 1024
        private const val SAFETY_MARGIN_BYTES = 64L * 1024 * 1024
        private const val UNKNOWN_SIZE_MINIMUM_BYTES = 128L * 1024 * 1024
    }
}
