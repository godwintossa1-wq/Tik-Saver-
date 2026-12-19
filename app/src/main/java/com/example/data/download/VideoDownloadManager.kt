package com.example.data.download

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.example.R
import com.example.data.model.DownloadedVideo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

sealed interface DownloadOutcome {
    data class Resolved(val media: ResolvedMedia) : DownloadOutcome
    data class Saved(val video: DownloadedVideo) : DownloadOutcome
    data class SavedBatch(val items: List<DownloadedVideo>, val failedCount: Int) : DownloadOutcome
    data class TikTokInfo(val metadata: TikTokPostMetadata) : DownloadOutcome
    data class Error(
        val messageRes: Int,
        val formatArg: Int? = null,
        val detail: String? = null
    ) : DownloadOutcome
    data object Cancelled : DownloadOutcome
}

data class DownloadProgressUpdate(
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val currentItemIndex: Int = 1,
    val totalItems: Int = 1
) {
    val fraction: Float?
        get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null
}

data class StorageStats(
    val savedCount: Int = 0,
    val savedBytes: Long = 0L,
    val deviceFreeBytes: Long = 0L,
    val deviceTotalBytes: Long = 0L
)

class VideoDownloadManager(private val context: Context) {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val activeCall = AtomicReference<Call?>(null)

    fun cancelActiveDownload() {
        activeCall.getAndSet(null)?.cancel()
    }

    fun isAuthorizedResolverConfigured(): Boolean {
        val base = BuildConfig.MEDIA_API_BASE_URL.trim()
        return base.startsWith("https://", ignoreCase = true)
    }

    fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun isWifiConnected(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    suspend fun resolveMediaLink(
        validated: ValidatedLink,
        wifiOnly: Boolean
    ): DownloadOutcome = withContext(Dispatchers.IO) {
        val url = validated.normalizedUrl
            ?: return@withContext DownloadOutcome.Error(R.string.error_invalid_url)

        if (!url.startsWith("https://", ignoreCase = true)) {
            return@withContext DownloadOutcome.Error(R.string.error_insecure_url)
        }
        if (!isNetworkAvailable()) {
            return@withContext DownloadOutcome.Error(R.string.error_no_network)
        }
        if (wifiOnly && !isWifiConnected()) {
            return@withContext DownloadOutcome.Error(R.string.error_wifi_only)
        }

        if (validated.isTikTokPage) {
            if (isAuthorizedResolverConfigured()) {
                val apiOutcome = resolveViaAuthorizedApi(url)
                if (apiOutcome is DownloadOutcome.Resolved || apiOutcome is DownloadOutcome.Cancelled) {
                    return@withContext apiOutcome
                }
            }
            return@withContext fetchTikTokOEmbed(
                url = url,
                isPhotoHint = validated.kind == LinkKind.TIKTOK_PHOTO_PAGE
            )
        }

        return@withContext probeDirectMedia(url)
    }

    private suspend fun resolveViaAuthorizedApi(url: String): DownloadOutcome =
        withContext(Dispatchers.IO) {
            val base = BuildConfig.MEDIA_API_BASE_URL.trim().trimEnd('/')
            val encoded = URLEncoder.encode(url, "UTF-8")
            val endpoint = "$base/resolve?url=$encoded"

            try {
                val request = Request.Builder()
                    .url(endpoint)
                    .header("User-Agent", "TikSaver/${BuildConfig.VERSION_NAME} (Android)")
                    .header("Accept", "application/json")
                    .get()
                    .build()

                val call = client.newCall(request)
                activeCall.set(call)
                call.execute().use { response ->
                    activeCall.compareAndSet(call, null)
                    if (!response.request.url.isHttps) {
                        return@withContext DownloadOutcome.Error(R.string.error_insecure_url)
                    }
                    if (!response.isSuccessful) {
                        return@withContext DownloadOutcome.Error(
                            messageRes = R.string.error_http_failed,
                            formatArg = response.code
                        )
                    }
                    val body = response.body?.string().orEmpty()
                    val parsed = MediaResolverParser.parseAuthorizedResponse(url, body)
                        ?: return@withContext DownloadOutcome.Error(R.string.error_resolver_invalid_response)

                    // Enrich any option missing a real file size via actual HTTPS HEAD requests
                    val enrichedOptions = parsed.options.map { option ->
                        if (option.sizeBytes != null && option.sizeBytes > 0L) {
                            option
                        } else {
                            val probedSize = probeContentLength(option.url)
                            option.copy(sizeBytes = probedSize)
                        }
                    }

                    DownloadOutcome.Resolved(parsed.copy(options = enrichedOptions))
                }
            } catch (e: CancellationException) {
                activeCall.set(null)
                throw e
            } catch (_: Exception) {
                val wasCancelled = activeCall.get()?.isCanceled() == true
                activeCall.set(null)
                if (wasCancelled) {
                    DownloadOutcome.Cancelled
                } else {
                    DownloadOutcome.Error(R.string.error_resolver_unreachable)
                }
            }
        }

    private fun probeContentLength(url: String): Long? {
        if (!url.startsWith("https://", ignoreCase = true)) return null
        return try {
            val headReq = Request.Builder()
                .url(url)
                .header("User-Agent", "TikSaver/${BuildConfig.VERSION_NAME} (Android)")
                .head()
                .build()
            client.newCall(headReq).execute().use { resp ->
                if (!resp.isSuccessful || !resp.request.url.isHttps) return null
                val len = resp.header("Content-Length")?.toLongOrNull()
                if (len != null && len > 0L) return len
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun fetchTikTokOEmbed(
        url: String,
        isPhotoHint: Boolean
    ): DownloadOutcome = withContext(Dispatchers.IO) {
        try {
            val encoded = URLEncoder.encode(url, "UTF-8")
            val oembedUrl = "https://www.tiktok.com/oembed?url=$encoded"
            val request = Request.Builder()
                .url(oembedUrl)
                .header("User-Agent", "TikSaver/${BuildConfig.VERSION_NAME} (Android)")
                .get()
                .build()

            val call = client.newCall(request)
            activeCall.set(call)
            call.execute().use { response ->
                activeCall.compareAndSet(call, null)
                if (!response.isSuccessful) {
                    return@withContext DownloadOutcome.Error(R.string.error_tiktok_unavailable)
                }
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) {
                    return@withContext DownloadOutcome.Error(R.string.error_tiktok_unavailable)
                }
                val json = JSONObject(body)
                val title = json.optString("title").trim()
                    .ifBlank { if (isPhotoHint) "TikTok photo post" else "TikTok video" }
                val author = json.optString("author_name").trim().ifBlank { "Creator" }
                val authorUrl = json.optString("author_url").trim().ifBlank { null }
                val thumbUrl = json.optString("thumbnail_url").trim()
                    .takeIf { it.startsWith("https://", ignoreCase = true) }
                val embedType = json.optString("type").trim().lowercase(Locale.ROOT)
                val isPhoto = isPhotoHint || embedType == "photo"

                DownloadOutcome.TikTokInfo(
                    TikTokPostMetadata(
                        title = title,
                        authorName = author,
                        authorUrl = authorUrl,
                        thumbnailUrl = thumbUrl,
                        sourceUrl = url,
                        isPhotoPost = isPhoto,
                        resolverConfigured = isAuthorizedResolverConfigured()
                    )
                )
            }
        } catch (e: CancellationException) {
            activeCall.set(null)
            throw e
        } catch (_: Exception) {
            activeCall.set(null)
            DownloadOutcome.Error(R.string.error_tiktok_unavailable)
        }
    }

    private suspend fun probeDirectMedia(url: String): DownloadOutcome =
        withContext(Dispatchers.IO) {
            try {
                var contentType = ""
                var contentLength: Long? = null
                var contentDisposition: String? = null
                var finalUrl = url

                val headReq = Request.Builder()
                    .url(url)
                    .header("User-Agent", "TikSaver/${BuildConfig.VERSION_NAME} (Android)")
                    .head()
                    .build()

                val headCall = client.newCall(headReq)
                activeCall.set(headCall)

                var headSucceeded = false
                try {
                    headCall.execute().use { resp ->
                        activeCall.compareAndSet(headCall, null)
                        if (!resp.request.url.isHttps) {
                            return@withContext DownloadOutcome.Error(R.string.error_insecure_url)
                        }
                        if (resp.isSuccessful) {
                            headSucceeded = true
                            finalUrl = resp.request.url.toString()
                            contentType = resp.header("Content-Type")
                                ?.substringBefore(';')
                                ?.trim()
                                ?.lowercase(Locale.ROOT)
                                .orEmpty()
                            contentLength = resp.header("Content-Length")
                                ?.toLongOrNull()
                                ?.takeIf { it > 0L }
                            contentDisposition = resp.header("Content-Disposition")
                        } else if (resp.code == 404 || resp.code == 403 || resp.code == 401) {
                            return@withContext DownloadOutcome.Error(
                                messageRes = R.string.error_http_failed,
                                formatArg = resp.code
                            )
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    activeCall.compareAndSet(headCall, null)
                }

                // Fallback to 1-byte range GET if server rejected HEAD or omitted size
                if (!headSucceeded || contentType.isBlank() || contentLength == null) {
                    val rangeReq = Request.Builder()
                        .url(finalUrl)
                        .header("User-Agent", "TikSaver/${BuildConfig.VERSION_NAME} (Android)")
                        .header("Range", "bytes=0-0")
                        .get()
                        .build()
                    val rangeCall = client.newCall(rangeReq)
                    activeCall.set(rangeCall)
                    rangeCall.execute().use { resp ->
                        activeCall.compareAndSet(rangeCall, null)
                        if (!resp.request.url.isHttps) {
                            return@withContext DownloadOutcome.Error(R.string.error_insecure_url)
                        }
                        if (!resp.isSuccessful && resp.code != 206) {
                            return@withContext DownloadOutcome.Error(
                                messageRes = R.string.error_http_failed,
                                formatArg = resp.code
                            )
                        }
                        finalUrl = resp.request.url.toString()
                        val ct = resp.header("Content-Type")
                            ?.substringBefore(';')
                            ?.trim()
                            ?.lowercase(Locale.ROOT)
                            .orEmpty()
                        if (ct.isNotBlank()) contentType = ct
                        if (contentDisposition.isNullOrBlank()) {
                            contentDisposition = resp.header("Content-Disposition")
                        }
                        val rangeTotal = resp.header("Content-Range")
                            ?.substringAfter('/')
                            ?.trim()
                            ?.toLongOrNull()
                            ?.takeIf { it > 0L }
                        val lenHeader = resp.header("Content-Length")
                            ?.toLongOrNull()
                            ?.takeIf { it > 0L && resp.code != 206 }
                        if (rangeTotal != null) {
                            contentLength = rangeTotal
                        } else if (lenHeader != null) {
                            contentLength = lenHeader
                        }
                    }
                }

                val pathLower = finalUrl.substringBefore('?').lowercase(Locale.ROOT)
                val mediaType = classifyMimeOrPath(contentType, pathLower)
                    ?: return@withContext DownloadOutcome.Error(R.string.error_not_video)

                val resolvedMime = when {
                    contentType.startsWith("video/") ||
                        contentType.startsWith("audio/") ||
                        contentType.startsWith("image/") -> contentType
                    else -> guessMime(pathLower, mediaType)
                }

                val baseName = LinkValidator.deriveBaseName(finalUrl, contentDisposition)
                val prettyTitle = baseName.replace('_', ' ').replaceFirstChar {
                    if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString()
                }
                val ext = extensionFromMime(resolvedMime, mediaType)
                val fileName = "${baseName}.$ext"

                val formatType = when (mediaType) {
                    SavedMediaType.PHOTO -> MediaFormatOptionType.PHOTO_HD_NO_WATERMARK
                    SavedMediaType.AUDIO -> MediaFormatOptionType.AUDIO
                    SavedMediaType.VIDEO -> MediaFormatOptionType.HD_NO_WATERMARK
                }

                val option = MediaDownloadOption(
                    id = formatType.apiKey,
                    formatType = formatType,
                    mediaType = mediaType,
                    url = finalUrl,
                    mimeType = resolvedMime,
                    sizeBytes = contentLength,
                    fileName = fileName,
                    previewUrl = if (mediaType == SavedMediaType.PHOTO) finalUrl else null
                )

                DownloadOutcome.Resolved(
                    ResolvedMedia(
                        sourceUrl = url,
                        contentType = mediaType,
                        title = prettyTitle,
                        authorName = null,
                        thumbnailUrl = if (mediaType == SavedMediaType.PHOTO) finalUrl else null,
                        options = listOf(option),
                        isFromAuthorizedApi = false
                    )
                )
            } catch (e: CancellationException) {
                activeCall.set(null)
                throw e
            } catch (_: Exception) {
                val wasCancelled = activeCall.get()?.isCanceled() == true
                activeCall.set(null)
                if (wasCancelled) {
                    DownloadOutcome.Cancelled
                } else {
                    DownloadOutcome.Error(R.string.error_not_video)
                }
            }
        }

    suspend fun downloadOption(
        option: MediaDownloadOption,
        displayTitle: String,
        sourceUrl: String,
        wifiOnly: Boolean,
        extractMetadata: Boolean,
        itemIndex: Int = 1,
        totalItems: Int = 1,
        onProgress: (DownloadProgressUpdate) -> Unit
    ): DownloadOutcome = withContext(Dispatchers.IO) {
        if (!option.url.startsWith("https://", ignoreCase = true)) {
            return@withContext DownloadOutcome.Error(R.string.error_insecure_url)
        }
        if (!isNetworkAvailable()) {
            return@withContext DownloadOutcome.Error(R.string.error_no_network)
        }
        if (wifiOnly && !isWifiConnected()) {
            return@withContext DownloadOutcome.Error(R.string.error_wifi_only)
        }

        var pendingMediaUri: Uri? = null
        var legacyFile: File? = null

        try {
            val request = Request.Builder()
                .url(option.url)
                .header("User-Agent", "TikSaver/${BuildConfig.VERSION_NAME} (Android)")
                .get()
                .build()

            val call = client.newCall(request)
            activeCall.set(call)

            call.execute().use { response ->
                if (!response.isSuccessful) {
                    activeCall.compareAndSet(call, null)
                    return@withContext DownloadOutcome.Error(
                        messageRes = R.string.error_http_failed,
                        formatArg = response.code
                    )
                }

                if (!response.request.url.isHttps) {
                    activeCall.compareAndSet(call, null)
                    return@withContext DownloadOutcome.Error(R.string.error_insecure_url)
                }

                val body = response.body
                    ?: return@withContext DownloadOutcome.Error(R.string.error_not_video)

                val headerMime = response.header("Content-Type")
                    ?.substringBefore(';')
                    ?.trim()
                    ?.lowercase(Locale.ROOT)
                    .orEmpty()

                val pathLower = response.request.url.encodedPath.lowercase(Locale.ROOT)
                val classified = classifyMimeOrPath(headerMime, pathLower)
                if (headerMime == "text/html" || headerMime == "application/json" ||
                    (classified == null && option.mediaType == SavedMediaType.VIDEO && !headerMime.startsWith("video/"))
                ) {
                    activeCall.compareAndSet(call, null)
                    return@withContext DownloadOutcome.Error(R.string.error_not_video)
                }

                val effectiveMediaType = classified ?: option.mediaType
                val resolvedMime = when {
                    headerMime.startsWith("video/") ||
                        headerMime.startsWith("audio/") ||
                        headerMime.startsWith("image/") -> headerMime
                    option.mimeType.isNotBlank() -> option.mimeType
                    else -> guessMime(pathLower, effectiveMediaType)
                }

                val extension = extensionFromMime(resolvedMime, effectiveMediaType)
                val rawBase = option.fileName?.substringBeforeLast('.')
                    ?: LinkValidator.deriveBaseName(
                        url = response.request.url.toString(),
                        contentDisposition = response.header("Content-Disposition")
                    )
                val safeBase = LinkValidator.sanitizeFileName(rawBase)
                val suffix = if (option.imageIndex != null) "_${option.imageIndex}" else ""
                val fileName = "${safeBase}${suffix}_${System.currentTimeMillis() % 10000}.$extension"
                val totalBytes = body.contentLength().takeIf { it > 0L } ?: (option.sizeBytes ?: -1L)

                val (savedUri, outputStream, createdLegacy) = openDestinationStream(
                    mediaType = effectiveMediaType,
                    fileName = fileName,
                    mimeType = resolvedMime
                ) ?: return@withContext DownloadOutcome.Error(R.string.error_storage_write_failed)

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    pendingMediaUri = savedUri
                } else {
                    legacyFile = createdLegacy
                }

                var downloaded = 0L
                val buffer = ByteArray(16 * 1024)
                var lastEmitTime = 0L

                body.byteStream().use { input ->
                    outputStream.use { out ->
                        while (true) {
                            ensureActive()
                            if (call.isCanceled()) {
                                throw CancellationException("Cancelled by user")
                            }
                            val read = input.read(buffer)
                            if (read == -1) break
                            out.write(buffer, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastEmitTime >= 75L) {
                                lastEmitTime = now
                                onProgress(
                                    DownloadProgressUpdate(
                                        bytesDownloaded = downloaded,
                                        totalBytes = totalBytes,
                                        currentItemIndex = itemIndex,
                                        totalItems = totalItems
                                    )
                                )
                            }
                        }
                        out.flush()
                    }
                }

                if (downloaded <= 0L) {
                    cleanupPartialFile(pendingMediaUri, legacyFile)
                    activeCall.compareAndSet(call, null)
                    return@withContext DownloadOutcome.Error(R.string.error_not_video)
                }

                onProgress(
                    DownloadProgressUpdate(
                        bytesDownloaded = downloaded,
                        totalBytes = totalBytes.takeIf { it > 0L } ?: downloaded,
                        currentItemIndex = itemIndex,
                        totalItems = totalItems
                    )
                )

                finalizePendingMediaStore(effectiveMediaType, pendingMediaUri)

                val meta = if (extractMetadata) {
                    extractMediaMetadata(
                        mediaType = effectiveMediaType,
                        uri = savedUri,
                        legacyFile = legacyFile,
                        fallbackTitle = displayTitle
                    )
                } else {
                    ExtractedMediaMeta(title = displayTitle, durationMs = null, thumbPath = null)
                }

                val itemTitle = if (option.imageIndex != null && totalItems > 1) {
                    "${meta.title} (${option.imageIndex}/$totalItems)"
                } else {
                    meta.title
                }

                val record = DownloadedVideo(
                    title = itemTitle,
                    fileName = fileName,
                    contentUri = savedUri.toString(),
                    thumbnailPath = meta.thumbPath,
                    sourceUrl = sourceUrl,
                    mimeType = resolvedMime,
                    sizeBytes = downloaded,
                    durationMs = meta.durationMs,
                    downloadedAt = System.currentTimeMillis(),
                    mediaType = effectiveMediaType.key,
                    formatLabel = option.formatType.displayLabel
                )
                activeCall.compareAndSet(call, null)
                DownloadOutcome.Saved(record)
            }
        } catch (_: CancellationException) {
            cleanupPartialFile(pendingMediaUri, legacyFile)
            activeCall.set(null)
            DownloadOutcome.Cancelled
        } catch (e: Exception) {
            val wasCancelled = activeCall.get()?.isCanceled() == true ||
                e.message?.contains("Canceled", ignoreCase = true) == true
            cleanupPartialFile(pendingMediaUri, legacyFile)
            activeCall.set(null)
            if (wasCancelled) {
                DownloadOutcome.Cancelled
            } else {
                DownloadOutcome.Error(
                    messageRes = R.string.error_download_failed,
                    detail = e.localizedMessage
                )
            }
        }
    }

    private data class StreamDestination(
        val uri: Uri,
        val outputStream: OutputStream,
        val legacyFile: File?
    )

    private fun openDestinationStream(
        mediaType: SavedMediaType,
        fileName: String,
        mimeType: String
    ): StreamDestination? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val collectionUri: Uri
                val relativePath: String
                val values = ContentValues()

                when (mediaType) {
                    SavedMediaType.VIDEO -> {
                        collectionUri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                        relativePath = "${Environment.DIRECTORY_MOVIES}/TikSaver"
                        values.put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                        values.put(MediaStore.Video.Media.MIME_TYPE, mimeType)
                        values.put(MediaStore.Video.Media.RELATIVE_PATH, relativePath)
                        values.put(MediaStore.Video.Media.IS_PENDING, 1)
                    }
                    SavedMediaType.AUDIO -> {
                        collectionUri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                        relativePath = "${Environment.DIRECTORY_MUSIC}/TikSaver"
                        values.put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                        values.put(MediaStore.Audio.Media.MIME_TYPE, mimeType)
                        values.put(MediaStore.Audio.Media.RELATIVE_PATH, relativePath)
                        values.put(MediaStore.Audio.Media.IS_PENDING, 1)
                    }
                    SavedMediaType.PHOTO -> {
                        collectionUri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                        relativePath = "${Environment.DIRECTORY_PICTURES}/TikSaver"
                        values.put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                        values.put(MediaStore.Images.Media.MIME_TYPE, mimeType)
                        values.put(MediaStore.Images.Media.RELATIVE_PATH, relativePath)
                        values.put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                }

                val inserted = resolver.insert(collectionUri, values) ?: return null
                val out = resolver.openOutputStream(inserted) ?: run {
                    resolver.delete(inserted, null, null)
                    return null
                }
                StreamDestination(inserted, out, null)
            } else {
                val envDir = when (mediaType) {
                    SavedMediaType.VIDEO -> Environment.DIRECTORY_MOVIES
                    SavedMediaType.AUDIO -> Environment.DIRECTORY_MUSIC
                    SavedMediaType.PHOTO -> Environment.DIRECTORY_PICTURES
                }
                val dir = File(context.getExternalFilesDir(envDir), "TikSaver")
                if (!dir.exists()) dir.mkdirs()
                val file = File(dir, fileName)
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file
                )
                StreamDestination(uri, FileOutputStream(file), file)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun finalizePendingMediaStore(mediaType: SavedMediaType, mediaUri: Uri?) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || mediaUri == null) return
        val values = ContentValues().apply {
            when (mediaType) {
                SavedMediaType.VIDEO -> put(MediaStore.Video.Media.IS_PENDING, 0)
                SavedMediaType.AUDIO -> put(MediaStore.Audio.Media.IS_PENDING, 0)
                SavedMediaType.PHOTO -> put(MediaStore.Images.Media.IS_PENDING, 0)
            }
        }
        try {
            context.contentResolver.update(mediaUri, values, null, null)
        } catch (_: Exception) {
        }
    }

    private fun cleanupPartialFile(mediaUri: Uri?, legacyFile: File?) {
        try {
            if (mediaUri != null) {
                context.contentResolver.delete(mediaUri, null, null)
            }
        } catch (_: Exception) {
        }
        try {
            if (legacyFile != null && legacyFile.exists()) {
                legacyFile.delete()
            }
        } catch (_: Exception) {
        }
    }

    private data class ExtractedMediaMeta(
        val title: String,
        val durationMs: Long?,
        val thumbPath: String?
    )

    private fun extractMediaMetadata(
        mediaType: SavedMediaType,
        uri: Uri,
        legacyFile: File?,
        fallbackTitle: String
    ): ExtractedMediaMeta {
        if (mediaType == SavedMediaType.PHOTO) {
            return ExtractedMediaMeta(
                title = fallbackTitle,
                durationMs = null,
                thumbPath = null
            )
        }
        val retriever = MediaMetadataRetriever()
        return try {
            if (legacyFile != null && legacyFile.exists()) {
                retriever.setDataSource(legacyFile.absolutePath)
            } else {
                retriever.setDataSource(context, uri)
            }
            val embeddedTitle = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.trim()
                ?.takeIf { it.isNotBlank() }
            val durationMs = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()

            val thumbPath = if (mediaType == SavedMediaType.VIDEO) {
                val frame = retriever.getFrameAtTime(
                    1_000_000L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                ) ?: retriever.getFrameAtTime(0L)
                frame?.let { saveThumbnail(it) }
            } else {
                null
            }

            ExtractedMediaMeta(
                title = embeddedTitle ?: fallbackTitle,
                durationMs = durationMs,
                thumbPath = thumbPath
            )
        } catch (_: Exception) {
            ExtractedMediaMeta(title = fallbackTitle, durationMs = null, thumbPath = null)
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun saveThumbnail(bitmap: Bitmap): String? {
        return try {
            val thumbsDir = File(context.cacheDir, "thumbs")
            if (!thumbsDir.exists()) thumbsDir.mkdirs()
            val file = File(thumbsDir, "thumb_${System.currentTimeMillis()}.jpg")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
            }
            file.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    fun deleteStoredFile(video: DownloadedVideo) {
        try {
            val uri = Uri.parse(video.contentUri)
            if (uri.scheme == "content") {
                context.contentResolver.delete(uri, null, null)
            } else if (uri.scheme == "file" && uri.path != null) {
                File(uri.path!!).delete()
            }
        } catch (_: Exception) {
        }
        try {
            video.thumbnailPath?.let { path ->
                val thumb = File(path)
                if (thumb.exists()) thumb.delete()
            }
        } catch (_: Exception) {
        }
    }

    fun doesFileExist(video: DownloadedVideo): Boolean {
        return try {
            val uri = Uri.parse(video.contentUri)
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
        } catch (_: Exception) {
            false
        }
    }

    fun computeStorageStats(videos: List<DownloadedVideo>): StorageStats {
        val totalSavedBytes = videos.sumOf { it.sizeBytes.coerceAtLeast(0L) }
        var freeBytes = 0L
        var totalBytes = 0L
        try {
            val path = Environment.getDataDirectory()
            val stat = StatFs(path.path)
            freeBytes = stat.availableBytes
            totalBytes = stat.totalBytes
        } catch (_: Exception) {
        }
        return StorageStats(
            savedCount = videos.size,
            savedBytes = totalSavedBytes,
            deviceFreeBytes = freeBytes,
            deviceTotalBytes = totalBytes
        )
    }

    private fun classifyMimeOrPath(mime: String, pathLower: String): SavedMediaType? = when {
        mime.startsWith("video/") -> SavedMediaType.VIDEO
        mime.startsWith("audio/") -> SavedMediaType.AUDIO
        mime.startsWith("image/") -> SavedMediaType.PHOTO
        listOf(".mp4", ".mov", ".m4v", ".webm", ".mkv", ".3gp").any { pathLower.endsWith(it) } ->
            SavedMediaType.VIDEO
        listOf(".mp3", ".m4a", ".aac", ".wav", ".ogg", ".opus", ".flac").any { pathLower.endsWith(it) } ->
            SavedMediaType.AUDIO
        listOf(".jpg", ".jpeg", ".png", ".webp").any { pathLower.endsWith(it) } ->
            SavedMediaType.PHOTO
        else -> null
    }

    private fun guessMime(pathLower: String, mediaType: SavedMediaType): String = when (mediaType) {
        SavedMediaType.VIDEO -> when {
            pathLower.endsWith(".webm") -> "video/webm"
            pathLower.endsWith(".mov") -> "video/quicktime"
            pathLower.endsWith(".mkv") -> "video/x-matroska"
            pathLower.endsWith(".3gp") -> "video/3gpp"
            else -> "video/mp4"
        }
        SavedMediaType.AUDIO -> when {
            pathLower.endsWith(".m4a") -> "audio/mp4"
            pathLower.endsWith(".aac") -> "audio/aac"
            pathLower.endsWith(".wav") -> "audio/wav"
            pathLower.endsWith(".ogg") || pathLower.endsWith(".opus") -> "audio/ogg"
            pathLower.endsWith(".flac") -> "audio/flac"
            else -> "audio/mpeg"
        }
        SavedMediaType.PHOTO -> when {
            pathLower.endsWith(".png") -> "image/png"
            pathLower.endsWith(".webp") -> "image/webp"
            else -> "image/jpeg"
        }
    }

    private fun extensionFromMime(mime: String, mediaType: SavedMediaType): String = when (mediaType) {
        SavedMediaType.VIDEO -> when (mime) {
            "video/webm" -> "webm"
            "video/quicktime" -> "mov"
            "video/x-matroska" -> "mkv"
            "video/3gpp" -> "3gp"
            else -> "mp4"
        }
        SavedMediaType.AUDIO -> when (mime) {
            "audio/mp4" -> "m4a"
            "audio/aac" -> "aac"
            "audio/wav" -> "wav"
            "audio/ogg" -> "ogg"
            "audio/flac" -> "flac"
            else -> "mp3"
        }
        SavedMediaType.PHOTO -> when (mime) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            else -> "jpg"
        }
    }
}
