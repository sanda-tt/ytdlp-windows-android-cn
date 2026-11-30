package cn.sandatt.ytdlpandroid.engine

import android.content.Context
import cn.sandatt.ytdlpandroid.util.AppLogger
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * Installs the verified yt-dlp zipapp shipped in this APK over the library's
 * older bootstrap payload. The downloader remains fully local after install.
 */
class YtDlpPayloadInstaller(
    private val context: Context,
    private val logger: AppLogger,
) {
    fun ensureInstalled() {
        val target = File(context.noBackupFilesDir, "youtubedl-android/yt-dlp/yt-dlp")
        if (target.isFile && sha256(target).equals(PAYLOAD_SHA256, ignoreCase = true)) {
            target.setExecutable(true, false)
            return
        }

        target.parentFile?.mkdirs()
        val temporary = File(target.parentFile, "yt-dlp.new")
        context.assets.open(ASSET_PATH).use { input ->
            temporary.outputStream().use(input::copyTo)
        }
        if (!sha256(temporary).equals(PAYLOAD_SHA256, ignoreCase = true)) {
            temporary.delete()
            throw IOException("内置 yt-dlp 完整性校验失败")
        }
        if (!temporary.setExecutable(true, false) || !temporary.renameTo(target)) {
            temporary.delete()
            throw IOException("无法安装内置 yt-dlp")
        }
        logger.info("已安装内置 yt-dlp $PAYLOAD_VERSION")
    }

    private fun sha256(file: File): String = MessageDigest.getInstance("SHA-256")
        .digest(file.inputStream().use { it.readBytes() })
        .joinToString("") { "%02x".format(it) }

    private companion object {
        const val ASSET_PATH = "ytdlp/yt-dlp"
        const val PAYLOAD_VERSION = "2026.11.23"
        const val PAYLOAD_SHA256 = "e8665ed64d6b9172773e812f891fb707a0cb1ee8d9ef4fc1acb00cabee4c5256"
    }
}
