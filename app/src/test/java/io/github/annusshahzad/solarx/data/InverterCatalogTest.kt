package io.github.annusshahzad.solarx.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class InverterCatalogTest {

    private fun loadCatalog(): InverterCatalog {
        fun read(name: String): String {
            val candidates = listOf(File("src/main/assets/$name"), File("app/src/main/assets/$name"))
            return candidates.first { it.exists() }.readText(Charsets.UTF_8)
        }
        return InverterCatalog.fromJson(read("inverter_types.json"), read("capability_flags.json"))
    }

    @Test
    fun `decodes X1-Hybrid-LV type 102 with solar, battery, grid import, and yields`() {
        val catalog = loadCatalog()
        val regs = IntArray(100)
        regs[0] = 2310   // GridAVoltage = 231.0 V
        regs[1] = 16     // GridACurrent = 1.6 A
        regs[2] = 0      // GridAPower = 0 W
        regs[3] = 5000   // FreqacA = 50.00 Hz
        regs[9] = 0      // PowerDc1 = 0 W
        regs[10] = 0     // PowerDc2 = 0 W
        regs[12] = 2     // RunMode = Normal Mode
        regs[14] = 45200 // Yield_Total low = 4520.0 kWh
        regs[18] = 124   // Yield_Today = 12.4 kWh
        regs[20] = 524   // BatteryVoltage = 52.4 V
        regs[22] = 0     // BAT_Power = 0 W
        // feedInPower = -3600 * 0.1 = -360 W (importing 360 W, matching sample.png)
        regs[29] = (-3600) and 0xFFFF
        regs[30] = 0xFFFF
        regs[59] = 24    // BatteryTemperature = 24 C
        regs[68] = 310   // BatteryCapacity = 31.0%

        val snap = catalog.decodeSnapshot(
            registers = regs,
            inverterType = 102,
            inverterSn = "HL1060K1078003",
            moduleSn = "SSFRXPLCGL",
            protocolMode = ProtocolMode.LEGACY_HTTPS,
        )

        assertEquals("X1-Hybrid-LV", snap.familyName)
        assertEquals("Normal", snap.runModeLabel)
        assertEquals(ModeCategory.NORMAL, snap.modeCategory)
        assertTrue(snap.hasPv)
        assertTrue(snap.hasBattery)
        assertEquals(0, snap.solarW)
        assertEquals(0, snap.batteryW)
        assertEquals(-360, snap.feedInW)
        assertEquals(360, snap.displayedLoadW)
        assertEquals(360, snap.gridImportW)
        assertEquals(31, snap.battery?.socPercent)
        assertEquals(12.4, snap.yieldTodayKwh, 1e-6)
        assertEquals(4520.0, snap.yieldTotalKwh, 1e-6)
        assertTrue(snap.flowFlags.gridToLoad)
    }

    @Test
    fun `decodes 3-phase X3-Hybrid G4 type 14 and PV-only Mini G5 type 112`() {
        val catalog = loadCatalog()
        val regs14 = IntArray(180)
        regs14[6] = 1000 // GridAPower
        regs14[7] = 1000 // GridBPower
        regs14[8] = 1000 // GridCPower
        regs14[14] = 2500 // PowerDc1
        regs14[15] = 1500 // PowerDc2
        regs14[19] = 2    // RunMode Normal
        regs14[34] = 1000 // feedInPower +1000 W (exporting)
        regs14[41] = 500  // BAT_Power +500 W (charging)
        regs14[103] = 82  // BatteryCapacity 82%

        val snap14 = catalog.decodeSnapshot(regs14, 14)
        assertEquals("X3-Hybrid G4", snap14.familyName)
        assertEquals(4000, snap14.solarW)
        assertEquals(3000, snap14.gridW)
        assertEquals(1000, snap14.feedInW)
        assertEquals(2000, snap14.loadW)
        assertEquals(82, snap14.battery?.socPercent)
        assertEquals(3, snap14.gridPhases.size)
        assertTrue(snap14.flowFlags.pvToInverter)
        assertTrue(snap14.flowFlags.inverterToBattery)
        assertTrue(snap14.flowFlags.inverterToGrid)

        val regs112 = IntArray(60)
        regs112[30] = 1800
        regs112[52] = 2
        val snap112 = catalog.decodeSnapshot(regs112, 112)
        assertFalse(snap112.hasBattery)
        assertNull(snap112.battery)
        assertEquals(1800, snap112.solarW)
    }

    @Test
    fun `uses raw legacy profile when inverterType is below 8 and transportType is not 1`() {
        val catalog = loadCatalog()
        val regs = IntArray(80)
        regs[6] = 1500  // AC power
        regs[8] = 11    // Yield_Today
        regs[9] = 420   // Yield_Total
        regs[10] = 300  // feedIn
        regs[11] = 1000 // PV1
        regs[12] = 800  // PV2
        regs[15] = 200  // battery
        regs[68] = 2    // Normal

        val snap = catalog.decodeSnapshot(regs, inverterType = 3, transportType = 0)
        assertEquals(1800, snap.solarW)
        assertEquals(200, snap.batteryW)
        assertEquals(300, snap.feedInW)
        assertEquals(1200, snap.loadW)
        assertEquals(11.0, snap.yieldTodayKwh, 1e-6)
        assertNotNull(catalog.faultDescription(102, 1))
        assertEquals("Isolation Fault", catalog.faultDescription(102, 1))
    }

    @Test
    fun `EPS mode does not treat leftover feed-in or EPS watts as grid export`() {
        val catalog = loadCatalog()
        for (mode in listOf(6, 7)) {
            val regs = IntArray(100)
            regs[2] = 420      // GridAPower
            regs[12] = mode    // EPS check / EPS mode
            regs[29] = 18_000  // feedInPower = +1800 W leftover meter export
            regs[30] = 0
            regs[41] = 2300    // EPSAVoltage
            regs[42] = 15      // EPSACurrent
            regs[43] = 950     // EPSAPower

            val snap = catalog.decodeSnapshot(regs, inverterType = 102)
            assertTrue(snap.isEps)
            assertEquals(ModeCategory.EPS, snap.modeCategory)
            assertEquals(1_800, snap.feedInW)
            assertEquals(950, snap.gridW)
            assertEquals(0, snap.displayedGridW)
            assertEquals(0, snap.gridExportW)
            assertEquals(0, snap.gridImportW)
            assertFalse(snap.showFeedinData)
        }
    }
}
