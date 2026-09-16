package cn.sandatt.ytdlpandroid.engine

import android.content.Context
import java.io.File

/** Copies the Windows project's static web-stream fallback into yt-dlp's supported plugin path. */
class WebstreamPluginInstaller(private val context: Context) {
    private val targetRoot = File(context.filesDir, "yt-dlp-plugins")

    @Synchronized
    fun ensureInstalled(): File? = runCatching {
        val marker = File(targetRoot, ".webstream-v2")
        if (marker.exists()) return targetRoot
        targetRoot.deleteRecursively()
        // yt-dlp scans each child package beneath --plugin-dirs for yt_dlp_plugins.
        // Keep the same layout as the working Windows build:
        // <plugin-dir>/webstream/yt_dlp_plugins/extractor/...
        copyAssetTree("webstream", File(targetRoot, "webstream"))
        marker.writeText("2")
        targetRoot
    }.getOrNull()

    private fun copyAssetTree(assetPath: String, destination: File) {
        val children = context.assets.list(assetPath).orEmpty()
        if (children.isEmpty()) {
            destination.parentFile?.mkdirs()
            context.assets.open(assetPath).use { input ->
                destination.outputStream().use(input::copyTo)
            }
            return
        }
        destination.mkdirs()
        children.forEach { child -> copyAssetTree("$assetPath/$child", File(destination, child)) }
    }
}
