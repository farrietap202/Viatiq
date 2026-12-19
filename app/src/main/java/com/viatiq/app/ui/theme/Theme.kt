package com.viatiq.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.viatiq.app.model.ThemeMode

// Brand signature palette
val ViatiqNavy = Color(0xFF0B1F3A)
val ViatiqNavyLight = Color(0xFF163459)
val ViatiqTeal = Color(0xFF0D9488)
val ViatiqTealBright = Color(0xFF14B8A6)
val ViatiqSky = Color(0xFF38BDF8)

// Category accent colors (harmonious & high-contrast in both themes)
val CatBreakfast = Color(0xFFF59E0B)
val CatLunch = Color(0xFF10B981)
val CatDinner = Color(0xFF8B5CF6)
val CatParking = Color(0xFF3B82F6)
val CatStay = Color(0xFFEC4899)

private val DarkColors = darkColorScheme(
    primary = ViatiqTealBright,
    onPrimary = Color(0xFF042F2E),
    primaryContainer = Color(0xFF134E4A),
    onPrimaryContainer = Color(0xFF99F6E4),
    secondary = ViatiqSky,
    onSecondary = Color(0xFF082F49),
    secondaryContainer = Color(0xFF15324E),
    onSecondaryContainer = Color(0xFFBAE6FD),
    tertiary = Color(0xFFFBBF24),
    onTertiary = Color(0xFF451A03),
    background = Color(0xFF08111F),
    onBackground = Color(0xFFEAF1F8),
    surface = Color(0xFF0D1829),
    onSurface = Color(0xFFEAF1F8),
    surfaceVariant = Color(0xFF16243A),
    onSurfaceVariant = Color(0xFF9FB0C7),
    surfaceContainerLowest = Color(0xFF060E1A),
    surfaceContainerLow = Color(0xFF0D1829),
    surfaceContainer = Color(0xFF122035),
    surfaceContainerHigh = Color(0xFF182A43),
    surfaceContainerHighest = Color(0xFF203552),
    outline = Color(0xFF2B415E),
    outlineVariant = Color(0xFF1D304A),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A)
)

private val LightColors = lightColorScheme(
    primary = ViatiqTeal,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCCFBF1),
    onPrimaryContainer = Color(0xFF0F4C46),
    secondary = ViatiqNavy,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDEE9F5),
    onSecondaryContainer = ViatiqNavy,
    tertiary = Color(0xFFD97706),
    onTertiary = Color.White,
    background = Color(0xFFF4F7FA),
    onBackground = Color(0xFF0F172A),
    surface = Color.White,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE8EEF5),
    onSurfaceVariant = Color(0xFF475569),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF8FAFC),
    surfaceContainer = Color(0xFFF1F5F9),
    surfaceContainerHigh = Color(0xFFE8EEF5),
    surfaceContainerHighest = Color(0xFFDEE6F0),
    outline = Color(0xFFCBD5E1),
    outlineVariant = Color(0xFFE2E8F0),
    error = Color(0xFFDC2626),
    onError = Color.White
)

private val ViatiqTypography = Typography(
    headlineLarge = TextStyle(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium)
)

@Composable
fun ViatiqTheme(
    themeMode: ThemeMode,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }

    val colorScheme = if (useDark) DarkColors else LightColors
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !useDark
            insetsController.isAppearanceLightNavigationBars = !useDark
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = ViatiqTypography,
        content = content
    )
}
