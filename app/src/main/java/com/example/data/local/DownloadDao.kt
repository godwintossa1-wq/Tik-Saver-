package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.model.DownloadedVideo
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY downloadedAt DESC")
    fun observeAll(): Flow<List<DownloadedVideo>>

    @Query("SELECT * FROM downloads ORDER BY downloadedAt DESC")
    suspend fun getAll(): List<DownloadedVideo>

    @Query("SELECT * FROM downloads ORDER BY downloadedAt DESC LIMIT 1")
    fun observeLatest(): Flow<DownloadedVideo?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(video: DownloadedVideo): Long

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM downloads")
    suspend fun deleteAll()
}
