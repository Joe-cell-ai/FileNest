package com.raival.compose.file.explorer.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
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
import com.raival.compose.file.explorer.App.Companion.globalClass
import com.raival.compose.file.explorer.screen.preferences.constant.ThemePreference

private val OnePlusLightColors = lightColorScheme(
    primary = Color(0xFF1677E8),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE6F1FF),
    onPrimaryContainer = Color(0xFF20242B),
    secondary = Color(0xFF00AFC4),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE4F8FC),
    onSecondaryContainer = Color(0xFF173B43),
    tertiary = Color(0xFF8B5CF6),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFF1EBFF),
    onTertiaryContainer = Color(0xFF38245F),
    background = Color(0xFFF8FAFD),
    onBackground = Color(0xFF20242B),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF20242B),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF8FAFD),
    surfaceContainer = Color(0xFFF8FAFD),
    surfaceContainerHigh = Color(0xFFFFFFFF),
    surfaceContainerHighest = Color(0xFFF0F2F5),
    surfaceVariant = Color(0xFFE7EAF0),
    onSurfaceVariant = Color(0xFF777F8A),
    outline = Color(0xFFB9C2CE),
    outlineVariant = Color(0xFFE7ECF2),
    error = Color(0xFFBA1A1A)
)

private val OnePlusDarkColors = darkColorScheme(
    primary = Color(0xFF7DB7FF),
    onPrimary = Color(0xFF102E55),
    primaryContainer = Color(0xFF193B63),
    onPrimaryContainer = Color(0xFFE8F1FF),
    secondary = Color(0xFF75DCE8),
    onSecondary = Color(0xFF00363D),
    secondaryContainer = Color(0xFF164B53),
    onSecondaryContainer = Color(0xFFE4F8FC),
    tertiary = Color(0xFFC4B5FD),
    onTertiary = Color(0xFF2B175A),
    tertiaryContainer = Color(0xFF493477),
    onTertiaryContainer = Color(0xFFF1EBFF),
    background = Color(0xFF080A0E),
    onBackground = Color(0xFFF2F5F9),
    surface = Color(0xFF191F29),
    onSurface = Color(0xFFF2F5F9),
    surfaceContainerLowest = Color(0xFF10151D),
    surfaceContainerLow = Color(0xFF191F29),
    surfaceContainer = Color(0xFF202833),
    surfaceContainerHigh = Color(0xFF293442),
    surfaceContainerHighest = Color(0xFF303B49),
    surfaceVariant = Color(0xFF30343B),
    onSurfaceVariant = Color(0xFFC2CAD5),
    outline = Color(0xFF657181),
    outlineVariant = Color(0xFF3A424D),
    error = Color(0xFFFFB4AB)
)

private val OnePlusTypography = Typography(
    titleLarge = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.SemiBold, lineHeight = 30.sp),
    titleMedium = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold, lineHeight = 24.sp),
    titleSmall = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Normal, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Normal, lineHeight = 20.sp),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, lineHeight = 20.sp)
)

@Composable
fun FileExplorerTheme(content: @Composable () -> Unit) {
    val manager = globalClass.preferencesManager
    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (manager.theme) {
        ThemePreference.LIGHT.ordinal -> false
        ThemePreference.DARK.ordinal -> true
        else -> systemDark
    }
    val colorScheme: ColorScheme = if (darkTheme) OnePlusDarkColors else OnePlusLightColors
    val view = LocalView.current

    if (!view.isInEditMode) {
        SideEffect {
            (view.context as? Activity)?.window?.let { window ->
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
                WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = OnePlusTypography,
        content = content
    )
}
