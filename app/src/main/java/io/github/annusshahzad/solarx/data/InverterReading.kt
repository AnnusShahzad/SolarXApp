package io.github.annusshahzad.solarx.data

import java.io.IOException
import kotlin.math.abs

/** Transport/protocol generation negotiated during local discovery. */
enum class ProtocolMode(val displayName: String) {
    LEGACY_HTTP("Legacy HTTP"),
    LEGACY_HTTPS("Legacy HTTPS"),
    LEGACY_ENCRYPTED("Legacy AES"),
    G5_JSON("G5 Local JSON"),
    G5_TEXT("G5 Text"),
    MINI_V2("Mini v2.0"),
}

/** High-level status bucket used to color-code the operating-mode pill. */
enum class ModeCategory { NORMAL, EPS, WAITING, STANDBY, UPDATE, FAULT }

/** Per-MPPT DC string telemetry. */
data class PvStringReading(
    val index: Int,
    val voltageV: Double,
    val currentA: Double,
    val powerW: Int,
)

/** Secondary battery pack reading for dual-battery inverters. */
data class BatteryPackReading(
    val socPercent: Int?,
    val voltageV: Double?,
    val temperatureC: Double?,
    val powerW: Int?,
)

/** Primary battery telemetry (positive [powerW] = charging, negative = discharging). */
data class BatteryTelemetry(
    val socPercent: Int?,
    val voltageV: Double?,
    val temperatureC: Double?,
    val powerW: Int,
    val throughputKwh: Double?,
    val secondPack: BatteryPackReading?,
)

/** Per-phase AC reading for Grid or EPS. */
data class AcPhaseReading(
    val phase: String,
    val voltageV: Double,
    val currentA: Double,
    val powerW: Int,
    val frequencyHz: Double?,
)

/** Third-device / generator / external solar inverter readings (types 19-21, 33, 47, 64, 69). */
data class ThirdDeviceTelemetry(
    val totalPowerW: Int,
    val totalYieldKwh: Double?,
    val generatorPowerW: Int?,
    val generatorEnergyKwh: Double?,
    val solarInverterPowerW: Int?,
    val solarInverterEnergyKwh: Double?,
)

/** One alarm or fault event reported by `historyAlarm` or G5 `inv.err`. */
data class AlarmEntry(
    val code: Int,
    val subCode: Int = 0,
    val description: String,
    val timestamp: String = "",
    val active: Boolean = false,
)

/**
 * The 11 boolean energy-flow flags from Findings.md section 7.3.
 */
data class EnergyFlowFlags(
    val pvToInverter: Boolean = false,
    val batteryToInverter: Boolean = false,
    val inverterToBattery: Boolean = false,
    val inverterToGrid: Boolean = false,
    val gridToInverter: Boolean = false,
    val inverterToLoad: Boolean = false,
    val loadToInverter: Boolean = false,
    val gridToLoad: Boolean = false,
    val loadToGrid: Boolean = false,
    val inverterToMeter: Boolean = false,
    val meterToInverter: Boolean = false,
) {
    fun toBooleanArray(): BooleanArray = booleanArrayOf(
        pvToInverter,
        batteryToInverter,
        inverterToBattery,
        inverterToGrid,
        gridToInverter,
        inverterToLoad,
        loadToInverter,
        gridToLoad,
        loadToGrid,
        inverterToMeter,
        meterToInverter,
    )

    companion object {
        /** Direct translation of `flowFlags` in Findings.md section 7.3. */
        fun compute(
            feedIn: Double,
            grid: Double,
            pv: Double,
            battery: Double,
            loadPower: Double,
            hasMeter1: Boolean,
            third: Double? = null,
        ): EnergyFlowFlags {
            var n = false
            var s = false
            var l = false
            var u = false
            var m = false
            var c = false
            var d = false
            var p = false
            var g = false
            var r = false
            var sThird = false

            if (third != null) {
                if (third > 0) sThird = true else if (third < 0) r = true
            }
            if (pv > 0) n = true
            if (battery > 0) l = true else if (battery < 0) s = true
            if (third != null && battery > 0 && third > 0 && third > loadPower) l = true

            if (grid > 0 && feedIn > 0) {
                u = true
            } else if (grid < 0 && feedIn < 0) {
                m = true
            } else if (
                third != null && feedIn > 0 && third > 0 &&
                !(third > 0 && battery < 0 && grid > 0 && third < loadPower)
            ) {
                u = true
            }

            if (!hasMeter1) {
                if (grid > 0) {
                    if (feedIn != 0.0) u = true
                    if (loadPower != 0.0) c = true
                } else if (grid < 0 && feedIn != 0.0) {
                    m = true
                }
            }

            if (loadPower > 0 && grid > 0) c = true
            if (loadPower < 0 && grid < 0) d = true
            if (loadPower > 0 && feedIn < 0) p = true
            if (loadPower < 0 && feedIn > 0) g = true
            if (third != null && loadPower > 0 && third > 0) c = true

            return EnergyFlowFlags(
                pvToInverter = n,
                batteryToInverter = s,
                inverterToBattery = l,
                inverterToGrid = u,
                gridToInverter = m,
                inverterToLoad = c,
                loadToInverter = d,
                gridToLoad = p,
                loadToGrid = g,
                inverterToMeter = r,
                meterToInverter = sThird,
            )
        }
    }
}

/**
 * Full real-time telemetry snapshot decoded for any supported SolaX inverter type.
 *
 * Sign conventions match Findings.md:
 * - [solarW]: >= 0 W PV generation
 * - [batteryW]: positive = charging the battery, negative = discharging
 * - [feedInW]: positive = exporting to grid, negative = importing from grid
 * - [gridW]: inverter AC output (or EPS output when [isEps] is true)
 * - [loadW]: house consumption
 */
