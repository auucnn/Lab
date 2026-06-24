package lab.app.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

data class LabPalette(
    val background: Color,
    val backgroundGradientTop: Color,
    val surface: Color,
    val surfaceHigh: Color,
    val surfaceHigher: Color,
    val surfaceVariant: Color,
    val outline: Color,
    val outlineSoft: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val onSecondary: Color,
    val secondaryContainer: Color,
    val onSecondaryContainer: Color,
    val tertiary: Color,
    val error: Color,
    val errorContainer: Color,
    val onErrorContainer: Color,
    val success: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val info: Color,
    val infoContainer: Color,
    val onInfoContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val link: Color,
    val accent: Color,
    val brandGradientStart: Color,
    val brandGradientEnd: Color,
    val heroCyan: Color,
    val heroPink: Color,
    val controlShadow: Color,
    val composerShadow: Color,
    val agentBackdrop0: Color,
    val agentBackdrop1: Color,
    val agentBackdrop2: Color,
    val agentBackdrop3: Color,
    val agentBackdrop4: Color,
    val messageBubble: Color,
    val scrim: Color,
)

internal val LightLabPalette = LabPalette(
    background = Color(0xFFF6F7FB),
    backgroundGradientTop = Color(0xFFEEF2FF),
    surface = Color(0xFFFFFFFF),
    surfaceHigh = Color(0xFFEEF2FF),
    surfaceHigher = Color(0xFFE0E7FF),
    surfaceVariant = Color(0xFFDDE5F9),
    outline = Color(0xFFCBD5E1),
    outlineSoft = Color(0xFFE2E8F0),
    onSurface = Color(0xFF0F172A),
    onSurfaceVariant = Color(0xFF64748B),
    primary = Color(0xFF4F46E5),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE0E7FF),
    onPrimaryContainer = Color(0xFF1E1B4B),
    secondary = Color(0xFF0891B2),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCFFAFE),
    onSecondaryContainer = Color(0xFF164E63),
    tertiary = Color(0xFF7C3AED),
    error = Color(0xFFDC2626),
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF991B1B),
    success = Color(0xFF16A34A),
    successContainer = Color(0xFFDCFCE7),
    onSuccessContainer = Color(0xFF166534),
    info = Color(0xFF2563EB),
    infoContainer = Color(0xFFDBEAFE),
    onInfoContainer = Color(0xFF1E3A8A),
    warning = Color(0xFFD97706),
    warningContainer = Color(0xFFFEF3C7),
    onWarningContainer = Color(0xFF92400E),
    link = Color(0xFF2563EB),
    accent = Color(0xFF6366F1),
    brandGradientStart = Color(0xFF4F46E5),
    brandGradientEnd = Color(0xFF06B6D4),
    heroCyan = Color(0xFF22D3EE),
    heroPink = Color(0xFF818CF8),
    controlShadow = Color(0x14000000),
    composerShadow = Color(0x18000000),
    agentBackdrop0 = Color(0xFFE0F2FE),
    agentBackdrop1 = Color(0xFFBAE6FD),
    agentBackdrop2 = Color(0xFFE0E7FF),
    agentBackdrop3 = Color(0xFFC7D2FE),
    agentBackdrop4 = Color(0xFF818CF8),
    messageBubble = Color(0xFFE0E7FF),
    scrim = Color(0x260F172A),
)

internal val DarkLabPalette = LabPalette(
    background = Color(0xFF070A12),
    backgroundGradientTop = Color(0xFF111827),
    surface = Color(0xFF0F172A),
    surfaceHigh = Color(0xFF172033),
    surfaceHigher = Color(0xFF1F2A44),
    surfaceVariant = Color(0xFF27344F),
    outline = Color(0xFF46536F),
    outlineSoft = Color(0xFF28344C),
    onSurface = Color(0xFFF8FAFC),
    onSurfaceVariant = Color(0xFFCBD5E1),
    primary = Color(0xFFA5B4FC),
    onPrimary = Color(0xFF111827),
    primaryContainer = Color(0xFF312E81),
    onPrimaryContainer = Color(0xFFE0E7FF),
    secondary = Color(0xFF67E8F9),
    onSecondary = Color(0xFF083344),
    secondaryContainer = Color(0xFF164E63),
    onSecondaryContainer = Color(0xFFCFFAFE),
    tertiary = Color(0xFFC4B5FD),
    error = Color(0xFFFCA5A5),
    errorContainer = Color(0xFF4B1F2A),
    onErrorContainer = Color(0xFFFEE2E2),
    success = Color(0xFF86EFAC),
    successContainer = Color(0xFF14532D),
    onSuccessContainer = Color(0xFFDCFCE7),
    info = Color(0xFF93C5FD),
    infoContainer = Color(0xFF1E3A8A),
    onInfoContainer = Color(0xFFDBEAFE),
    warning = Color(0xFFFBBF24),
    warningContainer = Color(0xFF78350F),
    onWarningContainer = Color(0xFFFEF3C7),
    link = Color(0xFF93C5FD),
    accent = Color(0xFFC4B5FD),
    brandGradientStart = Color(0xFFA5B4FC),
    brandGradientEnd = Color(0xFF67E8F9),
    heroCyan = Color(0xFF67E8F9),
    heroPink = Color(0xFFC4B5FD),
    controlShadow = Color(0x66000000),
    composerShadow = Color(0x72000000),
    agentBackdrop0 = Color(0xFF0F172A),
    agentBackdrop1 = Color(0xFF155E75),
    agentBackdrop2 = Color(0xFF1E1B4B),
    agentBackdrop3 = Color(0xFF312E81),
    agentBackdrop4 = Color(0xFF4F46E5),
    messageBubble = Color(0xFF312E81),
    scrim = Color(0x88000000),
)

