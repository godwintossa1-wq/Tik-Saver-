package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "downloads")
data class DownloadedVideo(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val fileName: String,
    val contentUri: String,
    val thumbnailPath: String? = null,
    val sourceUrl: String,
    val mimeType: String = "video/mp4",
    val sizeBytes: Long,
    val durationMs: Long? = null,
    val downloadedAt: Long = System.currentTimeMillis(),
    val mediaType: String = "VIDEO",
    val formatLabel: String? = null
)
