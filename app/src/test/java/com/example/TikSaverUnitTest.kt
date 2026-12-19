package com.example

import com.example.data.download.LinkKind
import com.example.data.download.LinkValidator
import com.example.data.download.MediaFormatOptionType
import com.example.data.download.MediaResolverParser
import com.example.data.download.SavedMediaType
import com.example.util.FormatUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TikSaverUnitTest {

    @Test
    fun `extractFirstUrl strips surrounding share text and punctuation`() {
        val shared = "Check this out! https://vm.tiktok.com/ZMExample123/! Amazing."
        assertEquals("https://vm.tiktok.com/ZMExample123/", LinkValidator.extractFirstUrl(shared))
    }

    @Test
    fun `validate classifies TikTok video and photo links accurately`() {
        val video = LinkValidator.validate("https://www.tiktok.com/@creator/video/7123456789")
        assertEquals(LinkKind.TIKTOK_VIDEO_PAGE, video.kind)
        assertTrue(video.isTikTokPage)
        assertTrue(video.isSupported)

        val photo = LinkValidator.validate("https://www.tiktok.com/@creator/photo/7987654321")
        assertEquals(LinkKind.TIKTOK_PHOTO_PAGE, photo.kind)
        assertTrue(photo.isTikTokPage)
        assertTrue(photo.isSupported)
    }

    @Test
    fun `validate classifies direct HTTPS video audio and image links`() {
        assertEquals(
            LinkKind.DIRECT_VIDEO,
            LinkValidator.validate("https://cdn.example.com/clip.mp4").kind
        )
        assertEquals(
            LinkKind.DIRECT_AUDIO,
            LinkValidator.validate("https://cdn.example.com/sound.mp3").kind
        )
        assertEquals(
            LinkKind.DIRECT_IMAGE,
            LinkValidator.validate("https://cdn.example.com/photo.jpg").kind
        )
    }

    @Test
    fun `validate rejects insecure HTTP and malformed links`() {
        val http = LinkValidator.validate("http://cdn.example.com/clip.mp4")
        assertEquals(LinkKind.INSECURE_HTTP, http.kind)
        assertFalse(http.isSupported)

        val bad = LinkValidator.validate("not a valid url")
        assertEquals(LinkKind.INVALID, bad.kind)
        assertFalse(bad.isSupported)
    }

    @Test
    fun `formatUtils formats file sizes and durations cleanly`() {
        assertEquals("0 B", FormatUtils.formatFileSize(0L))
        assertEquals("512 B", FormatUtils.formatFileSize(512L))
        assertEquals("1.0 KB", FormatUtils.formatFileSize(1024L))
        assertEquals("2.5 MB", FormatUtils.formatFileSize((2.5 * 1024 * 1024).toLong()))
        assertEquals("0:45", FormatUtils.formatDuration(45_000L))
        assertEquals("2:05", FormatUtils.formatDuration(125_000L))
        assertEquals("1:01:02", FormatUtils.formatDuration(3_662_000L))
        assertNull(FormatUtils.formatDuration(null))
    }
}
