package io.github.annusshahzad.solarx.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/** Persisted appearance preference. */
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

/** Extended semantic tokens for the Precision Energy Instrument UI. */
@Immutable
data class SolarXExtendedColors(
    val isDark: Boolean,
    val canvas: Color,
    val surfaceElevated: Color,
    val surfaceTonal: Color,
    val hairline: Color,
    val trackInactive: Color,
    val solar: Color,
    val solarRim: Color,
    val grid: Color,
    val gridRim: Color,
    val battery: Color,
    val batteryRim: Color,
    val statusNormalBg: Color,
    val statusNormalText: Color,
    val mutedText: Color,
) {
    /** Compatibility aliases for callers that still reference glass/border naming. */
    val cardGlass: Color get() = surfaceElevated
    val cardBorder: Color get() = hairline
    val normalPillBg: Color get() = statusNormalBg
    val normalPillText: Color get() = statusNormalText
    val bgTop: Color get() = canvas
    val bgMid: Color get() = canvas
    val bgBottom: Color get() = canvas
}

private val LightExtendedColors = SolarXExtendedColors(
    isDark = false,
    canvas = CanvasLight,
    surfaceElevated = SurfaceElevatedLight,
    surfaceTonal = SurfaceTonalLight,
    hairline = HairlineLight,
    trackInactive = TrackInactiveLight,
    solar = SolarFlowLight,
    solarRim = SolarRimLight,
    grid = GridFlowLight,
    gridRim = GridRimLight,
    battery = BatteryFlowLight,
    batteryRim = BatteryRimLight,
    statusNormalBg = StatusNormalBgLight,
    statusNormalText = StatusNormalLight,
    mutedText = InkMutedLight,
)

private val DarkExtendedColors = SolarXExtendedColors(
    isDark = true,
    canvas = CanvasDark,
    surfaceElevated = SurfaceElevatedDark,
    surfaceTonal = SurfaceTonalDark,
    hairline = HairlineDark,
    trackInactive = TrackInactiveDark,
    solar = SolarFlowDark,
    solarRim = SolarRimDark,
    grid = GridFlowDark,
    gridRim = GridRimDark,
    battery = BatteryFlowDark,
    batteryRim = BatteryRimDark,
    statusNormalBg = StatusNormalBgDark,
    statusNormalText = StatusNormalDark,
    mutedText = InkMutedDark,
)

val LocalSolarXColors = staticCompositionLocalOf { LightExtendedColors }

private val DarkColorScheme = darkColorScheme(
    primary = CobaltPrimaryDark,
    onPrimary = Color(0xFF061B3A),
    primaryContainer = CobaltContainerDark,
    onPrimaryContainer = Color(0xFFD6E8FF),
    secondary = BatteryFlowDark,
    onSecondary = Color(0xFF042622),
    secondaryContainer = StatusNormalBgDark,
    onSecondaryContainer = Color(0xFF99F6E4),
    tertiary = SolarFlowDark,
    onTertiary = Color(0xFF2B1900),
    background = CanvasDark,
    onBackground = InkPrimaryDark,
    surface = SurfaceElevatedDark,
    onSurface = InkPrimaryDark,
    surfaceVariant = SurfaceTonalDark,
    onSurfaceVariant = InkSecondaryDark,
    outline = HairlineDark,
    outlineVariant = TrackInactiveDark,
    error = AlertRedDark,
    onError = Color(0xFF3A070A),
    errorContainer = AlertContainerDark,
    onErrorContainer = Color(0xFFFECACA),
    surfaceContainerLowest = CanvasDark,
    surfaceContainerLow = SurfaceTonalDark,
    surfaceContainer = SurfaceElevatedDark,
    surfaceContainerHigh = SurfaceTonalDark,
    surfaceContainerHighest = Color(0xFF2A2C27),
)

private val LightColorScheme = lightColorScheme(
    primary = CobaltPrimary,
    onPrimary = Color.White,
    primaryContainer = CobaltContainerLight,
    onPrimaryContainer = InkPrimaryLight,
    secondary = BatteryFlowLight,
    onSecondary = Color.White,
    secondaryContainer = StatusNormalBgLight,
    onSecondaryContainer = Color(0xFF093B36),
    tertiary = SolarFlowLight,
    onTertiary = Color.White,
    background = CanvasLight,
    onBackground = InkPrimaryLight,
    surface = SurfaceElevatedLight,
    onSurface = InkPrimaryLight,
    surfaceVariant = SurfaceTonalLight,
    onSurfaceVariant = InkSecondaryLight,
    outline = HairlineLight,
    outlineVariant = TrackInactiveLight,
    error = AlertRedLight,
    onError = Color.White,
    errorContainer = AlertContainerLight,
    onErrorContainer = Color(0xFF7F1D1D),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = SurfaceTonalLight,
    surfaceContainer = SurfaceElevatedLight,
    surfaceContainerHigh = SurfaceTonalLight,
    surfaceContainerHighest = Color(0xFFE3DFD5),
)

@Composable
fun SolarXTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> darkTheme
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        useDark -> DarkColorScheme
        else -> LightColorScheme
    }
    val extended = if (useDark) DarkExtendedColors else LightExtendedColors

    CompositionLocalProvider(LocalSolarXColors provides extended) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content,
        )
    }
}
