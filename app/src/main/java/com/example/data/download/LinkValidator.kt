package com.example.data.download

import java.net.URI
import java.util.Locale

enum class LinkKind {
    EMPTY,
    INVALID,
    INSECURE_HTTP,
    TIKTOK_VIDEO_PAGE,
    TIKTOK_PHOTO_PAGE,
    DIRECT_VIDEO,
    DIRECT_AUDIO,
    DIRECT_IMAGE,
    HTTPS_OTHER
}

data class ValidatedLink(
    val rawInput: String,
    val normalizedUrl: String?,
    val kind: LinkKind,
    val host: String? = null
) {
    val isSupported: Boolean
        get() = kind == LinkKind.TIKTOK_VIDEO_PAGE ||
            kind == LinkKind.TIKTOK_PHOTO_PAGE ||
            kind == LinkKind.DIRECT_VIDEO ||
            kind == LinkKind.DIRECT_AUDIO ||
            kind == LinkKind.DIRECT_IMAGE ||
            kind == LinkKind.HTTPS_OTHER

    val isTikTokPage: Boolean
        get() = kind == LinkKind.TIKTOK_VIDEO_PAGE || kind == LinkKind.TIKTOK_PHOTO_PAGE

    val isDirectMedia: Boolean
        get() = kind == LinkKind.DIRECT_VIDEO ||
            kind == LinkKind.DIRECT_AUDIO ||
            kind == LinkKind.DIRECT_IMAGE ||
            kind == LinkKind.HTTPS_OTHER
}

object LinkValidator {
    private val URL_REGEX = Regex("""https?://[^\s<>"'\]\)]+""", RegexOption.IGNORE_CASE)
    private val VIDEO_EXTENSIONS = listOf(".mp4", ".mov", ".m4v", ".webm", ".mkv", ".3gp")
    private val AUDIO_EXTENSIONS = listOf(".mp3", ".m4a", ".aac", ".wav", ".ogg", ".opus", ".flac")
    private val IMAGE_EXTENSIONS = listOf(".jpg", ".jpeg", ".png", ".webp")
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
            URI(candidate)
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

        val path = uri.path?.lowercase(Locale.ROOT).orEmpty()
        val isTikTok = TIKTOK_HOSTS.any { host == it || host.endsWith(".$it") }
        if (isTikTok) {
            val isPhoto = path.contains("/photo/") || path.contains("/photos/")
            return ValidatedLink(
                rawInput = trimmed,
                normalizedUrl = candidate,
                kind = if (isPhoto) LinkKind.TIKTOK_PHOTO_PAGE else LinkKind.TIKTOK_VIDEO_PAGE,
                host = host
            )
        }

        return when {
            VIDEO_EXTENSIONS.any { path.endsWith(it) } ->
                ValidatedLink(trimmed, candidate, LinkKind.DIRECT_VIDEO, host)
            AUDIO_EXTENSIONS.any { path.endsWith(it) } ->
                ValidatedLink(trimmed, candidate, LinkKind.DIRECT_AUDIO, host)
            IMAGE_EXTENSIONS.any { path.endsWith(it) } ->
                ValidatedLink(trimmed, candidate, LinkKind.DIRECT_IMAGE, host)
            else ->
                ValidatedLink(trimmed, candidate, LinkKind.HTTPS_OTHER, host)
        }
    }

    fun deriveBaseName(url: String, contentDisposition: String? = null): String {
        if (!contentDisposition.isNullOrBlank()) {
            val regex = Regex(
                """filename\*?=(?:UTF-8'')?["']?([^"';]+)["']?""",
                RegexOption.IGNORE_CASE
            )
            val found = regex.find(contentDisposition)?.groupValues?.getOrNull(1)
            if (!found.isNullOrBlank()) {
                return sanitizeFileName(found.substringBeforeLast('.'))
            }
        }
        val path = try { URI(url).path } catch (_: Exception) { null }
        val lastSegment = path?.substringAfterLast('/')?.substringBeforeLast('.')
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
