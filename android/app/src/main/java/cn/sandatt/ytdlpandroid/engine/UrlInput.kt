package cn.sandatt.ytdlpandroid.engine

import java.net.URI

object UrlInput {
    private val urlRegex = Regex("https?://[^\\s<>\\\"'，。；：！？、（）【】《》“”‘’]+", RegexOption.IGNORE_CASE)

    /** Extracts the first safe web link from pasted text. */
    fun extract(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val candidate = urlRegex.find(raw)?.value
            ?.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '}', '\u3002', '\uff0c')
            ?: return null
        return runCatching {
            val uri = URI(candidate)
            if (uri.scheme.equals("http", true) || uri.scheme.equals("https", true)) {
                if (!uri.host.isNullOrBlank()) candidate else null
            } else {
                null
            }
        }.getOrNull()
    }
}