data class InverterSnapshot(
    val inverterType: Int = 102,
    val familyName: String = "X1-Hybrid-LV",
    val inverterSn: String = "",
    val moduleSn: String = "",
    val dspVersion: String = "",
    val armVersion: String = "",
    val protocolMode: ProtocolMode = ProtocolMode.LEGACY_HTTP,
    val runModeCode: Int = 2,
    val runModeLabel: String = "Normal",
    val modeCategory: ModeCategory = ModeCategory.NORMAL,
    val isEps: Boolean = false,
    val hasPv: Boolean = true,
    val hasBattery: Boolean = true,
    val isPvOnly: Boolean = false,
    val hasMeter1: Boolean = true,
    val showFeedinData: Boolean = true,
    val showLoadData: Boolean = true,
    val solarW: Int = 0,
    val batteryW: Int = 0,
    val feedInW: Int = 0,
    val gridW: Int = 0,
    val loadW: Int = 0,
    val yieldTodayKwh: Double = 0.0,
    val yieldTotalKwh: Double = 0.0,
    val feedInEnergyKwh: Double = 0.0,
    val consumeEnergyKwh: Double = 0.0,
    val pvStrings: List<PvStringReading> = emptyList(),
    val battery: BatteryTelemetry? = null,
    val gridPhases: List<AcPhaseReading> = emptyList(),
    val epsPhases: List<AcPhaseReading> = emptyList(),
    val thirdDevice: ThirdDeviceTelemetry? = null,
    val flowFlags: EnergyFlowFlags = EnergyFlowFlags(),
    val activeAlarms: List<AlarmEntry> = emptyList(),
    val timestampMs: Long = System.currentTimeMillis(),
) {
    /**
     * Effective signed grid exchange shown on the Grid tile and used for grid import alerts.
     * Positive = exporting to grid, negative = importing from grid.
     * EPS is islanded, so grid exchange is reported as 0 even if leftover meter or EPS watts remain.
     */
    val displayedGridW: Int
        get() = when {
            isEps -> 0
            showFeedinData || feedInW != 0 -> feedInW
            else -> gridW
        }

    /** Effective house consumption displayed on the Home tile (clamped non-negative for display). */
    val displayedLoadW: Int
        get() = if (showLoadData) abs(loadW) else abs(solarW - displayedGridW)

    /** Power drawn from the grid in watts, or 0 while exporting / off-grid. */
    val gridImportW: Int
        get() = if (displayedGridW < 0) -displayedGridW else 0

    /** Power exported to the grid in watts, or 0 while importing. */
    val gridExportW: Int
        get() = if (displayedGridW > 0) displayedGridW else 0

    /** Compatibility view for legacy callers/tests expecting the 2-field reading. */
    fun toLegacyReading(): InverterReading = InverterReading(solarW = solarW, gridW = displayedGridW)
}

/**
 * Legacy 2-field snapshot kept for backwards compatibility with existing unit tests and simple previews.
 *
 * @property solarW power produced by the PV array.
 * @property gridW power exchanged with the grid: positive when exporting, negative when importing.
 */
data class InverterReading(val solarW: Int, val gridW: Int) {

    /** Power the house is consuming: everything produced, minus what is exported. */
    val loadW: Int get() = solarW - gridW

    /** Power drawn from the grid, or 0 while exporting. */
    val gridImportW: Int get() = if (gridW < 0) -gridW else 0

    fun toSnapshot(
        batteryW: Int = 0,
        batterySoc: Int? = null,
        hasBattery: Boolean = batterySoc != null || batteryW != 0,
    ): InverterSnapshot {
        val computedLoad = (solarW - gridW - batteryW).coerceAtLeast(0)
        return InverterSnapshot(
            hasBattery = hasBattery,
            solarW = solarW,
            batteryW = batteryW,
            feedInW = gridW,
            gridW = solarW - batteryW,
            loadW = computedLoad,
            battery = if (hasBattery) {
                BatteryTelemetry(
                    socPercent = batterySoc,
                    voltageV = null,
                    temperatureC = null,
                    powerW = batteryW,
                    throughputKwh = null,
                    secondPack = null,
                )
            } else {
                null
            },
            flowFlags = EnergyFlowFlags.compute(
                feedIn = gridW.toDouble(),
                grid = (solarW - batteryW).toDouble(),
                pv = solarW.toDouble(),
                battery = batteryW.toDouble(),
                loadPower = computedLoad.toDouble(),
                hasMeter1 = true,
            ),
        )
    }

    companion object {
        private const val SOLAR_INDEX = 9
        private const val GRID_LOW_INDEX = 29
        private const val GRID_HIGH_INDEX = 30

        /** Builds a reading from the `Data` array of a type-102 `ReadRealTimeData` response. */
        fun fromRealTimeData(data: List<Int>): InverterReading {
            if (data.size <= GRID_HIGH_INDEX) {
                throw IOException("Real-time data has ${data.size} values, expected more than $GRID_HIGH_INDEX")
            }
            val gridW = (RegisterFormulaEvaluator.bit32(0, data[GRID_LOW_INDEX], data[GRID_HIGH_INDEX]) / 10L).toInt()
            return InverterReading(solarW = data[SOLAR_INDEX], gridW = gridW)
        }

        /** Joins two unsigned 16-bit registers into one signed 32-bit value. */
        internal fun signed32(low: Int, high: Int): Int =
            RegisterFormulaEvaluator.bit32(0, low, high).toInt()
    }
}
