package com.example.data.download

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

enum class SavedMediaType(val key: String) {
    VIDEO("VIDEO"),
    AUDIO("AUDIO"),
    PHOTO("PHOTO");

    companion object {
        fun fromKey(key: String?): SavedMediaType =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: VIDEO
    }
}

enum class MediaFormatOptionType(val apiKey: String, val displayLabel: String) {
    HD_NO_WATERMARK("hd_no_watermark", "HD No Watermark"),
    HD_WATERMARK("hd_watermark", "HD Watermark"),
    SD_NO_WATERMARK("sd_no_watermark", "SD No Watermark"),
    SD_WATERMARK("sd_watermark", "SD Watermark"),
    AUDIO("audio", "Audio"),
    PHOTO_HD_NO_WATERMARK("photo_hd_no_watermark", "HD No watermark");

    companion object {
        fun fromApiKey(raw: String?): MediaFormatOptionType? {
            if (raw.isNullOrBlank()) return null
            val normalized = raw.trim().lowercase(Locale.ROOT)
            return entries.firstOrNull { it.apiKey == normalized }
        }
    }
}

data class MediaDownloadOption(
    val id: String,
    val formatType: MediaFormatOptionType,
    val mediaType: SavedMediaType,
    val url: String,
    val mimeType: String,
    val sizeBytes: Long? = null,
    val fileName: String? = null,
    val previewUrl: String? = null,
    val imageIndex: Int? = null
)

data class ResolvedMedia(
    val sourceUrl: String,
    val contentType: SavedMediaType,
    val title: String,
    val authorName: String? = null,
    val thumbnailUrl: String? = null,
    val options: List<MediaDownloadOption>,
    val isFromAuthorizedApi: Boolean = false
) {
    val totalSizeBytes: Long?
        get() {
            val known = options.mapNotNull { it.sizeBytes?.takeIf { s -> s > 0L } }
            return if (known.isEmpty() || known.size < options.size) null else known.sum()
        }
}

data class TikTokPostMetadata(
    val title: String,
    val authorName: String,
    val authorUrl: String?,
    val thumbnailUrl: String?,
    val sourceUrl: String,
    val isPhotoPost: Boolean = false,
    val resolverConfigured: Boolean = false
)

object MediaResolverParser {

    /**
     * Parses a JSON payload from a developer-configured authorized media resolver endpoint.
     * Strictly enforces:
     * - HTTPS-only download URLs
     * - Only genuinely returned format options are included (never invented)
     * - Photo posts expose ONLY the `HD No watermark` option (single or multi-image)
     * - File sizes are preserved verbatim only if > 0; otherwise null (never guessed)
     */
    fun parseAuthorizedResponse(sourceUrl: String, jsonBody: String): ResolvedMedia? {
        val root = try {
            JSONObject(jsonBody)
        } catch (_: Exception) {
            return null
        }

        val typeStr = root.optString("type").trim().lowercase(Locale.ROOT)
        val isPhoto = typeStr == "photo" || typeStr == "image" || typeStr == "images" || typeStr == "carousel"
        val title = root.optString("title").trim().ifBlank {
            if (isPhoto) "Photo post" else "Video"
        }
        val author = root.optString("author_name").trim().ifBlank { null }
        val thumbnail = root.optString("thumbnail_url").trim()
            .takeIf { it.startsWith("https://", ignoreCase = true) }

        val parsedOptions = mutableListOf<MediaDownloadOption>()

        if (isPhoto) {
            val imagesArr: JSONArray? = root.optJSONArray("images") ?: root.optJSONArray("options")
            if (imagesArr != null) {
                for (i in 0 until imagesArr.length()) {
                    val obj = imagesArr.optJSONObject(i) ?: continue
                    val mediaUrl = obj.optString("url").trim()
                    if (!mediaUrl.startsWith("https://", ignoreCase = true)) continue
                    val size = obj.optLong("size_bytes", -1L).takeIf { it > 0L }
                    val mime = obj.optString("mime_type").trim().ifBlank { "image/jpeg" }
                    val fileName = obj.optString("file_name").trim().ifBlank { null }
                    val preview = obj.optString("preview_url").trim()
                        .takeIf { it.startsWith("https://", ignoreCase = true) } ?: mediaUrl

                    parsedOptions.add(
                        MediaDownloadOption(
                            id = "photo_${i + 1}",
                            formatType = MediaFormatOptionType.PHOTO_HD_NO_WATERMARK,
                            mediaType = SavedMediaType.PHOTO,
                            url = mediaUrl,
                            mimeType = mime,
                            sizeBytes = size,
                            fileName = fileName,
                            previewUrl = preview,
                            imageIndex = i + 1
                        )
                    )
                }
            }
            if (parsedOptions.isEmpty()) return null
            return ResolvedMedia(
                sourceUrl = sourceUrl,
                contentType = SavedMediaType.PHOTO,
                title = title,
                authorName = author,
                thumbnailUrl = thumbnail ?: parsedOptions.firstOrNull()?.previewUrl,
                options = parsedOptions,
                isFromAuthorizedApi = true
            )
        }

        val optionsArr = root.optJSONArray("options") ?: return null
        val allowedOrder = listOf(
            MediaFormatOptionType.HD_NO_WATERMARK,
            MediaFormatOptionType.HD_WATERMARK,
            MediaFormatOptionType.SD_NO_WATERMARK,
            MediaFormatOptionType.SD_WATERMARK,
            MediaFormatOptionType.AUDIO
        )
        val byType = linkedMapOf<MediaFormatOptionType, MediaDownloadOption>()
        for (i in 0 until optionsArr.length()) {
            val obj = optionsArr.optJSONObject(i) ?: continue
            val formatType = MediaFormatOptionType.fromApiKey(obj.optString("quality"))
                ?: MediaFormatOptionType.fromApiKey(obj.optString("format"))
                ?: continue
            if (formatType == MediaFormatOptionType.PHOTO_HD_NO_WATERMARK) continue
            val mediaUrl = obj.optString("url").trim()
            if (!mediaUrl.startsWith("https://", ignoreCase = true)) continue
            val size = obj.optLong("size_bytes", -1L).takeIf { it > 0L }
            val defaultMime = if (formatType == MediaFormatOptionType.AUDIO) "audio/mpeg" else "video/mp4"
            val mime = obj.optString("mime_type").trim().ifBlank { defaultMime }
            val fileName = obj.optString("file_name").trim().ifBlank { null }

            byType.putIfAbsent(
                formatType,
                MediaDownloadOption(
                    id = formatType.apiKey,
                    formatType = formatType,
                    mediaType = if (formatType == MediaFormatOptionType.AUDIO) {
                        SavedMediaType.AUDIO
                    } else {
                        SavedMediaType.VIDEO
                    },
                    url = mediaUrl,
                    mimeType = mime,
                    sizeBytes = size,
                    fileName = fileName
                )
            )
        }

        val ordered = allowedOrder.mapNotNull { byType[it] }
        if (ordered.isEmpty()) return null

        val primaryType = if (ordered.any { it.mediaType == SavedMediaType.VIDEO }) {
            SavedMediaType.VIDEO
        } else {
            SavedMediaType.AUDIO
        }

        return ResolvedMedia(
            sourceUrl = sourceUrl,
            contentType = primaryType,
            title = title,
            authorName = author,
            thumbnailUrl = thumbnail,
            options = ordered,
            isFromAuthorizedApi = true
        )
    }
}
