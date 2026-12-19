package com.example

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.download.MediaFormatOptionType
import com.example.data.download.MediaResolverParser
import com.example.data.download.SavedMediaType
import com.example.data.local.AppDatabase
import com.example.data.model.DownloadedVideo
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `verify app identity and minimal permissions`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Tik Saver", context.getString(R.string.app_name))
        assertEquals("Shotblix", context.getString(R.string.developer_name))
        assertEquals("com.shotblix.tiksaver", context.packageName)
        assertEquals("bsbsgbsge@gmail.com", context.getString(R.string.support_email))
        assertEquals("@tpwxyzz", context.getString(R.string.telegram_handle))

        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )
        val perms = pkgInfo.requestedPermissions?.toSet().orEmpty()
        assertTrue(perms.contains("android.permission.INTERNET"))
        assertTrue(perms.contains("android.permission.ACCESS_NETWORK_STATE"))
        assertFalse(perms.contains("android.permission.READ_EXTERNAL_STORAGE"))
        assertFalse(perms.contains("android.permission.WRITE_EXTERNAL_STORAGE"))
        assertFalse(perms.contains("android.permission.READ_MEDIA_VIDEO"))
        assertFalse(perms.contains("android.permission.READ_MEDIA_IMAGES"))
        assertFalse(perms.contains("com.google.android.gms.permission.AD_ID"))
    }

    @Test
    fun `verify native ACTION_SEND share intent filter is registered`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "https://vm.tiktok.com/ZMExample/")
        }
        val matches = context.packageManager.queryIntentActivities(shareIntent, 0)
        assertTrue(
            "Expected Tik Saver to handle ACTION_SEND text/plain",
            matches.any { it.activityInfo.packageName == context.packageName }
        )
    }

    @Test
    fun `verify Room database inserts and deletes video audio and photo records`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.downloadDao()
            val videoId = dao.insert(
                DownloadedVideo(
                    title = "Sample Video",
                    fileName = "sample.mp4",
                    contentUri = "content://media/external/video/media/1",
                    sourceUrl = "https://cdn.example.com/sample.mp4",
                    mimeType = "video/mp4",
                    sizeBytes = 2048L,
                    mediaType = "VIDEO",
                    formatLabel = "HD No Watermark"
                )
            )
            val photoId = dao.insert(
                DownloadedVideo(
                    title = "Sample Photo",
                    fileName = "photo.jpg",
                    contentUri = "content://media/external/images/media/2",
                    sourceUrl = "https://cdn.example.com/photo.jpg",
                    mimeType = "image/jpeg",
                    sizeBytes = 1024L,
                    mediaType = "PHOTO",
                    formatLabel = "HD No watermark"
                )
            )
            val all = dao.observeAll().first()
            assertEquals(2, all.size)
            dao.deleteById(videoId)
            val remaining = dao.observeAll().first()
            assertEquals(1, remaining.size)
            assertEquals(photoId, remaining.first().id)
            assertEquals("PHOTO", remaining.first().mediaType)
            assertEquals("HD No watermark", remaining.first().formatLabel)
        } finally {
            db.close()
        }
    }

    @Test
    fun `parser keeps only genuinely returned HTTPS video formats and preserves exact sizes`() {
        val json = """
            {
              "type": "video",
              "title": "Sample Clip",
              "author_name": "Creator",
              "thumbnail_url": "https://cdn.example.com/thumb.jpg",
              "options": [
                { "quality": "hd_no_watermark", "url": "https://cdn.example.com/hd.mp4", "size_bytes": 10485760 },
                { "quality": "audio", "url": "https://cdn.example.com/audio.mp3", "size_bytes": 524288 },
                { "quality": "sd_watermark", "url": "http://insecure.example.com/sd.mp4", "size_bytes": 12345 }
              ]
            }
        """.trimIndent()

        val resolved = MediaResolverParser.parseAuthorizedResponse("https://www.tiktok.com/@a/video/1", json)
        assertNotNull(resolved)
        resolved!!
        assertEquals(SavedMediaType.VIDEO, resolved.contentType)
        assertEquals(2, resolved.options.size)
        assertEquals(MediaFormatOptionType.HD_NO_WATERMARK, resolved.options[0].formatType)
        assertEquals(10485760L, resolved.options[0].sizeBytes)
        assertEquals(MediaFormatOptionType.AUDIO, resolved.options[1].formatType)
        assertEquals(524288L, resolved.options[1].sizeBytes)
    }

    @Test
    fun `parser detects multi-image photo post and enforces HD No watermark only`() {
        val json = """
            {
              "type": "photo",
              "title": "Photo Carousel",
              "images": [
                { "url": "https://cdn.example.com/p1.jpg", "size_bytes": 300000 },
                { "url": "https://cdn.example.com/p2.jpg", "size_bytes": 450000 }
              ]
            }
        """.trimIndent()

        val resolved = MediaResolverParser.parseAuthorizedResponse("https://www.tiktok.com/@a/photo/2", json)
        assertNotNull(resolved)
        resolved!!
        assertEquals(SavedMediaType.PHOTO, resolved.contentType)
        assertEquals(2, resolved.options.size)
        assertTrue(resolved.options.all { it.formatType == MediaFormatOptionType.PHOTO_HD_NO_WATERMARK })
        assertEquals("HD No watermark", resolved.options[0].formatType.displayLabel)
        assertEquals(750000L, resolved.totalSizeBytes)
    }

    @Test
    fun `parser never fabricates missing file size`() {
        val json = """
            {
              "type": "video",
              "title": "No Size Clip",
              "options": [
                { "quality": "sd_no_watermark", "url": "https://cdn.example.com/sd.mp4" }
              ]
            }
        """.trimIndent()
        val resolved = MediaResolverParser.parseAuthorizedResponse("https://www.tiktok.com/@a/video/3", json)
        assertNotNull(resolved)
        assertNull(resolved!!.options.first().sizeBytes)
    }
}
