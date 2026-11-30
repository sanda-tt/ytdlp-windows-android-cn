package cn.sandatt.ytdlpandroid.engine

import android.content.Context
import cn.sandatt.ytdlpandroid.BuildConfig
import java.io.File

/** Installs the same extractor sources that are packaged on Windows. */
class WebstreamPluginInstaller(private val context: Context) {
    private val targetRoot = File(context.filesDir, "yt-dlp-plugins")

    @Synchronized
    fun ensureInstalled(): File {
        val marker = File(targetRoot, ".version")
        val version = BuildConfig.VERSION_CODE.toString()
        if (marker.isFile && marker.readText() == version) return targetRoot
        targetRoot.deleteRecursively()
        // yt-dlp scans each child package beneath --plugin-dirs for yt_dlp_plugins.
        // Keep the same layout as the working Windows build:
        // <plugin-dir>/webstream/yt_dlp_plugins/extractor/...
        copyAssetTree("webstream", File(targetRoot, "webstream"))
        marker.writeText(version)
        return targetRoot
    }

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
