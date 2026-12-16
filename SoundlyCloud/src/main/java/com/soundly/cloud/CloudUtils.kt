package com.soundly.cloud

// ==================== HELPERS ====================
fun String.cleanYouTubeArtist(): String {
    if (this.isBlank()) return ""
    return this
        .replace(Regex("""\s*[•·|].*$"""), "")
        .replace(Regex(" -?\\s*Topic\\s*$", RegexOption.IGNORE_CASE), "")
        .replace(Regex("^\\s*-\\s*"), "")
        .trim()
}

fun String.forceSquareHighRes(): String {
    if (this.isBlank()) return ""
    val cleanUrl = this.substringBefore("?")
    return when {
        cleanUrl.contains("googleusercontent.com") || cleanUrl.contains("yt3.ggpht.com") -> {
            val baseUrl = if (cleanUrl.contains("=")) cleanUrl.substringBefore("=") else cleanUrl
            "$baseUrl=w600-h600-p-l90-rj"
        }
        cleanUrl.contains("i.ytimg.com") -> {
            val videoId = cleanUrl.substringAfter("/vi/").substringAfter("/vi_webp/").substringBefore("/")
            if (videoId.isNotBlank() && videoId.length in 8..15 && !videoId.contains(".")) {
                "https://i.ytimg.com/vi/$videoId/hq720.jpg"
            } else {
                cleanUrl.replace("default.jpg", "hq720.jpg")
                    .replace("sddefault.jpg", "hq720.jpg")
                    .replace("mqdefault.jpg", "hq720.jpg")
                    .replace("hqdefault.jpg", "hq720.jpg")
                    .replace("maxresdefault.jpg", "hq720.jpg")
            }
        }
        else -> this
    }
}

private val SIZE_HINT = Regex("""w\d+-h\d+""")
private val PARAM_SIZE_HINT = Regex("""=s\d+""")

fun isGoogleImageHost(url: String): Boolean {
    val host = url.substringAfter("://", "")
        .ifEmpty { url.substringAfter("//", "") }
        .substringBefore('/')
        .substringBefore(':')
        .substringBefore('?')
        .lowercase()
    return host == "ggpht.com" || host.endsWith(".ggpht.com") ||
        host == "googleusercontent.com" || host.endsWith(".googleusercontent.com")
}

fun String.artworkAt(px: Int): String {
    if (this.isBlank()) return ""
    return if (isGoogleImageHost(this)) {
        val baseUrl = if (this.contains("=")) this.substringBefore("=") else this
        "$baseUrl=w$px-h$px-p-l90-rj"
    } else {
        this.replace(SIZE_HINT, "w$px-h$px")
    }
}

fun preferredArtwork(existing: String?, candidate: String?): String? {
    val cur = existing?.takeIf { it.isNotBlank() }
    val next = candidate?.takeIf { it.isNotBlank() }
    return when {
        cur != null && isGoogleImageHost(cur) -> cur.artworkAt(600)
        next != null && isGoogleImageHost(next) -> next.artworkAt(600)
        cur != null && !cur.contains("i.ytimg.com") -> cur.artworkAt(600)
        next != null && !next.contains("i.ytimg.com") -> next.artworkAt(600)
        cur != null && !cur.contains("i.ytimg.com") -> cur
        next != null && !next.contains("i.ytimg.com") -> next
        cur != null -> cur
        next != null -> next
        else -> null
    }
}

fun Long.toMinSec(): String = "${this / 60}:${String.format(java.util.Locale.ROOT, "%02d", this % 60)}"

/**
 * Intenta corregir problemas comunes de codificación (Mojibake).
 */
fun String?.fixEncoding(): String {
    if (this == null || this.isBlank()) return this ?: ""
    if (this.contains("Ã")) {
        try {
            val bytes = this.toByteArray(java.nio.charset.StandardCharsets.ISO_8859_1)
            val fixed = String(bytes, java.nio.charset.StandardCharsets.UTF_8)
            if (fixed != this && !fixed.contains("\uFFFD")) {
                android.util.Log.d("CloudUtils", "Corrección de codificación aplicada a la cadena de texto")
                return fixed
            }
        } catch (e: Exception) {}
    }
    return this
}

internal fun String.normalizeLookup(): String =
    lowercase()
        .replace(Regex("\\([^)]*\\)|\\[[^]]*]"), " ")
        .replace(Regex("\\b(official|music video|video|lyrics|lyric|audio|visualizer|hd|4k|hq)\\b"), " ")
        .replace(Regex("[^a-z0-9]+"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

internal fun containsNormalizedMatch(a: String, b: String): Boolean {
    if (a.isBlank() || b.isBlank()) return false
    return a.contains(b) || b.contains(a)
}
