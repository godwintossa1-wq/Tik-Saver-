package com.example.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

enum class AccentColorOption(
    val key: String,
    val swatchColor: Color
) {
    PURPLE("purple", Color(0xFF5A3EE0)),
    INDIGO("indigo", Color(0xFF3E54C8)),
    VIOLET("violet", Color(0xFF7A3FE0)),
    PLUM("plum", Color(0xFF93278F)),
    TEAL("teal", Color(0xFF0A7E78));

    companion object {
        fun fromKey(key: String?): AccentColorOption =
            entries.firstOrNull { it.key == key } ?: PURPLE
    }
}

val TikSaverBrandPurple = Color(0xFF5A3EE0)

// --- Royal Purple (Default) ---
private val PurpleLightScheme = lightColorScheme(
    primary = Color(0xFF5A3EE0),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE7E0FF),
    onPrimaryContainer = Color(0xFF1A0764),
    secondary = Color(0xFF605B71),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE6DFF9),
    onSecondaryContainer = Color(0xFF1C192B),
    tertiary = Color(0xFF7E526B),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFD8EC),
    onTertiaryContainer = Color(0xFF311026),
    background = Color(0xFFF7F5FC),
    onBackground = Color(0xFF1B1923),
    surface = Color(0xFFF7F5FC),
    onSurface = Color(0xFF1B1923),
    surfaceVariant = Color(0xFFE9E4F4),
    onSurfaceVariant = Color(0xFF494558),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF3EFFB),
    surfaceContainer = Color(0xFFEDE8F7),
    surfaceContainerHigh = Color(0xFFE7E1F3),
    surfaceContainerHighest = Color(0xFFE0DAEE),
    outline = Color(0xFF7A7589),
    outlineVariant = Color(0xFFCBC4DA),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

private val PurpleDarkScheme = darkColorScheme(
    primary = Color(0xFFCBBFFF),
    onPrimary = Color(0xFF2B0E9A),
    primaryContainer = Color(0xFF4227BD),
    onPrimaryContainer = Color(0xFFE7E0FF),
    secondary = Color(0xFFCAC3DC),
    onSecondary = Color(0xFF322E41),
    secondaryContainer = Color(0xFF484458),
    onSecondaryContainer = Color(0xFFE6DFF9),
    tertiary = Color(0xFFEFB8D6),
    onTertiary = Color(0xFF49253C),
    tertiaryContainer = Color(0xFF633B53),
    onTertiaryContainer = Color(0xFFFFD8EC),
    background = Color(0xFF12101A),
    onBackground = Color(0xFFE6E1EE),
    surface = Color(0xFF12101A),
    onSurface = Color(0xFFE6E1EE),
    surfaceVariant = Color(0xFF494558),
    onSurfaceVariant = Color(0xFFCBC4DA),
    surfaceContainerLowest = Color(0xFF0D0B14),
    surfaceContainerLow = Color(0xFF1A1723),
    surfaceContainer = Color(0xFF1F1B28),
    surfaceContainerHigh = Color(0xFF292533),
    surfaceContainerHighest = Color(0xFF34303F),
    outline = Color(0xFF948EA3),
    outlineVariant = Color(0xFF494558),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)

// --- Indigo ---
private val IndigoLightScheme = PurpleLightScheme.copy(
    primary = Color(0xFF3E54C8),
    primaryContainer = Color(0xFFDFE2FF),
    onPrimaryContainer = Color(0xFF091B6E),
    background = Color(0xFFF5F6FC),
    surface = Color(0xFFF5F6FC),
    surfaceContainerLow = Color(0xFFEEF0FA),
    surfaceContainer = Color(0xFFE7E9F6),
    surfaceContainerHigh = Color(0xFFE0E3F2),
    surfaceContainerHighest = Color(0xFFD8DCF0),
)

private val IndigoDarkScheme = PurpleDarkScheme.copy(
    primary = Color(0xFFBBC3FF),
    onPrimary = Color(0xFF132688),
    primaryContainer = Color(0xFF293DA7),
    onPrimaryContainer = Color(0xFFDFE2FF),
    background = Color(0xFF10121C),
    surface = Color(0xFF10121C),
    surfaceContainerLow = Color(0xFF181A25),
    surfaceContainer = Color(0xFF1D1F2C),
    surfaceContainerHigh = Color(0xFF272A38),
    surfaceContainerHighest = Color(0xFF323545),
)

