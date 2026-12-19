package com.example.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.example.R
import com.example.data.model.DownloadedVideo

object IntentUtils {

    fun readClipboardText(context: Context): String? {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return null
        val clip = clipboard.primaryClip ?: return null
        if (clip.itemCount <= 0) return null
        return clip.getItemAt(0).coerceToText(context)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun copyToClipboard(context: Context, label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, context.getString(R.string.copied_to_clipboard), Toast.LENGTH_SHORT).show()
    }

    fun openVideo(context: Context, video: DownloadedVideo): Boolean {
        return try {
            val uri = Uri.parse(video.contentUri)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, video.mimeType.ifBlank { "video/*" })
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            Toast.makeText(context, context.getString(R.string.error_no_player), Toast.LENGTH_SHORT).show()
            false
        }
    }

    fun shareVideo(context: Context, video: DownloadedVideo): Boolean {
        return try {
            val uri = Uri.parse(video.contentUri)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = video.mimeType.ifBlank { "video/*" }
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TITLE, video.title)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(
                shareIntent,
                context.getString(R.string.share_video_chooser)
            )
            context.startActivity(chooser)
            true
        } catch (_: Exception) {
            Toast.makeText(context, context.getString(R.string.error_file_missing), Toast.LENGTH_SHORT).show()
            false
        }
    }

    fun openBrowser(context: Context, url: String) {
        try {
            val safeUri = Uri.parse(url)
            if (safeUri.scheme?.lowercase() != "https") return
            val intent = Intent(Intent.ACTION_VIEW, safeUri)
            context.startActivity(intent)
        } catch (_: Exception) {
            // Silently ignore if no browser handles the intent
        }
    }

    fun sendSupportEmail(context: Context) {
        val email = context.getString(R.string.support_email)
        val version = FormatUtils.readAppVersion(context)
        val subject = "Tik Saver Support (${version.versionName})"
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("mailto:$email")
            putExtra(Intent.EXTRA_SUBJECT, subject)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            copyToClipboard(context, "Support email", email)
        }
    }

    fun openTelegram(context: Context) {
        val url = context.getString(R.string.telegram_url)
        openBrowser(context, url)
    }
}
