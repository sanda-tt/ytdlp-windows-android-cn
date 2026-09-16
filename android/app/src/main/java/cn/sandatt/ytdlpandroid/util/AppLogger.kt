package cn.sandatt.ytdlpandroid.util

import android.content.Context
import android.util.Log
import java.io.File
import java.io.FileWriter
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** App-private diagnostics. Query strings, cookies and authorization values never enter this log. */
class AppLogger(context: Context) {
    private val file = File(context.filesDir, "logs/android-downloader.log")
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)

    @Synchronized
    fun info(message: String) = write("I", message)

    @Synchronized
    fun warn(message: String, throwable: Throwable? = null) =
        write("W", "$message${throwable?.let { ": ${it.javaClass.simpleName}: ${it.message.orEmpty()}" }.orEmpty()}")

    @Synchronized
    fun error(message: String, throwable: Throwable? = null) =
        write("E", "$message${throwable?.let { ": ${it.javaClass.simpleName}: ${it.message.orEmpty()}" }.orEmpty()}")

    private fun write(level: String, message: String) {
        val safe = redact(message)
        when (level) {
            "E" -> Log.e("YtdAndroid", safe)
            "W" -> Log.w("YtdAndroid", safe)
            else -> Log.i("YtdAndroid", safe)
        }
        runCatching {
            file.parentFile?.mkdirs()
            if (file.exists() && file.length() > 512 * 1024) {
                file.delete()
            }
            FileWriter(file, true).use { writer ->
                writer.append(dateFormat.format(Date()))
                    .append(' ')
                    .append(level)
                    .append(' ')
                    .append(safe)
                    .append('\n')
            }
        }
    }

    private fun redact(input: String): String {
        val withoutSecrets = input.replace(
            Regex("(?i)(cookie|authorization|token|signature|sig)=?[^\\s&]+"),
            "$1=[已隐藏]",
        )
        return Regex("https?://[^\\s]+")
            .replace(withoutSecrets) { match -> safeUrl(match.value) }
            .take(2_000)
    }

    private fun safeUrl(value: String): String = runCatching {
        val uri = URI(value.trimEnd('.', ',', ')', ']', '}'))
        buildString {
            append(uri.scheme)
            append("://")
            append(uri.host ?: "")
            append(uri.path.orEmpty().take(160))
        }
    }.getOrDefault("[链接已隐藏]")
}
