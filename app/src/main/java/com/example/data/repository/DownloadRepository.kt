package com.example.data.repository

import com.example.data.download.DownloadOutcome
import com.example.data.download.DownloadProgressUpdate
import com.example.data.download.MediaDownloadOption
import com.example.data.download.StorageStats
import com.example.data.download.ValidatedLink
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

    suspend fun resolveLink(
        validated: ValidatedLink,
        wifiOnly: Boolean
    ): DownloadOutcome = downloadManager.resolveMediaLink(validated, wifiOnly)

    suspend fun downloadOption(
        option: MediaDownloadOption,
        displayTitle: String,
        sourceUrl: String,
        wifiOnly: Boolean,
        extractMetadata: Boolean,
        itemIndex: Int = 1,
        totalItems: Int = 1,
        onProgress: (DownloadProgressUpdate) -> Unit
    ): DownloadOutcome {
        val outcome = downloadManager.downloadOption(
            option = option,
            displayTitle = displayTitle,
            sourceUrl = sourceUrl,
            wifiOnly = wifiOnly,
            extractMetadata = extractMetadata,
            itemIndex = itemIndex,
            totalItems = totalItems,
            onProgress = onProgress
        )
        if (outcome is DownloadOutcome.Saved) {
            val id = dao.insert(outcome.video)
            return DownloadOutcome.Saved(outcome.video.copy(id = id))
        }
        return outcome
    }

    suspend fun downloadPhotoBatch(
        options: List<MediaDownloadOption>,
        displayTitle: String,
        sourceUrl: String,
        wifiOnly: Boolean,
        extractMetadata: Boolean,
        onProgress: (DownloadProgressUpdate) -> Unit
    ): DownloadOutcome {
        val savedItems = mutableListOf<DownloadedVideo>()
        var failedCount = 0
        val total = options.size
        options.forEachIndexed { index, option ->
            val outcome = downloadOption(
                option = option.copy(imageIndex = option.imageIndex ?: (index + 1)),
                displayTitle = displayTitle,
                sourceUrl = sourceUrl,
                wifiOnly = wifiOnly,
                extractMetadata = extractMetadata,
                itemIndex = index + 1,
                totalItems = total,
                onProgress = onProgress
            )
            when (outcome) {
                is DownloadOutcome.Saved -> savedItems.add(outcome.video)
                DownloadOutcome.Cancelled -> return DownloadOutcome.Cancelled
                is DownloadOutcome.Error -> failedCount++
                else -> Unit
            }
        }
        return if (savedItems.isEmpty()) {
            DownloadOutcome.Error(com.example.R.string.error_download_failed)
        } else {
            DownloadOutcome.SavedBatch(savedItems, failedCount)
        }
    }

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
