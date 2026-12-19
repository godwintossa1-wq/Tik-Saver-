package com.example.util

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.DateFormat
import java.util.Date
import java.util.Locale

data class AppVersionInfo(
    val versionName: String,
    val versionCode: Long
)

object FormatUtils {
    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var unitIndex = 0
        while (value >= 1024.0 && unitIndex < units.lastIndex) {
            value /= 1024.0
            unitIndex++
        }
        return if (unitIndex == 0) {
            String.format(Locale.US, "%d %s", bytes, units[unitIndex])
        } else {
            String.format(Locale.US, "%.1f %s", value, units[unitIndex])
        }
    }

    fun formatDuration(durationMs: Long?): String? {
        if (durationMs == null || durationMs <= 0L) return null
        val totalSeconds = durationMs / 1000L
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        val hours = minutes / 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes % 60L, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    fun formatDate(context: Context, timestampMs: Long): String {
        val date = Date(timestampMs)
        val dateStr = DateFormat.getMediumDateFormat(context).format(date)
        val timeStr = DateFormat.getTimeFormat(context).format(date)
        return "$dateStr · $timeStr"
    }

    fun readAppVersion(context: Context): AppVersionInfo {
        return try {
            val pm = context.packageManager
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkgInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pkgInfo.versionCode.toLong()
            }
            AppVersionInfo(
                versionName = pkgInfo.versionName ?: "1.0",
                versionCode = code
            )
        } catch (_: Exception) {
            AppVersionInfo(versionName = "1.0", versionCode = 1L)
        }
    }
}
