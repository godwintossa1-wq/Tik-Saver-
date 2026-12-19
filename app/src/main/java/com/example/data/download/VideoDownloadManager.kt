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

data class TikTokPostMetadata(
    val title: String,
    val authorName: String,
    val authorUrl: String?,
    val thumbnailUrl: String?,
    val sourceUrl: String
)

sealed interface DownloadOutcome {
    data class Saved(val video: DownloadedVideo) : DownloadOutcome
    data class TikTokInfo(val metadata: TikTokPostMetadata) : DownloadOutcome
    data class Error(val messageRes: Int, val formatArg: Int? = null, val detail: String? = null) : DownloadOutcome
    data object Cancelled : DownloadOutcome
}

data class DownloadProgressUpdate(
    val bytesDownloaded: Long,
    val totalBytes: Long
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

    suspend fun fetchTikTokOEmbed(url: String, wifiOnly: Boolean): DownloadOutcome =
        withContext(Dispatchers.IO) {
            if (!isNetworkAvailable()) {
                return@withContext DownloadOutcome.Error(R.string.error_no_network)
            }
            if (wifiOnly && !isWifiConnected()) {
                return@withContext DownloadOutcome.Error(R.string.error_wifi_only)
            }
            try {
                val encoded = URLEncoder.encode(url, "UTF-8")
                val oembedUrl = "https://www.tiktok.com/oembed?url=$encoded"
                val request = Request.Builder()
                    .url(oembedUrl)
                    .header("User-Agent", "TikSaver/1.0 (Android)")
                    .get()
                    .build()

                val call = client.newCall(request)
                activeCall.set(call)
                call.execute().use { response ->
                    activeCall.compareAndSet(call, null)
                    if (!response.isSuccessful) {
                        return@withContext DownloadOutcome.Error(
                            R.string.error_tiktok_unavailable
                        )
                    }
                    val body = response.body?.string().orEmpty()
                    if (body.isBlank()) {
                        return@withContext DownloadOutcome.Error(R.string.error_tiktok_unavailable)
                    }
                    val json = JSONObject(body)
                    val title = json.optString("title").trim()
                        .ifBlank { "TikTok video" }
                    val author = json.optString("author_name").trim()
                        .ifBlank { "Creator" }
                    val authorUrl = json.optString("author_url").trim().ifBlank { null }
                    val thumbUrl = json.optString("thumbnail_url").trim().ifBlank { null }
                    DownloadOutcome.TikTokInfo(
                        TikTokPostMetadata(
                            title = title,
                            authorName = author,
                            authorUrl = authorUrl,
                            thumbnailUrl = thumbUrl,
                            sourceUrl = url
                        )
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                activeCall.set(null)
                DownloadOutcome.Error(R.string.error_tiktok_unavailable)
            }
        }

    suspend fun downloadAuthorizedVideo(
        url: String,
        wifiOnly: Boolean,
        extractMetadata: Boolean,
        onProgress: (DownloadProgressUpdate) -> Unit
    ): DownloadOutcome = withContext(Dispatchers.IO) {
        if (!url.startsWith("https://", ignoreCase = true)) {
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
                .url(url)
                .header("User-Agent", "TikSaver/1.0 (Android)")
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

                // Ensure redirects stayed on HTTPS
                if (!response.request.url.isHttps) {
                    activeCall.compareAndSet(call, null)
                    return@withContext DownloadOutcome.Error(R.string.error_insecure_url)
                }

                val body = response.body
                    ?: return@withContext DownloadOutcome.Error(R.string.error_not_video)

                val contentType = response.header("Content-Type")
                    ?.substringBefore(';')
                    ?.trim()
                    ?.lowercase(Locale.ROOT)
                    .orEmpty()

                val isVideoMime = contentType.startsWith("video/")
                val pathLower = response.request.url.encodedPath.lowercase(Locale.ROOT)
                val looksLikeVideoExt = listOf(".mp4", ".mov", ".m4v", ".webm", ".mkv", ".3gp")
                    .any { pathLower.endsWith(it) }

                if (!isVideoMime && !(contentType == "application/octet-stream" && looksLikeVideoExt)) {
                    activeCall.compareAndSet(call, null)
                    return@withContext DownloadOutcome.Error(R.string.error_not_video)
                }

                val resolvedMime = if (isVideoMime) contentType else guessMimeFromPath(pathLower)
                val extension = extensionFromMime(resolvedMime)
                val baseName = LinkValidator.deriveBaseName(
                    url = response.request.url.toString(),
                    contentDisposition = response.header("Content-Disposition")
                )
                val fileName = "${baseName}_${System.currentTimeMillis() % 10000}.$extension"
                val totalBytes = body.contentLength()

                val savedUri: Uri
                val outputStream: OutputStream

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                        put(MediaStore.Video.Media.MIME_TYPE, resolvedMime)
                        put(
                            MediaStore.Video.Media.RELATIVE_PATH,
                            "${Environment.DIRECTORY_MOVIES}/TikSaver"
                        )
                        put(MediaStore.Video.Media.IS_PENDING, 1)
                    }
                    val resolver = context.contentResolver
                    val inserted = resolver.insert(
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                        values
                    ) ?: return@withContext DownloadOutcome.Error(R.string.error_not_video)
                    pendingMediaUri = inserted
                    savedUri = inserted
                    outputStream = resolver.openOutputStream(inserted)
                        ?: return@withContext DownloadOutcome.Error(R.string.error_not_video)
                } else {
                    val moviesDir = File(
                        context.getExternalFilesDir(Environment.DIRECTORY_MOVIES),
                        "TikSaver"
                    )
                    if (!moviesDir.exists()) moviesDir.mkdirs()
                    val file = File(moviesDir, fileName)
                    legacyFile = file
                    savedUri = FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        file
                    )
                    outputStream = FileOutputStream(file)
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
                            if (now - lastEmitTime >= 80L || read == -1) {
                                lastEmitTime = now
                                onProgress(DownloadProgressUpdate(downloaded, totalBytes))
                            }
                        }
                        out.flush()
                    }
                }
                onProgress(DownloadProgressUpdate(downloaded, totalBytes))

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && pendingMediaUri != null) {
                    val completeValues = ContentValues().apply {
                        put(MediaStore.Video.Media.IS_PENDING, 0)
                    }
                    context.contentResolver.update(pendingMediaUri!!, completeValues, null, null)
                }

                val meta = if (extractMetadata) {
                    extractVideoMetadata(savedUri, legacyFile, baseName)
                } else {
                    ExtractedVideoMeta(title = baseName.replace('_', ' '), durationMs = null, thumbPath = null)
                }

                val record = DownloadedVideo(
                    title = meta.title,
                    fileName = fileName,
                    contentUri = savedUri.toString(),
                    thumbnailPath = meta.thumbPath,
                    sourceUrl = url,
                    mimeType = resolvedMime,
                    sizeBytes = downloaded,
                    durationMs = meta.durationMs,
                    downloadedAt = System.currentTimeMillis()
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
                    messageRes = R.string.error_not_video,
                    detail = e.localizedMessage
                )
            }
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

    private data class ExtractedVideoMeta(
        val title: String,
        val durationMs: Long?,
        val thumbPath: String?
    )

    private fun extractVideoMetadata(
        uri: Uri,
        legacyFile: File?,
        fallbackBaseName: String
    ): ExtractedVideoMeta {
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

            val frame = retriever.getFrameAtTime(
                1_000_000L,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC
            ) ?: retriever.getFrameAtTime(0L)

            val thumbPath = frame?.let { bmp -> saveThumbnail(bmp) }

            ExtractedVideoMeta(
                title = embeddedTitle ?: fallbackBaseName.replace('_', ' ').replaceFirstChar {
                    if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString()
                },
                durationMs = durationMs,
                thumbPath = thumbPath
            )
        } catch (_: Exception) {
            ExtractedVideoMeta(
                title = fallbackBaseName.replace('_', ' '),
                durationMs = null,
                thumbPath = null
            )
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

    private fun guessMimeFromPath(pathLower: String): String = when {
        pathLower.endsWith(".webm") -> "video/webm"
        pathLower.endsWith(".mov") -> "video/quicktime"
        pathLower.endsWith(".mkv") -> "video/x-matroska"
        pathLower.endsWith(".3gp") -> "video/3gpp"
        else -> "video/mp4"
    }

    private fun extensionFromMime(mime: String): String = when (mime) {
        "video/webm" -> "webm"
        "video/quicktime" -> "mov"
        "video/x-matroska" -> "mkv"
        "video/3gpp" -> "3gp"
        else -> "mp4"
    }
}
