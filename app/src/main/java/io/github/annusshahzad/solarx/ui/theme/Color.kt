package io.github.annusshahzad.solarx.ui.theme

import androidx.compose.ui.graphics.Color

// Precision Energy Instrument palette: warm-stone light and deep-charcoal dark.

val CobaltPrimary = Color(0xFF1D56B8)
val CobaltPrimaryDark = Color(0xFF60A5FA)
val CobaltContainerLight = Color(0xFFE8F0FC)
val CobaltContainerDark = Color(0xFF152338)

val InkPrimaryLight = Color(0xFF141413)
val InkSecondaryLight = Color(0xFF4A4945)
val InkMutedLight = Color(0xFF5F5D57)

val InkPrimaryDark = Color(0xFFF3F2EC)
val InkSecondaryDark = Color(0xFFB8B5AC)
val InkMutedDark = Color(0xFF949188)

val CanvasLight = Color(0xFFF5F3EE)
val SurfaceElevatedLight = Color(0xFFFFFFFF)
val SurfaceTonalLight = Color(0xFFECE9E1)
val HairlineLight = Color(0xFFD8D3C8)

val CanvasDark = Color(0xFF111210)
val SurfaceElevatedDark = Color(0xFF1A1B18)
val SurfaceTonalDark = Color(0xFF232420)
val HairlineDark = Color(0xFF2E302B)

val TrackInactiveLight = Color(0xFFD8D3C8)
val TrackInactiveDark = Color(0xFF3A3C36)

// Semantic energy-flow colors
val SolarFlowLight = Color(0xFF8B4A00) // AA ≥5.6:1 on warm-stone canvas/surfaces
val SolarFlowDark = Color(0xFFF59E0B)
val SolarRimLight = Color(0xFFF5E6CC)
val SolarRimDark = Color(0xFF332610)

val GridFlowLight = Color(0xFF1D56B8)
val GridFlowDark = Color(0xFF60A5FA)
val GridRimLight = Color(0xFFDCE8F8)
val GridRimDark = Color(0xFF152338)

val BatteryFlowLight = Color(0xFF047857)
val BatteryFlowDark = Color(0xFF34D399)
val BatteryRimLight = Color(0xFFD7F0E6)
val BatteryRimDark = Color(0xFF102C24)

val AlertRedLight = Color(0xFFB91C1C)
val AlertRedDark = Color(0xFFF87171)
val AlertContainerLight = Color(0xFFFEE2E2)
val AlertContainerDark = Color(0xFF3B1519)

val StatusNormalLight = Color(0xFF047857)
val StatusNormalDark = Color(0xFF34D399)
val StatusNormalBgLight = Color(0xFFE6F4EE)
val StatusNormalBgDark = Color(0xFF12261E)

/** Compatibility aliases used by flow diagram callers. */
val SolarFlow = SolarFlowLight
val GridFlow = GridFlowLight
val BatteryFlow = BatteryFlowLight
val AlertRed = AlertRedLight
val ExportFlow = GridFlowLight
val ImportFlow = GridFlowLight
