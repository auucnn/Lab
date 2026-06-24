package lab.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import lab.app.data.AppThemeMode

private val LightLabColors = lightColorScheme(
    primary = LightLabPalette.primary,
    onPrimary = LightLabPalette.onPrimary,
    primaryContainer = LightLabPalette.primaryContainer,
    onPrimaryContainer = LightLabPalette.onPrimaryContainer,
    secondary = LightLabPalette.secondary,
    onSecondary = LightLabPalette.onSecondary,
    secondaryContainer = LightLabPalette.secondaryContainer,
    onSecondaryContainer = LightLabPalette.onSecondaryContainer,
    tertiary = LightLabPalette.tertiary,
    onTertiary = LightLabPalette.onPrimary,
    tertiaryContainer = LightLabPalette.primaryContainer,
    onTertiaryContainer = LightLabPalette.onPrimaryContainer,
    background = LightLabPalette.background,
    onBackground = LightLabPalette.onSurface,
    surface = LightLabPalette.surface,
    surfaceVariant = LightLabPalette.surfaceVariant,
    onSurface = LightLabPalette.onSurface,
    onSurfaceVariant = LightLabPalette.onSurfaceVariant,
    error = LightLabPalette.error,
    onError = LightLabPalette.onPrimary,
    errorContainer = LightLabPalette.errorContainer,
    onErrorContainer = LightLabPalette.onErrorContainer,
    outline = LightLabPalette.outline,
    outlineVariant = LightLabPalette.outlineSoft,
    scrim = LightLabPalette.scrim,
)

private val DarkLabColors = darkColorScheme(
    primary = DarkLabPalette.primary,
    onPrimary = DarkLabPalette.onPrimary,
    primaryContainer = DarkLabPalette.primaryContainer,
    onPrimaryContainer = DarkLabPalette.onPrimaryContainer,
    secondary = DarkLabPalette.secondary,
    onSecondary = DarkLabPalette.onSecondary,
    secondaryContainer = DarkLabPalette.secondaryContainer,
    onSecondaryContainer = DarkLabPalette.onSecondaryContainer,
    tertiary = DarkLabPalette.tertiary,
    onTertiary = DarkLabPalette.onPrimary,
    tertiaryContainer = DarkLabPalette.primaryContainer,
    onTertiaryContainer = DarkLabPalette.onPrimaryContainer,
    background = DarkLabPalette.background,
    onBackground = DarkLabPalette.onSurface,
    surface = DarkLabPalette.surface,
    surfaceVariant = DarkLabPalette.surfaceVariant,
    onSurface = DarkLabPalette.onSurface,
    onSurfaceVariant = DarkLabPalette.onSurfaceVariant,
    error = DarkLabPalette.error,
    onError = DarkLabPalette.onPrimary,
    errorContainer = DarkLabPalette.errorContainer,
    onErrorContainer = DarkLabPalette.onErrorContainer,
    outline = DarkLabPalette.outline,
    outlineVariant = DarkLabPalette.outlineSoft,
    scrim = DarkLabPalette.scrim,
)

private val LabTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        letterSpacing = 0.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 29.sp,
        lineHeight = 36.sp,
        letterSpacing = 0.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 31.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 18.sp,
        lineHeight = 25.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 17.sp,
        lineHeight = 28.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 24.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp
    )
)

@Composable
fun LabTheme(
    themeMode: AppThemeMode = AppThemeMode.System,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        AppThemeMode.System -> isSystemInDarkTheme()
        AppThemeMode.Light -> false
        AppThemeMode.Dark -> true
    }
    SideEffect {
        updateLabPalette(darkTheme)
    }
    MaterialTheme(
        colorScheme = if (darkTheme) DarkLabColors else LightLabColors,
        typography = LabTypography,
        content = content
    )
}
