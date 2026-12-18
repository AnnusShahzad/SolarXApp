package io.github.annusshahzad.solarx.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import io.github.annusshahzad.solarx.R
import io.github.annusshahzad.solarx.data.AcPhaseReading
import io.github.annusshahzad.solarx.data.AlarmEntry
import io.github.annusshahzad.solarx.data.BatteryTelemetry
import io.github.annusshahzad.solarx.data.DailyEnergyRecord
import io.github.annusshahzad.solarx.data.GridAlert
import io.github.annusshahzad.solarx.data.InverterClient
import io.github.annusshahzad.solarx.data.InverterSnapshot
import io.github.annusshahzad.solarx.data.LocalSession
import io.github.annusshahzad.solarx.data.PowerSample
import io.github.annusshahzad.solarx.data.ProtocolMode
import io.github.annusshahzad.solarx.data.PvStringReading
import io.github.annusshahzad.solarx.ui.login.LoginError
import io.github.annusshahzad.solarx.ui.login.LoginScreen
import io.github.annusshahzad.solarx.ui.login.LoginUiState
import io.github.annusshahzad.solarx.ui.monitor.DashboardScreen
import io.github.annusshahzad.solarx.ui.monitor.DetailsScreen
import io.github.annusshahzad.solarx.ui.monitor.HistoryScreen
import io.github.annusshahzad.solarx.ui.monitor.HistorySection
import io.github.annusshahzad.solarx.ui.monitor.MonitorUiState
import io.github.annusshahzad.solarx.ui.monitor.SettingsScreen
import io.github.annusshahzad.solarx.ui.theme.SolarXTheme
import io.github.annusshahzad.solarx.ui.theme.ThemeMode
import org.junit.Rule
import org.junit.Test

/**
 * Golden screenshots of every screen. Record with `./gradlew recordPaparazziDebug` and check with
 * `./gradlew verifyPaparazziDebug`.
 */
