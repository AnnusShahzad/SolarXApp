package io.github.annusshahzad.solarx.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import kotlin.math.roundToInt

/** Metadata, parser formulas, operating modes and fault codes for one SolaX inverter type. */
data class InverterTypeProfile(
    val type: Int,
    val family: String,
    val dataProfile: String,
    val parserGroup: String,
    val workModeGroup: Int,
    val fields: Map<String, String>,
    val workModes: Map<Int, String>,
    val faultCodes: Map<Int, String>,
)

/** Capability and display rules loaded from `capability_flags.json`. */
data class CapabilityRules(
    val noPvTypes: Set<Int>,
    val noBatteryTypes: Set<Int>,
    val pvOnlyConfigTypes: Set<Int>,
    val alwaysPvOnlyTypes: Set<Int>,
    val defaultEpsModes: Set<Int>,
    val epsModeOverrides: Map<Int, Set<Int>>,
    val alwaysShowFeedinTypes: Set<Int>,
    val alwaysShowLoadTypes: Set<Int>,
    val thirdDeviceTypes: Set<Int>,
    val generatorTypes: Set<Int>,
    val solarInverterTypes: Set<Int>,
) {
    fun hasPv(type: Int): Boolean = type !in noPvTypes
    fun hasBattery(type: Int): Boolean = type !in noBatteryTypes
    fun isPvOnly(type: Int, configStatus0: Int): Boolean =
        (type in pvOnlyConfigTypes && configStatus0 == 1) || type in alwaysPvOnlyTypes

    fun isEps(type: Int, runMode: Int): Boolean =
        runMode in (epsModeOverrides[type] ?: defaultEpsModes)

    fun showFeedinData(type: Int, hasMeter1: Boolean, isEps: Boolean): Boolean =
        (hasMeter1 || type in alwaysShowFeedinTypes) && !isEps

    fun showLoadData(type: Int, hasMeter1: Boolean): Boolean =
        hasMeter1 || type in alwaysShowLoadTypes

    fun hasThirdDevice(
        type: Int,
        genPower: Double,
        genEnergy: Double,
        solarInvPower: Double,
        solarInvEnergy: Double,
    ): Boolean = type in thirdDeviceTypes &&
        (genPower > 0 || genEnergy > 0 || solarInvPower > 0 || solarInvEnergy > 0)

    fun showGeneratorInfo(type: Int, genPower: Double, genEnergy: Double): Boolean =
        type in generatorTypes && (genPower > 0 || genEnergy > 0)

    fun showSolarInverterInfo(type: Int, solarInvPower: Double, solarInvEnergy: Double): Boolean =
        type in solarInverterTypes && (solarInvPower > 0 || solarInvEnergy > 0)

    companion object {
        fun fromJson(json: String): CapabilityRules {
            val flags = JSONObject(json).getJSONObject("flags")
            val isEpsObj = flags.getJSONObject("isEps")
            val overridesJson = isEpsObj.optJSONObject("typeOverrides")
            val overrides = mutableMapOf<Int, Set<Int>>()
            if (overridesJson != null) {
                for (key in overridesJson.keys()) {
                    overrides[key.toInt()] = overridesJson.getJSONArray(key).toIntSet()
                }
            }
            return CapabilityRules(
                noPvTypes = flags.getJSONObject("hasPV").getJSONArray("excludedTypes").toIntSet(),
                noBatteryTypes = flags.getJSONObject("hasBattery").getJSONArray("excludedTypes").toIntSet(),
                pvOnlyConfigTypes = flags.getJSONObject("isPvOnly").getJSONArray("types").toIntSet(),
                alwaysPvOnlyTypes = flags.getJSONObject("isPvOnly").getJSONArray("alwaysPvOnlyTypes").toIntSet(),
                defaultEpsModes = isEpsObj.getJSONArray("defaultModes").toIntSet(),
                epsModeOverrides = overrides,
                alwaysShowFeedinTypes = flags.getJSONObject("showFeedinData").getJSONArray("types").toIntSet(),
                alwaysShowLoadTypes = flags.getJSONObject("showLoadData").getJSONArray("types").toIntSet(),
                thirdDeviceTypes = flags.getJSONObject("hasThirdDevice").getJSONArray("types").toIntSet(),
                generatorTypes = flags.getJSONObject("showGeneratorInfo").getJSONArray("types").toIntSet(),
                solarInverterTypes = flags.getJSONObject("showSolarInverterInfo").getJSONArray("types").toIntSet(),
            )
        }

        private fun JSONArray.toIntSet(): Set<Int> =
            buildSet(length()) { repeat(length()) { add(getInt(it)) } }
    }
}