private var currentPalette by mutableStateOf(LightLabPalette)

internal fun updateLabPalette(darkTheme: Boolean) {
    val palette = if (darkTheme) {
        DarkLabPalette
    } else {
        LightLabPalette
    }
    if (currentPalette != palette) {
        currentPalette = palette
    }
}

val LabBackground: Color
    get() = currentPalette.background

val LabBackgroundGradientTop: Color
    get() = currentPalette.backgroundGradientTop

val LabSurface: Color
    get() = currentPalette.surface

val LabSurfaceHigh: Color
    get() = currentPalette.surfaceHigh

val LabSurfaceHigher: Color
    get() = currentPalette.surfaceHigher

val LabSurfaceVariant: Color
    get() = currentPalette.surfaceVariant

val LabOutline: Color
    get() = currentPalette.outline

val LabOutlineSoft: Color
    get() = currentPalette.outlineSoft

val LabOnSurface: Color
    get() = currentPalette.onSurface

val LabOnSurfaceVariant: Color
    get() = currentPalette.onSurfaceVariant

val LabPrimary: Color
    get() = currentPalette.primary

val LabOnPrimary: Color
    get() = currentPalette.onPrimary

val LabPrimaryContainer: Color
    get() = currentPalette.primaryContainer

val LabOnPrimaryContainer: Color
    get() = currentPalette.onPrimaryContainer

val LabSecondary: Color
    get() = currentPalette.secondary

val LabOnSecondary: Color
    get() = currentPalette.onSecondary

val LabSecondaryContainer: Color
    get() = currentPalette.secondaryContainer

val LabOnSecondaryContainer: Color
    get() = currentPalette.onSecondaryContainer

val LabTertiary: Color
    get() = currentPalette.tertiary

val LabError: Color
    get() = currentPalette.error


val LabErrorContainer: Color
    get() = currentPalette.errorContainer

val LabOnErrorContainer: Color
    get() = currentPalette.onErrorContainer

val LabSuccess: Color
    get() = currentPalette.success

val LabSuccessContainer: Color
    get() = currentPalette.successContainer

val LabOnSuccessContainer: Color
    get() = currentPalette.onSuccessContainer

val LabInfo: Color
    get() = currentPalette.info

val LabInfoContainer: Color
    get() = currentPalette.infoContainer

val LabOnInfoContainer: Color
    get() = currentPalette.onInfoContainer

val LabWarning: Color
    get() = currentPalette.warning

val LabWarningContainer: Color
    get() = currentPalette.warningContainer

val LabOnWarningContainer: Color
    get() = currentPalette.onWarningContainer

val LabLink: Color
    get() = currentPalette.link

val LabAccent: Color
    get() = currentPalette.accent

val LabBrandGradientStart: Color
    get() = currentPalette.brandGradientStart

val LabBrandGradientEnd: Color
    get() = currentPalette.brandGradientEnd

val LabHeroCyan: Color
    get() = currentPalette.heroCyan

val LabHeroPink: Color
    get() = currentPalette.heroPink

val LabControlShadow: Color
    get() = currentPalette.controlShadow

val LabComposerShadow: Color
    get() = currentPalette.composerShadow

fun labAgentBackdropColorStops(): Array<Pair<Float, Color>> = arrayOf(
    0.00f to currentPalette.agentBackdrop0,
    0.22f to currentPalette.agentBackdrop1,
    0.44f to currentPalette.agentBackdrop2,
    0.68f to currentPalette.agentBackdrop3,
    1.00f to currentPalette.agentBackdrop4,
)

fun labBrandGradientColors(): List<Color> = listOf(
    currentPalette.brandGradientStart,
    currentPalette.brandGradientEnd,
)

val LabMessageBubble: Color
    get() = currentPalette.messageBubble

val LabScrim: Color
    get() = currentPalette.scrim