class ScreenshotTest {

    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5)

    private val noPadding = PaddingValues()

    private val sampleSession = LocalSession(
        baseUrl = InverterClient.urlFor("https://192.168.100.13")!!,
        protocolMode = ProtocolMode.LEGACY_HTTPS,
        token = "TOK",
        usesHttps = true,
    )

    private val gridImportingLikeSample = MonitorUiState(
        snapshot = InverterSnapshot(
            inverterType = 102,
            familyName = "X1-Hybrid-LV",
            inverterSn = "HL1060K1078003",
            moduleSn = "SSFRXPLCGL",
            dspVersion = "2.08",
            armVersion = "3.12",
            protocolMode = ProtocolMode.LEGACY_HTTPS,
            hasBattery = true,
            solarW = 0,
            batteryW = 0,
            feedInW = -360,
            gridW = 0,
            loadW = 360,
            yieldTodayKwh = 12.4,
            yieldTotalKwh = 4_520.0,
            feedInEnergyKwh = 1_840.2,
            consumeEnergyKwh = 910.6,
            battery = BatteryTelemetry(socPercent = 31, voltageV = 52.4, temperatureC = 20.0, powerW = 0, throughputKwh = null, secondPack = null),
            pvStrings = listOf(
                PvStringReading(1, 320.5, 4.1, 1314),
                PvStringReading(2, 318.0, 3.8, 1208),
            ),
            gridPhases = listOf(AcPhaseReading("L1", 231.4, 1.6, -360, 50.01)),
            epsPhases = listOf(AcPhaseReading("EPS L1", 230.0, 0.0, 0, null)),
        ),
        session = sampleSession,
        hostAddress = "192.168.100.13",
    )

    private val exportingWithBattery = MonitorUiState(
        snapshot = InverterSnapshot(
            inverterType = 14,
            familyName = "X3-Hybrid G4",
            protocolMode = ProtocolMode.G5_JSON,
            hasBattery = true,
            solarW = 4_850,
            batteryW = 1_450,
            feedInW = 1_800,
            gridW = 3_400,
            loadW = 1_600,
            yieldTodayKwh = 24.8,
            yieldTotalKwh = 8_910.5,
            battery = BatteryTelemetry(socPercent = 78, voltageV = 312.4, temperatureC = 26.5, powerW = 1_450, throughputKwh = null, secondPack = null),
            pvStrings = listOf(
                PvStringReading(1, 540.0, 4.8, 2_590),
                PvStringReading(2, 512.0, 4.4, 2_260),
            ),
            gridPhases = listOf(
                AcPhaseReading("L1", 232.1, 4.9, 1_130, 50.00),
                AcPhaseReading("L2", 231.8, 4.9, 1_135, 50.00),
                AcPhaseReading("L3", 233.0, 4.9, 1_135, 50.00),
            ),
        ),
        session = sampleSession.copy(protocolMode = ProtocolMode.G5_JSON),
        gridAlert = GridAlert(enabled = true, thresholdW = 1_000),
        themeMode = ThemeMode.SYSTEM,
        todaySamples = listOf(
            PowerSample(1_765_000_000_000L, 400, 0, 50, -300, 700),
            PowerSample(1_765_003_600_000L, 1_800, 600, 56, 300, 900),
            PowerSample(1_765_007_200_000L, 3_600, 1_200, 65, 1_100, 1_300),
            PowerSample(1_765_010_800_000L, 4_850, 1_450, 78, 1_800, 1_600),
            PowerSample(1_765_014_400_000L, 3_200, 500, 84, 1_200, 1_500),
        ),
        dailyEnergy = listOf(
            DailyEnergyRecord("2026-12-14", 18.2, 8820.0, 6.1, 3.2, 4_200, 2_100),
            DailyEnergyRecord("2026-12-15", 21.5, 8841.5, 8.4, 2.8, 4_600, 1_900),
            DailyEnergyRecord("2026-12-16", 14.9, 8856.4, 4.0, 4.1, 3_500, 2_400),
            DailyEnergyRecord("2026-12-17", 26.3, 8882.7, 10.2, 2.2, 5_100, 2_000),
            DailyEnergyRecord("2026-12-18", 24.8, 8910.5, 9.5, 1.9, 4_850, 1_800),
        ),
        alarmHistory = listOf(
            AlarmEntry(code = 1, description = "Isolation Fault", timestamp = "2026-12-18 06:30:00", active = true),
            AlarmEntry(code = 247, description = "BMS LOST", timestamp = "2026-12-17 22:15:00", active = false),
        ),
        hostAddress = "192.168.100.13",
    )

    private val pvOnlyNoBattery = MonitorUiState(
        snapshot = InverterSnapshot(
            inverterType = 112,
            familyName = "Mini G5",
            protocolMode = ProtocolMode.G5_TEXT,
            hasBattery = false,
            solarW = 2_150,
            batteryW = 0,
            feedInW = 1_350,
            gridW = 2_150,
            loadW = 800,
            yieldTodayKwh = 9.6,
            yieldTotalKwh = 1_240.0,
        ),
    )

    private fun snapshot(darkTheme: Boolean = false, content: @Composable () -> Unit) {
        paparazzi.snapshot {
            SolarXTheme(
                darkTheme = darkTheme,
                themeMode = if (darkTheme) ThemeMode.DARK else ThemeMode.LIGHT,
            ) {
                Surface { content() }
            }
        }
    }

    @Test
    fun login() = snapshot {
        LoginScreen(LoginUiState(host = "192.168.100.13", serial = "SSFRXPLCGL"), {}, {}, {})
    }

    @Test
    fun loginDark() = snapshot(darkTheme = true) {
        LoginScreen(LoginUiState(host = "192.168.100.13", serial = "SSFRXPLCGL"), {}, {}, {})
    }

    @Test
    fun loginError() = snapshot {
        LoginScreen(
            LoginUiState(
                host = "192.168.100.13",
                serial = "WRONG",
                error = LoginError.WrongSerial(attemptsRemaining = 3),
            ),
            {}, {}, {},
        )
    }

    @Test
    fun dashboardGridImportingSample() = snapshot {
        DashboardScreen(gridImportingLikeSample, noPadding, animate = false)
    }

    @Test
    fun dashboardExporting() = snapshot {
        DashboardScreen(exportingWithBattery, noPadding, animate = false)
    }

    @Test
    fun dashboardExportingDark() = snapshot(darkTheme = true) {
        DashboardScreen(exportingWithBattery, noPadding, animate = false)
    }

    @Test
    fun dashboardPvOnlyNoBattery() = snapshot {
        DashboardScreen(pvOnlyNoBattery, noPadding, animate = false)
    }

    @Test
    fun dashboardOfflineDark() = snapshot(darkTheme = true) {
        DashboardScreen(exportingWithBattery.copy(isOnline = false), noPadding, animate = false)
    }

    @Test
    fun dashboardWaiting() = snapshot {
        DashboardScreen(MonitorUiState(), noPadding, animate = false)
    }

    @Test
    fun historyPowerCurve() = snapshot {
        HistoryScreen(exportingWithBattery, HistorySection.POWER, {}, {}, noPadding)
    }

    @Test
    fun historyPowerCurveDark() = snapshot(darkTheme = true) {
        HistoryScreen(exportingWithBattery, HistorySection.POWER, {}, {}, noPadding)
    }

    @Test
    fun historyDaily() = snapshot {
        HistoryScreen(exportingWithBattery, HistorySection.DAILY, {}, {}, noPadding)
    }

    @Test
    fun historyAlarms() = snapshot {
        HistoryScreen(exportingWithBattery, HistorySection.ALARMS, {}, {}, noPadding)
    }

    @Test
    fun details() = snapshot {
        DetailsScreen(exportingWithBattery, noPadding)
    }

    @Test
    fun detailsDark() = snapshot(darkTheme = true) {
        DetailsScreen(exportingWithBattery, noPadding)
    }

    @Test
    fun settings() = snapshot {
        SettingsScreen(exportingWithBattery, {}, {}, { true }, {}, {}, {}, noPadding)
    }

    @Test
    fun settingsDark() = snapshot(darkTheme = true) {
        SettingsScreen(exportingWithBattery, {}, {}, { true }, {}, {}, {}, noPadding)
    }

    @Test
    fun logo() = paparazzi.snapshot {
        Box(Modifier.fillMaxSize().background(Color.White), contentAlignment = Alignment.Center) {
            Image(painterResource(R.drawable.ic_logo), contentDescription = null, modifier = Modifier.size(320.dp))
        }
    }
}