/**
 * Multi-type inverter catalog supporting all 56 documented SolaX types, extra G5/mini route types,
 * and the raw legacy register profile (types below 8 with transport type != 1).
 */
class InverterCatalog(
    val types: Map<Int, InverterTypeProfile>,
    val extraFamilies: Map<Int, String>,
    val capabilities: CapabilityRules,
) {
    fun profileFor(type: Int): InverterTypeProfile? = types[type]

    fun familyName(type: Int): String =
        types[type]?.family ?: extraFamilies[type] ?: "SolaX Inverter (Type $type)"

    fun faultDescription(type: Int, faultCode: Int): String =
        types[type]?.faultCodes?.get(faultCode) ?: "Fault #$faultCode"

    /**
     * Builds an [InverterSnapshot] from a register array and header metadata.
     *
     * Follows Findings.md sections 6 and 7:
     * - Uses the type parser profile when `transportType == 1` or `inverterType >= 8`.
     * - Uses the raw legacy profile when `inverterType < 8` and `transportType != 1`.
     * - Falls back to type 102 if an unrecognized type reports registers with length >= 35.
     */
    fun decodeSnapshot(
        registers: IntArray,
        inverterType: Int,
        transportType: Int = 1,
        inverterSn: String = "",
        moduleSn: String = "",
        dspVersion: String = "",
        armVersion: String = "",
        protocolMode: ProtocolMode = ProtocolMode.LEGACY_HTTP,
        activeAlarms: List<AlarmEntry> = emptyList(),
    ): InverterSnapshot {
        val useRawLegacy = inverterType in 1..7 && transportType != 1
        if (useRawLegacy) {
            return decodeRawLegacy(
                registers = registers,
                inverterType = inverterType,
                inverterSn = inverterSn,
                moduleSn = moduleSn,
                dspVersion = dspVersion,
                armVersion = armVersion,
                protocolMode = protocolMode,
                activeAlarms = activeAlarms,
            )
        }

        val profile = types[inverterType] ?: types[DEFAULT_FALLBACK_TYPE]
        if (profile == null) {
            return decodeRawLegacy(
                registers = registers,
                inverterType = inverterType,
                inverterSn = inverterSn,
                moduleSn = moduleSn,
                dspVersion = dspVersion,
                armVersion = armVersion,
                protocolMode = protocolMode,
                activeAlarms = activeAlarms,
            )
        }

        val values = HashMap<String, FormulaValue>(profile.fields.size)
        for ((field, formula) in profile.fields) {
            values[field] = RegisterFormulaEvaluator.evaluate(formula, registers)
        }

        fun num(name: String): Double =
            (values[name] as? FormulaValue.NumberValue)?.value?.takeIf { it.isFinite() } ?: 0.0

        fun optNum(name: String): Double? =
            if (name in profile.fields) num(name) else null

        val pvStrings = buildList {
            for (i in 1..12) {
                val pKey = "PowerDc$i"
                val vKey = "Vdc$i"
                val cKey = "Idc$i"
                if (pKey in profile.fields || vKey in profile.fields || cKey in profile.fields) {
                    val v = num(vKey)
                    val c = num(cKey)
                    val p = if (pKey in profile.fields) num(pKey) else v * c
                    add(PvStringReading(index = i, voltageV = v, currentA = c, powerW = p.roundToInt()))
                }
            }
        }
        val pvTotal = (1..12).sumOf { i -> num("PowerDc$i") }
        val batteryPower = num("BAT_Power")
        val feedInPower = num("feedInPower")
        val gridAcPower = num("GridAPower") + num("GridBPower") + num("GridCPower")
        val epsPower = num("EPSAPower") + num("EPSBPower") + num("EPSCPower")
        val thirdPower = num("TotalThirdDevicePower")
        val yieldToday = num("Yield_Today")
        val yieldTotal = num("Yield_Total")
        val feedInEnergy = num("FeedInEnergy")
        val consumeEnergy = num("ConsumeEnergy")
        val runModeCode = num("RunMode").roundToInt()

        val configStatus0 = (values["InverterConfigStatus"] as? FormulaValue.BitsValue)
            ?.bits?.firstOrNull() ?: 0

        val effectiveType = inverterType.takeIf { it > 0 } ?: profile.type
        val hasPv = capabilities.hasPv(effectiveType)
        val hasBattery = capabilities.hasBattery(effectiveType)
        val isPvOnly = capabilities.isPvOnly(effectiveType, configStatus0)
        val isEps = capabilities.isEps(effectiveType, runModeCode)
        var hasMeter1 = feedInPower != 0.0 || feedInEnergy != 0.0 || consumeEnergy != 0.0

        val effectiveGrid = if (isEps) {
            hasMeter1 = true
            epsPower
        } else {
            gridAcPower
        }

        val showFeedinData = capabilities.showFeedinData(effectiveType, hasMeter1, isEps)
        val showLoadData = capabilities.showLoadData(effectiveType, hasMeter1)

        val loadPower = if (isEps) {
            effectiveGrid + thirdPower
        } else {
            effectiveGrid + thirdPower - feedInPower
        }

        val genPower = num("GenPower")
        val genEnergy = num("GenEnergy")
        val solarInvPower = num("solarInverterPower")
        val solarInvEnergy = num("solarInverterEnergy")
        val hasThirdDevice = capabilities.hasThirdDevice(
            effectiveType, genPower, genEnergy, solarInvPower, solarInvEnergy
        )

        val flowFlags = EnergyFlowFlags.compute(
            feedIn = feedInPower,
            grid = effectiveGrid,
            pv = pvTotal,
            battery = batteryPower,
            loadPower = loadPower,
            hasMeter1 = hasMeter1,
            third = if (hasThirdDevice) thirdPower else null,
        )

        val batteryTelemetry = if (hasBattery && !isPvOnly) {
            val soc = optNum("BatteryCapacity") ?: optNum("BatteryCapacity1")
            val voltage = optNum("BatteryVoltage") ?: optNum("BatteryVoltage1")
            val temp = optNum("BatteryTemperature") ?: optNum("BatteryTemperature1")
            val pack2Present = "BatteryCapacity2" in profile.fields ||
                "BatteryVoltage2" in profile.fields ||
                "BAT_Power2" in profile.fields
            val pack2 = if (pack2Present) {
                BatteryPackReading(
                    socPercent = optNum("BatteryCapacity2")?.roundToInt(),
                    voltageV = optNum("BatteryVoltage2"),
                    temperatureC = optNum("BatteryTemperature2"),
                    powerW = optNum("BAT_Power2")?.roundToInt(),
                )
            } else {
                null
            }
            BatteryTelemetry(
                socPercent = soc?.roundToInt()?.coerceIn(0, 100),
                voltageV = voltage,
                temperatureC = temp,
                powerW = batteryPower.roundToInt(),
                throughputKwh = optNum("Bthroughputs"),
                secondPack = pack2,
            )
        } else {
            null
        }

        val gridPhases = buildList {
            if ("GridAVoltage" in profile.fields || "GridAPower" in profile.fields) {
                add(
                    AcPhaseReading(
                        phase = "L1",
                        voltageV = num("GridAVoltage"),
                        currentA = num("GridACurrent"),
                        powerW = num("GridAPower").roundToInt(),
                        frequencyHz = optNum("FreqacA"),
                    )
                )
            }
            if ("GridBVoltage" in profile.fields || "GridBPower" in profile.fields) {
                add(
                    AcPhaseReading(
                        phase = "L2",
                        voltageV = num("GridBVoltage"),
                        currentA = num("GridBCurrent"),
                        powerW = num("GridBPower").roundToInt(),
                        frequencyHz = optNum("FreqacB"),
                    )
                )
            }
            if ("GridCVoltage" in profile.fields || "GridCPower" in profile.fields) {
                add(
                    AcPhaseReading(
                        phase = "L3",
                        voltageV = num("GridCVoltage"),
                        currentA = num("GridCCurrent"),
                        powerW = num("GridCPower").roundToInt(),
                        frequencyHz = optNum("FreqacC"),
                    )
                )
            }
        }

        val epsPhases = buildList {
            if ("EPSAVoltage" in profile.fields || "EPSAPower" in profile.fields) {
                add(
                    AcPhaseReading(
                        phase = "EPS L1",
                        voltageV = num("EPSAVoltage"),
                        currentA = num("EPSACurrent"),
                        powerW = num("EPSAPower").roundToInt(),
                        frequencyHz = null,
                    )
                )
            }
            if ("EPSBVoltage" in profile.fields || "EPSBPower" in profile.fields) {
                add(
                    AcPhaseReading(
                        phase = "EPS L2",
                        voltageV = num("EPSBVoltage"),
                        currentA = num("EPSBCurrent"),
                        powerW = num("EPSBPower").roundToInt(),
                        frequencyHz = null,
                    )
                )
            }
            if ("EPSCVoltage" in profile.fields || "EPSCPower" in profile.fields) {
                add(
                    AcPhaseReading(
                        phase = "EPS L3",
                        voltageV = num("EPSCVoltage"),
                        currentA = num("EPSCCurrent"),
                        powerW = num("EPSCPower").roundToInt(),
                        frequencyHz = null,
                    )
                )
            }
        }

        val rawMode = profile.workModes[runModeCode]
        val normalizedMode = normalizeModeLabel(rawMode, runModeCode)
        val modeCategory = classifyMode(normalizedMode, runModeCode, isEps)

        val thirdDeviceTelemetry = if (hasThirdDevice) {
            ThirdDeviceTelemetry(
                totalPowerW = thirdPower.roundToInt(),
                totalYieldKwh = (values["TotalThirdDeviceYield"] as? FormulaValue.NumberValue)?.value,
                generatorPowerW = if (capabilities.showGeneratorInfo(effectiveType, genPower, genEnergy)) {
                    genPower.roundToInt()
                } else {
                    null
                },
                generatorEnergyKwh = if (capabilities.showGeneratorInfo(effectiveType, genPower, genEnergy)) {
                    genEnergy
                } else {
                    null
                },
                solarInverterPowerW = if (capabilities.showSolarInverterInfo(effectiveType, solarInvPower, solarInvEnergy)) {
                    solarInvPower.roundToInt()
                } else {
                    null
                },
                solarInverterEnergyKwh = if (capabilities.showSolarInverterInfo(effectiveType, solarInvPower, solarInvEnergy)) {
                    solarInvEnergy
                } else {
                    null
                },
            )
        } else {
            null
        }

        return InverterSnapshot(
            inverterType = effectiveType,
            familyName = familyName(effectiveType),
            inverterSn = inverterSn,
            moduleSn = moduleSn,
            dspVersion = dspVersion,
            armVersion = armVersion,
            protocolMode = protocolMode,
            runModeCode = runModeCode,
            runModeLabel = normalizedMode,
            modeCategory = modeCategory,
            isEps = isEps,
            hasPv = hasPv,
            hasBattery = hasBattery && !isPvOnly,
            isPvOnly = isPvOnly,
            hasMeter1 = hasMeter1,
            showFeedinData = showFeedinData,
            showLoadData = showLoadData,
            solarW = pvTotal.roundToInt(),
            batteryW = batteryPower.roundToInt(),
            feedInW = feedInPower.roundToInt(),
            gridW = effectiveGrid.roundToInt(),
            loadW = loadPower.roundToInt(),
            yieldTodayKwh = yieldToday,
            yieldTotalKwh = yieldTotal,
            feedInEnergyKwh = feedInEnergy,
            consumeEnergyKwh = consumeEnergy,
            pvStrings = pvStrings,
            battery = batteryTelemetry,
            gridPhases = gridPhases,
            epsPhases = epsPhases,
            thirdDevice = thirdDeviceTelemetry,
            flowFlags = flowFlags,
            activeAlarms = activeAlarms,
        )
    }

    /** Raw legacy profile from Findings.md section 7.4 for types < 8 when transportType != 1. */
    private fun decodeRawLegacy(
        registers: IntArray,
        inverterType: Int,
        inverterSn: String,
        moduleSn: String,
        dspVersion: String,
        armVersion: String,
        protocolMode: ProtocolMode,
        activeAlarms: List<AlarmEntry>,
    ): InverterSnapshot {
        fun reg(index: Int): Int = if (index in registers.indices) registers[index] else 0
        fun signed(index: Int): Int = RegisterFormulaEvaluator.bit16(0, reg(index)).toInt()

        val yieldToday = reg(8).toDouble()
        val yieldTotal = reg(9).toDouble()
        val pv = reg(11) + reg(12)
        val battery = signed(15)
        val feedIn = signed(10)
        val rawGrid = signed(43) + signed(44) + signed(45)
        val modeCode = reg(68)
        val isEps = modeCode == 7
        val grid = if (isEps) signed(55) else rawGrid
        val loadPower = signed(6) - feedIn
        val hasMeter1 = !(feedIn != 0 || reg(41) != 0 || reg(42) != 0)
        val profile = types[inverterType]
        val rawMode = profile?.workModes?.get(modeCode)
        val normalizedMode = normalizeModeLabel(rawMode, modeCode)
        val flowFlags = EnergyFlowFlags.compute(
            feedIn = feedIn.toDouble(),
            grid = grid.toDouble(),
            pv = pv.toDouble(),
            battery = battery.toDouble(),
            loadPower = loadPower.toDouble(),
            hasMeter1 = hasMeter1,
            third = null,
        )
        val hasBattery = capabilities.hasBattery(inverterType)
        return InverterSnapshot(
            inverterType = inverterType,
            familyName = familyName(inverterType),
            inverterSn = inverterSn,
            moduleSn = moduleSn,
            dspVersion = dspVersion,
            armVersion = armVersion,
            protocolMode = protocolMode,
            runModeCode = modeCode,
            runModeLabel = normalizedMode,
            modeCategory = classifyMode(normalizedMode, modeCode, isEps),
            isEps = isEps,
            hasPv = capabilities.hasPv(inverterType),
            hasBattery = hasBattery,
            isPvOnly = false,
            hasMeter1 = hasMeter1,
            showFeedinData = hasMeter1 && !isEps,
            showLoadData = hasMeter1,
            solarW = pv,
            batteryW = battery,
            feedInW = feedIn,
            gridW = grid,
            loadW = loadPower,
            yieldTodayKwh = yieldToday,
            yieldTotalKwh = yieldTotal,
            feedInEnergyKwh = 0.0,
            consumeEnergyKwh = 0.0,
            pvStrings = listOf(
                PvStringReading(1, 0.0, 0.0, reg(11)),
                PvStringReading(2, 0.0, 0.0, reg(12)),
            ),
            battery = if (hasBattery) BatteryTelemetry(null, null, null, battery, null, null) else null,
            gridPhases = emptyList(),
            epsPhases = emptyList(),
            thirdDevice = null,
            flowFlags = flowFlags,
            activeAlarms = activeAlarms,
        )
    }

    companion object {
        const val DEFAULT_FALLBACK_TYPE = 102

        fun fromAssets(context: Context): InverterCatalog {
            val typesJson = context.assets.open("inverter_types.json").readUtf8()
            val flagsJson = context.assets.open("capability_flags.json").readUtf8()
            return fromJson(typesJson, flagsJson)
        }

        fun fromJson(typesJson: String, capabilityFlagsJson: String): InverterCatalog {
            val root = JSONObject(typesJson)
            val typesArray = root.getJSONArray("types")
            val profiles = LinkedHashMap<Int, InverterTypeProfile>(typesArray.length())
            for (i in 0 until typesArray.length()) {
                val obj = typesArray.getJSONObject(i)
                val type = obj.getInt("type")
                val fieldsObj = obj.getJSONObject("fields")
                val fields = LinkedHashMap<String, String>(fieldsObj.length())
                for (k in fieldsObj.keys()) {
                    fields[k] = fieldsObj.getString(k)
                }
                val modesObj = obj.optJSONObject("workMode")
                val modes = LinkedHashMap<Int, String>()
                if (modesObj != null) {
                    for (k in modesObj.keys()) {
                        k.toIntOrNull()?.let { modes[it] = modesObj.getString(k) }
                    }
                }
                val faultsObj = obj.optJSONObject("faultCodes")
                val faults = LinkedHashMap<Int, String>()
                if (faultsObj != null) {
                    for (k in faultsObj.keys()) {
                        k.toIntOrNull()?.let { faults[it] = faultsObj.getString(k) }
                    }
                }
                profiles[type] = InverterTypeProfile(
                    type = type,
                    family = obj.getString("family"),
                    dataProfile = obj.optString("dataProfile", "-"),
                    parserGroup = obj.optString("parserGroup", type.toString()),
                    workModeGroup = obj.optInt("workModeGroup", 0),
                    fields = fields,
                    workModes = modes,
                    faultCodes = faults,
                )
            }

            val extras = LinkedHashMap<Int, String>()
            val extraArray = root.optJSONArray("extraTypes")
            if (extraArray != null) {
                for (i in 0 until extraArray.length()) {
                    val obj = extraArray.getJSONObject(i)
                    extras[obj.getInt("type")] = obj.getString("family")
                }
            }

            return InverterCatalog(
                types = profiles,
                extraFamilies = extras,
                capabilities = CapabilityRules.fromJson(capabilityFlagsJson),
            )
        }

        private fun InputStream.readUtf8(): String = use { it.bufferedReader(Charsets.UTF_8).readText() }

        internal fun normalizeModeLabel(raw: String?, code: Int): String {
            if (raw.isNullOrBlank()) return defaultModeLabel(code)
            if (raw.contains('.')) {
                // Localization keys such as J3ULT_errormsg.2 or J1ESSHB2.RUN2
                return defaultModeLabel(code)
            }
            val cleaned = raw
                .replace("_x1g3", "")
                .replace("_x1g4", "")
                .replace("Standy", "Standby")
                .replace("Peotection", "Protection")
                .replace("Mmode", "Mode")
                .replace("_", " ")
                .trim()
            return when (cleaned.lowercase()) {
                "normal", "normal mode", "normalmode", "runmode" -> "Normal"
                "wait", "waiting", "wait mode", "waitmode" -> "Waiting"
                "check", "checking", "check mode", "checkmode" -> "Checking"
                "fault", "fault mode", "faultmode" -> "Fault"
                "permanent fault", "permanent fault mode", "permanentfaultmode" -> "Permanent Fault"
                "update", "upgrade", "update mode", "updatemode" -> "Updating"
                "eps", "eps mode", "epsmode" -> "EPS Mode"
                "eps check", "eps check mode", "epscheckmode", "eps waiting" -> "EPS Check"
                "idle", "idle mode", "idlemode" -> "Idle"
                "standby", "standby mode", "standbymode" -> "Standby"
                "self test", "selftest", "selftesting" -> "Self Test"
                else -> cleaned
            }
        }

        private fun defaultModeLabel(code: Int): String = when (code) {
            0 -> "Waiting"
            1 -> "Checking"
            2 -> "Normal"
            3 -> "Fault"
            4 -> "Permanent Fault"
            5 -> "Updating"
            6 -> "EPS Check"
            7 -> "EPS Mode"
            8 -> "Self Test"
            9 -> "Idle"
            10 -> "Standby"
            else -> "Mode $code"
        }

        internal fun classifyMode(label: String, code: Int, isEps: Boolean): ModeCategory {
            if (isEps) return ModeCategory.EPS
            val lower = label.lowercase()
            return when {
                "fault" in lower || "protect" in lower -> ModeCategory.FAULT
                "normal" in lower || "run" in lower || "gen" in lower -> ModeCategory.NORMAL
                "eps" in lower -> ModeCategory.EPS
                "update" in lower || "upgrade" in lower -> ModeCategory.UPDATE
                "standby" in lower || "idle" in lower || "off" in lower -> ModeCategory.STANDBY
                "wait" in lower || "check" in lower || "init" in lower -> ModeCategory.WAITING
                code == 2 -> ModeCategory.NORMAL
                code == 3 || code == 4 -> ModeCategory.FAULT
                else -> ModeCategory.WAITING
            }
        }
    }
}
