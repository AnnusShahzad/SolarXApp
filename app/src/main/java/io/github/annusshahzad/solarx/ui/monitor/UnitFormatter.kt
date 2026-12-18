package io.github.annusshahzad.solarx.ui.monitor

import java.util.Locale
import kotlin.math.abs

/** Formatted numeric value split into display digits and auto-scaled unit. */
data class FormattedMetric(val value: String, val unit: String) {
    val combined: String get() = "$value $unit"
}

/**
 * Formats power and energy quantities following Monitoring_UI.md section 6:
 * - W converts to kW at >= 1000 W
 * - kWh converts to MWh at >= 1000 kWh
 */
object UnitFormatter {

    fun formatPower(watts: Int): FormattedMetric {
        val magnitude = abs(watts)
        return if (magnitude < 1_000) {
            FormattedMetric(magnitude.toString(), "W")
        } else if (magnitude < 10_000) {
            FormattedMetric(String.format(Locale.US, "%.2f", magnitude / 1_000.0), "kW")
        } else {
            FormattedMetric(String.format(Locale.US, "%.1f", magnitude / 1_000.0), "kW")
        }
    }

    fun formatSignedPower(watts: Int): String {
        val metric = formatPower(watts)
        val sign = when {
            watts > 0 -> "+"
            watts < 0 -> "-"
            else -> ""
        }
        return "$sign${metric.value} ${metric.unit}"
    }

    fun formatEnergy(kwh: Double): FormattedMetric {
        val magnitude = abs(kwh)
        return if (magnitude < 1_000.0) {
            FormattedMetric(String.format(Locale.US, "%.1f", magnitude), "kWh")
        } else {
            FormattedMetric(String.format(Locale.US, "%.2f", magnitude / 1_000.0), "MWh")
        }
    }

    fun formatDecimal(value: Double, decimals: Int = 1): String =
        String.format(Locale.US, "%.${decimals}f", value)
}