// --- Violet ---
private val VioletLightScheme = PurpleLightScheme.copy(
    primary = Color(0xFF7A3FE0),
    primaryContainer = Color(0xFFEDE0FF),
    onPrimaryContainer = Color(0xFF270062),
    background = Color(0xFFF8F5FC),
    surface = Color(0xFFF8F5FC),
    surfaceContainerLow = Color(0xFFF3EEFA),
    surfaceContainer = Color(0xFFEDE7F7),
    surfaceContainerHigh = Color(0xFFE7DFF3),
    surfaceContainerHighest = Color(0xFFE0D7EE),
)

private val VioletDarkScheme = PurpleDarkScheme.copy(
    primary = Color(0xFFD7BCFF),
    onPrimary = Color(0xFF420697),
    primaryContainer = Color(0xFF5D21BC),
    onPrimaryContainer = Color(0xFFEDE0FF),
)

// --- Plum ---
private val PlumLightScheme = PurpleLightScheme.copy(
    primary = Color(0xFF93278F),
    primaryContainer = Color(0xFFFFD6F9),
    onPrimaryContainer = Color(0xFF370037),
    background = Color(0xFFFAF5FA),
    surface = Color(0xFFFAF5FA),
    surfaceContainerLow = Color(0xFFF5EEF5),
    surfaceContainer = Color(0xFFF0E6F0),
    surfaceContainerHigh = Color(0xFFEADFEA),
    surfaceContainerHighest = Color(0xFFE3D7E4),
)

private val PlumDarkScheme = PurpleDarkScheme.copy(
    primary = Color(0xFFFFABFA),
    onPrimary = Color(0xFF590058),
    primaryContainer = Color(0xFF770E75),
    onPrimaryContainer = Color(0xFFFFD6F9),
    background = Color(0xFF171018),
    surface = Color(0xFF171018),
    surfaceContainerLow = Color(0xFF1F1720),
    surfaceContainer = Color(0xFF241B25),
    surfaceContainerHigh = Color(0xFF2F2530),
    surfaceContainerHighest = Color(0xFF3A2F3B),
)

// --- Teal ---
private val TealLightScheme = PurpleLightScheme.copy(
    primary = Color(0xFF0A7E78),
    primaryContainer = Color(0xFFBEF1EC),
    onPrimaryContainer = Color(0xFF00201E),
    background = Color(0xFFF3F9F8),
    surface = Color(0xFFF3F9F8),
    surfaceContainerLow = Color(0xFFECF4F3),
    surfaceContainer = Color(0xFFE5EFEE),
    surfaceContainerHigh = Color(0xFFDEEAE9),
    surfaceContainerHighest = Color(0xFFD6E3E2),
)

private val TealDarkScheme = PurpleDarkScheme.copy(
    primary = Color(0xFF83D5CE),
    onPrimary = Color(0xFF003734),
    primaryContainer = Color(0xFF00504C),
    onPrimaryContainer = Color(0xFFBEF1EC),
    background = Color(0xFF0F1616),
    surface = Color(0xFF0F1616),
    surfaceContainerLow = Color(0xFF161E1E),
    surfaceContainer = Color(0xFF1B2323),
    surfaceContainerHigh = Color(0xFF252E2E),
    surfaceContainerHighest = Color(0xFF303939),
)

fun lightSchemeFor(accent: AccentColorOption): ColorScheme = when (accent) {
    AccentColorOption.PURPLE -> PurpleLightScheme
    AccentColorOption.INDIGO -> IndigoLightScheme
    AccentColorOption.VIOLET -> VioletLightScheme
    AccentColorOption.PLUM -> PlumLightScheme
    AccentColorOption.TEAL -> TealLightScheme
}

fun darkSchemeFor(accent: AccentColorOption): ColorScheme = when (accent) {
    AccentColorOption.PURPLE -> PurpleDarkScheme
    AccentColorOption.INDIGO -> IndigoDarkScheme
    AccentColorOption.VIOLET -> VioletDarkScheme
    AccentColorOption.PLUM -> PlumDarkScheme
    AccentColorOption.TEAL -> TealDarkScheme
}
