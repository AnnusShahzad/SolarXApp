package io.github.annusshahzad.solarx.ui

import io.github.annusshahzad.solarx.data.GridAlert
import io.github.annusshahzad.solarx.data.InverterReading
import io.github.annusshahzad.solarx.data.InverterSnapshot
import io.github.annusshahzad.solarx.ui.login.LoginError
import io.github.annusshahzad.solarx.ui.login.typedLoginSerial
import io.github.annusshahzad.solarx.ui.login.validateLogin
import io.github.annusshahzad.solarx.data.PowerSample
import io.github.annusshahzad.solarx.ui.monitor.MonitorUiState
import io.github.annusshahzad.solarx.ui.monitor.TrackId
import io.github.annusshahzad.solarx.ui.monitor.UnitFormatter
import io.github.annusshahzad.solarx.data.SettingsRepository
import io.github.annusshahzad.solarx.ui.monitor.parsePollIntervalMs
import io.github.annusshahzad.solarx.ui.monitor.parseThreshold
import io.github.annusshahzad.solarx.ui.monitor.remainingPollDelayMs
import io.github.annusshahzad.solarx.ui.monitor.resolveActiveTracks
import io.github.annusshahzad.solarx.ui.monitor.signedPowerScale
import io.github.annusshahzad.solarx.ui.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UiLogicTest {

    @Test
    fun `login validation reports the first problem`() {
        assertEquals(LoginError.MissingFields, validateLogin(host = "", serial = "SABC"))
        assertEquals(LoginError.MissingFields, validateLogin(host = "192.168.10.10", serial = " "))
        assertEquals(LoginError.SerialHasSpaces, validateLogin(host = "192.168.10.10", serial = "SAB C"))
        assertEquals(LoginError.InvalidAddress, validateLogin(host = "192.168.10.10/x", serial = "SABC"))
        assertNull(validateLogin(host = "192.168.10.10", serial = "SABC"))
        assertNull(validateLogin(host = "https://192.168.100.13", serial = "SSFRXPLCGL"))
        assertNull(validateLogin(host = "192.168.100.13", serial = "Test1234"))
    }

    @Test
    fun `password serial keeps mixed case as typed`() {
        assertEquals("Test1234", typedLoginSerial("Test1234"))
        assertEquals("ssFrXpLcGl", typedLoginSerial("ssFrXpLcGl"))
        assertEquals("ABC", typedLoginSerial("ABC"))
    }

    @Test
    fun `grid alert fires only when enabled and import exceeds the threshold`() {
        val importing600 = InverterReading(solarW = 0, gridW = -600).toSnapshot()
        val alert = GridAlert(enabled = true, thresholdW = 500)

        assertTrue(MonitorUiState(snapshot = importing600, gridAlert = alert).isGridAlertActive)
        assertFalse(MonitorUiState(snapshot = importing600, gridAlert = alert.copy(enabled = false)).isGridAlertActive)
        assertFalse(MonitorUiState(snapshot = importing600, gridAlert = alert.copy(thresholdW = 600)).isGridAlertActive)
        assertFalse(MonitorUiState(snapshot = InverterReading(0, 900).toSnapshot(), gridAlert = alert).isGridAlertActive)
        assertFalse(MonitorUiState(snapshot = null, gridAlert = alert).isGridAlertActive)
    }

    @Test
    fun `threshold must be a positive whole number`() {
        assertEquals(250, parseThreshold("250"))
        assertEquals(250, parseThreshold(" 250 "))
        assertNull(parseThreshold("0"))
        assertNull(parseThreshold("-5"))
        assertNull(parseThreshold("2.5"))
        assertNull(parseThreshold(""))
        assertNull(parseThreshold("99999999999"))
    }

    @Test
    fun `poll interval ms must be whole numbers inside the safe range`() {
        assertEquals(500, parsePollIntervalMs("500"))
        assertEquals(5_000, parsePollIntervalMs(" 5000 "))
        assertEquals(60_000, parsePollIntervalMs("60000"))
        assertNull(parsePollIntervalMs("499"))
        assertNull(parsePollIntervalMs("60001"))
        assertNull(parsePollIntervalMs("0"))
        assertNull(parsePollIntervalMs("-1000"))
        assertNull(parsePollIntervalMs("2.5"))
        assertNull(parsePollIntervalMs(""))
        assertEquals(SettingsRepository.DEFAULT_POLL_MS, parsePollIntervalMs("5000"))
    }

    @Test
    fun `unit formatter auto-scales W to kW and kWh to MWh`() {
        assertEquals("360 W", UnitFormatter.formatPower(360).combined)
        assertEquals("3.25 kW", UnitFormatter.formatPower(3_250).combined)
        assertEquals("12.4 kW", UnitFormatter.formatPower(12_400).combined)
        assertEquals("12.4 kWh", UnitFormatter.formatEnergy(12.4).combined)
        assertEquals("4.52 MWh", UnitFormatter.formatEnergy(4_520.0).combined)
    }

    @Test
    fun `resolveActiveTracks illuminates Grid to Home cleanly for sample_png scenario`() {
        val sampleLike = InverterSnapshot(
            hasBattery = true,
            solarW = 0,
            batteryW = 0,
            feedInW = -360,
            gridW = 0,
            loadW = 360,
        )
        val tracks = resolveActiveTracks(sampleLike)
        assertEquals(1, tracks.size)
        assertEquals(TrackId.GRID_HOME, tracks[0].id)
        assertFalse(tracks[0].reverse)
    }

    @Test
    fun `signed power scale uses absolute peaks and a 500 W floor`() {
        val samples = listOf(
            PowerSample(1L, solarW = 100, batteryW = -800, batterySoc = 50, gridW = 200, loadW = 400),
            PowerSample(2L, solarW = 50, batteryW = 100, batterySoc = 51, gridW = -900, loadW = 300),
        )
        assertEquals(900, signedPowerScale(samples))
        assertEquals(500, signedPowerScale(emptyList()))
    }

    @Test
    fun `monitor state carries theme mode`() {
        assertEquals(ThemeMode.SYSTEM, MonitorUiState().themeMode)
        assertEquals(ThemeMode.DARK, MonitorUiState(themeMode = ThemeMode.DARK).themeMode)
    }

    @Test
    fun `poll delay keeps a 500 ms cadence and does not add extra wait after a slow read`() {
        assertEquals(380L, remainingPollDelayMs(elapsedMs = 120L, intervalMs = 500))
        assertEquals(0L, remainingPollDelayMs(elapsedMs = 500L, intervalMs = 500))
        assertEquals(0L, remainingPollDelayMs(elapsedMs = 740L, intervalMs = 500))
    }

    @Test
    fun `EPS snapshot never reports grid export or import`() {
        val eps = InverterSnapshot(
            isEps = true,
            showFeedinData = false,
            feedInW = 1_800,
            gridW = 950,
            loadW = 950,
            modeCategory = io.github.annusshahzad.solarx.data.ModeCategory.EPS,
        )
        assertEquals(0, eps.displayedGridW)
        assertEquals(0, eps.gridExportW)
        assertEquals(0, eps.gridImportW)
        assertFalse(MonitorUiState(snapshot = eps, gridAlert = GridAlert(enabled = true, thresholdW = 1)).isGridAlertActive)

        val tracks = resolveActiveTracks(eps.copy(solarW = 1_200, batteryW = -400))
        assertFalse(tracks.any { it.id == TrackId.SOLAR_GRID || it.id == TrackId.BATTERY_GRID })
    }
}
