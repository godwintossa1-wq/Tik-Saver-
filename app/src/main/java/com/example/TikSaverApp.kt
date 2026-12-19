package com.example

import android.app.Application
import com.example.data.download.VideoDownloadManager
import com.example.data.local.AppDatabase
import com.example.data.local.SettingsDataStore
import com.example.data.repository.DownloadRepository

class TikSaverApp : Application() {
    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }
    val settingsDataStore: SettingsDataStore by lazy { SettingsDataStore(this) }
    val downloadManager: VideoDownloadManager by lazy { VideoDownloadManager(this) }
    val downloadRepository: DownloadRepository by lazy {
        DownloadRepository(
            dao = database.downloadDao(),
            downloadManager = downloadManager
        )
    }
}
