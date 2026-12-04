package io.github.circuitvortex.nestwarden.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.circuitvortex.nestwarden.core.model.Risk
import io.github.circuitvortex.nestwarden.core.settings.ThemeMode

private val Sky = Color(0xFF38BDF8)
private val SkyDeep = Color(0xFF0284C7)
private val Indigo = Color(0xFF818CF8)
private val IndigoDeep = Color(0xFF4F46E5)

private val DarkColors = darkColorScheme(
    primary = Sky,
    onPrimary = Color(0xFF03202E),
    primaryContainer = Color(0xFF0C3B52),
    onPrimaryContainer = Color(0xFFBAE6FD),
    secondary = Indigo,
    onSecondary = Color(0xFF14123A),
    secondaryContainer = Color(0xFF2A2F5E),
    onSecondaryContainer = Color(0xFFE0E7FF),
    tertiary = Color(0xFFF59E0B),
    onTertiary = Color(0xFF2E1B00),
    background = Color(0xFF0B1220),
    onBackground = Color(0xFFE6EDF7),
    surface = Color(0xFF0B1220),
    onSurface = Color(0xFFE6EDF7),
    surfaceVariant = Color(0xFF1B263B),
    onSurfaceVariant = Color(0xFFA9BAD3),
    surfaceContainerLowest = Color(0xFF070D18),
    surfaceContainerLow = Color(0xFF0F182A),
    surfaceContainer = Color(0xFF131E33),
    surfaceContainerHigh = Color(0xFF1A2740),
    surfaceContainerHighest = Color(0xFF22314D),
    outline = Color(0xFF334563),
    outlineVariant = Color(0xFF22304A),
    error = Color(0xFFFF5C6C),
    onError = Color(0xFF3A0008),
    errorContainer = Color(0xFF4A1119),
    onErrorContainer = Color(0xFFFFD9DC),
)

private val LightColors = lightColorScheme(
    primary = SkyDeep,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFBAE6FD),
    onPrimaryContainer = Color(0xFF082F49),
    secondary = IndigoDeep,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0E7FF),
    onSecondaryContainer = Color(0xFF1E1B4B),
    tertiary = Color(0xFFB86E00),
    background = Color(0xFFF5F8FC),
    onBackground = Color(0xFF0E1420),
    surface = Color(0xFFF5F8FC),
    onSurface = Color(0xFF0E1420),
    surfaceVariant = Color(0xFFE2E8F0),
    onSurfaceVariant = Color(0xFF475569),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF8FAFD),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFEEF2F7),
    surfaceContainerHighest = Color(0xFFE6EBF2),
    outline = Color(0xFFB7C4D6),
    outlineVariant = Color(0xFFDCE4EE),
    error = Color(0xFFD32F45),
    errorContainer = Color(0xFFFFDADF),
    onErrorContainer = Color(0xFF410009),
)

@Immutable
data class RiskColors(val safe: Color, val low: Color, val moderate: Color, val high: Color, val locked: Color, val unknown: Color) {
    fun of(r: Risk) = when (r) {
        Risk.SAFE -> safe
        Risk.LOW -> low
        Risk.MODERATE -> moderate
        Risk.HIGH -> high
        Risk.UNKNOWN -> unknown
        Risk.LOCKED -> locked
    }
}

private val DarkRisk = RiskColors(Sky, Color(0xFF5CC8FF), Color(0xFFFFB547), Color(0xFFFF6B57), Color(0xFF8A94A6), Color(0xFFC59BFF))
private val LightRisk = RiskColors(SkyDeep, Color(0xFF0B84C6), Color(0xFFB86E00), Color(0xFFD1402B), Color(0xFF6B7587), Color(0xFF7A4FD0))

val LocalRiskColors = staticCompositionLocalOf { DarkRisk }

private val Shapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

private val Base = Typography()
private val AppTypography = Typography(
    displaySmall = Base.displaySmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineLarge = Base.headlineLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineMedium = Base.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.25).sp),
    headlineSmall = Base.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
    titleLarge = Base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = Base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    titleSmall = Base.titleSmall.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = Base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    labelMedium = Base.labelMedium.copy(fontWeight = FontWeight.Medium),
)

val MonoStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 17.sp)

@Composable
fun WardenTheme(mode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalRiskColors provides if (dark) DarkRisk else LightRisk) {
        MaterialTheme(
            colorScheme = if (dark) DarkColors else LightColors,
            typography = AppTypography,
            shapes = Shapes,
            content = content,
        )
    }
}
