package com.example.data.repository

import com.example.data.download.DownloadOutcome
import com.example.data.download.DownloadProgressUpdate
import com.example.data.download.StorageStats
import com.example.data.download.VideoDownloadManager
import com.example.data.local.DownloadDao
import com.example.data.model.DownloadedVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class DownloadRepository(
    private val dao: DownloadDao,
    private val downloadManager: VideoDownloadManager
) {
    val allDownloads: Flow<List<DownloadedVideo>> = dao.observeAll()
    val latestDownload: Flow<DownloadedVideo?> = dao.observeLatest()

    suspend fun downloadVideo(
        url: String,
        wifiOnly: Boolean,
        extractMetadata: Boolean,
        onProgress: (DownloadProgressUpdate) -> Unit
    ): DownloadOutcome {
        val outcome = downloadManager.downloadAuthorizedVideo(
            url = url,
            wifiOnly = wifiOnly,
            extractMetadata = extractMetadata,
            onProgress = onProgress
        )
        if (outcome is DownloadOutcome.Saved) {
            val id = dao.insert(outcome.video)
            return DownloadOutcome.Saved(outcome.video.copy(id = id))
        }
        return outcome
    }

    suspend fun checkTikTokLink(url: String, wifiOnly: Boolean): DownloadOutcome =
        downloadManager.fetchTikTokOEmbed(url = url, wifiOnly = wifiOnly)

    fun cancelActiveDownload() {
        downloadManager.cancelActiveDownload()
    }

    suspend fun deleteDownload(video: DownloadedVideo, deleteFile: Boolean = true) =
        withContext(Dispatchers.IO) {
            if (deleteFile) {
                downloadManager.deleteStoredFile(video)
            }
            dao.deleteById(video.id)
        }

    suspend fun clearHistory(deleteFiles: Boolean) = withContext(Dispatchers.IO) {
        if (deleteFiles) {
            dao.getAll().forEach { video ->
                downloadManager.deleteStoredFile(video)
            }
        }
        dao.deleteAll()
    }

    suspend fun verifyFileExists(video: DownloadedVideo): Boolean =
        withContext(Dispatchers.IO) {
            downloadManager.doesFileExist(video)
        }

    suspend fun computeStorageStats(): StorageStats = withContext(Dispatchers.IO) {
        downloadManager.computeStorageStats(dao.getAll())
    }
}
