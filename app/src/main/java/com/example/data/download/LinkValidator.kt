package com.example.data.download

import android.net.Uri
import java.util.Locale

enum class LinkKind {
    EMPTY,
    INVALID,
    INSECURE_HTTP,
    TIKTOK_PAGE,
    DIRECT_VIDEO,
    HTTPS_OTHER
}

data class ValidatedLink(
    val rawInput: String,
    val normalizedUrl: String?,
    val kind: LinkKind,
    val host: String? = null
) {
    val isSupported: Boolean
        get() = kind == LinkKind.TIKTOK_PAGE ||
            kind == LinkKind.DIRECT_VIDEO ||
            kind == LinkKind.HTTPS_OTHER

    val isDirectDownloadable: Boolean
        get() = kind == LinkKind.DIRECT_VIDEO || kind == LinkKind.HTTPS_OTHER

    val isTikTokPage: Boolean
        get() = kind == LinkKind.TIKTOK_PAGE
}

object LinkValidator {
    private val URL_REGEX = Regex("""https?://[^\s<>"'\]\)]+""", RegexOption.IGNORE_CASE)
    private val VIDEO_EXTENSIONS = listOf(".mp4", ".mov", ".m4v", ".webm", ".mkv", ".3gp")
    private val TIKTOK_HOSTS = listOf(
        "tiktok.com",
        "www.tiktok.com",
        "m.tiktok.com",
        "vm.tiktok.com",
        "vt.tiktok.com",
        "v.tiktok.com"
    )

    fun extractFirstUrl(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val match = URL_REGEX.find(text)?.value ?: return null
        return match.trimEnd('.', ',', ';', ':', '!', '?')
    }

    fun validate(input: String): ValidatedLink {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) {
            return ValidatedLink(trimmed, null, LinkKind.EMPTY)
        }

        val candidate = extractFirstUrl(trimmed) ?: trimmed
        val uri = try {
            Uri.parse(candidate)
        } catch (_: Exception) {
            return ValidatedLink(trimmed, null, LinkKind.INVALID)
        }

        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        val host = uri.host?.lowercase(Locale.ROOT)

        if (scheme.isNullOrEmpty() || host.isNullOrEmpty() || !host.contains('.')) {
            return ValidatedLink(trimmed, null, LinkKind.INVALID)
        }

        if (scheme == "http") {
            return ValidatedLink(trimmed, candidate, LinkKind.INSECURE_HTTP, host)
        }

        if (scheme != "https") {
            return ValidatedLink(trimmed, null, LinkKind.INVALID)
        }

        val isTikTok = TIKTOK_HOSTS.any { host == it || host.endsWith(".$it") }
        if (isTikTok) {
            return ValidatedLink(trimmed, candidate, LinkKind.TIKTOK_PAGE, host)
        }

        val path = uri.path?.lowercase(Locale.ROOT).orEmpty()
        val isDirectVideo = VIDEO_EXTENSIONS.any { path.endsWith(it) }
        return if (isDirectVideo) {
            ValidatedLink(trimmed, candidate, LinkKind.DIRECT_VIDEO, host)
        } else {
            ValidatedLink(trimmed, candidate, LinkKind.HTTPS_OTHER, host)
        }
    }

    fun deriveBaseName(url: String, contentDisposition: String? = null): String {
        if (!contentDisposition.isNullOrBlank()) {
            val regex = Regex("""filename\*?=(?:UTF-8'')?["']?([^"';]+)["']?""", RegexOption.IGNORE_CASE)
            val found = regex.find(contentDisposition)?.groupValues?.getOrNull(1)
            if (!found.isNullOrBlank()) {
                return sanitizeFileName(found.substringBeforeLast('.'))
            }
        }
        val uri = try { Uri.parse(url) } catch (_: Exception) { null }
        val lastSegment = uri?.lastPathSegment?.substringBeforeLast('.')
        if (!lastSegment.isNullOrBlank() && lastSegment.length in 2..64) {
            return sanitizeFileName(lastSegment)
        }
        return "tiksaver_${System.currentTimeMillis()}"
    }

    fun sanitizeFileName(raw: String): String {
        val cleaned = raw
            .replace(Regex("""[^a-zA-Z0-9._\-\s]"""), "")
            .trim()
            .replace(Regex("""\s+"""), "_")
            .take(60)
        return cleaned.ifBlank { "tiksaver_${System.currentTimeMillis()}" }
    }
}
