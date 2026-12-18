package io.github.annusshahzad.solarx.data

import android.content.Context
import androidx.core.content.edit
import io.github.annusshahzad.solarx.ui.theme.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Warn when the house draws more than [thresholdW] watts from the grid. */
data class GridAlert(val enabled: Boolean = false, val thresholdW: Int = DEFAULT_THRESHOLD_W) {
    companion object {
        const val DEFAULT_THRESHOLD_W = 100
    }
}

/** Last detected inverter metadata cached locally for instant display. */
data class CachedDeviceMeta(
    val inverterType: Int = 0,
    val familyName: String = "",
    val inverterSn: String = "",
    val protocolMode: String = "",
)

/** Stores the inverter connection, poll cadence, grid alert, theme, and cached device metadata. */
class SettingsRepository(context: Context) {

    private val prefs = context.getSharedPreferences("Settings", Context.MODE_PRIVATE)

    private val _themeMode = MutableStateFlow(readThemeMode())
    val themeModeFlow: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    /** The last connection that logged in successfully, or the factory default address. */
    var connection: InverterConnection
        get() = InverterConnection(
            host = prefs.getString(KEY_HOST, null) ?: DEFAULT_HOST,
            serial = prefs.getString(KEY_SERIAL, null).orEmpty(),
        )
        set(value) = prefs.edit {
            putString(KEY_HOST, value.host)
            putString(KEY_SERIAL, value.serial)
        }

    var gridAlert: GridAlert
        get() = GridAlert(
            enabled = prefs.getBoolean(KEY_ALERT_ENABLED, false),
            thresholdW = prefs.getInt(KEY_ALERT_THRESHOLD, GridAlert.DEFAULT_THRESHOLD_W),
        )
        set(value) = prefs.edit {
            putBoolean(KEY_ALERT_ENABLED, value.enabled)
            putInt(KEY_ALERT_THRESHOLD, value.thresholdW)
        }

    /**
     * Polling interval in milliseconds.
     * Migrates legacy second-based prefs once, then stores ms under [KEY_POLL_MS].
     */
    var pollIntervalMs: Int
        get() {
            if (prefs.contains(KEY_POLL_MS)) {
                return prefs.getInt(KEY_POLL_MS, DEFAULT_POLL_MS).coerceIn(MIN_POLL_MS, MAX_POLL_MS)
            }
            val legacySeconds = prefs.getInt(KEY_POLL_SECONDS, DEFAULT_POLL_SECONDS)
            return (legacySeconds * 1_000).coerceIn(MIN_POLL_MS, MAX_POLL_MS)
        }
        set(value) = prefs.edit {
            putInt(KEY_POLL_MS, value.coerceIn(MIN_POLL_MS, MAX_POLL_MS))
        }

    var themeMode: ThemeMode
        get() = _themeMode.value
        set(value) {
            prefs.edit { putString(KEY_THEME_MODE, value.name) }
            _themeMode.value = value
        }

    var cachedDeviceMeta: CachedDeviceMeta
        get() = CachedDeviceMeta(
            inverterType = prefs.getInt(KEY_DEVICE_TYPE, 0),
            familyName = prefs.getString(KEY_DEVICE_FAMILY, null).orEmpty(),
            inverterSn = prefs.getString(KEY_DEVICE_SN, null).orEmpty(),
            protocolMode = prefs.getString(KEY_PROTOCOL_MODE, null).orEmpty(),
        )
        set(value) = prefs.edit {
            putInt(KEY_DEVICE_TYPE, value.inverterType)
            putString(KEY_DEVICE_FAMILY, value.familyName)
            putString(KEY_DEVICE_SN, value.inverterSn)
            putString(KEY_PROTOCOL_MODE, value.protocolMode)
        }

    private fun readThemeMode(): ThemeMode {
        val raw = prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.name)
        return runCatching { ThemeMode.valueOf(raw!!) }.getOrDefault(ThemeMode.SYSTEM)
    }

    companion object {
        /** Address the Pocket WiFi dongle uses on its own access point. */
        const val DEFAULT_HOST = "192.168.10.10"
        const val DEFAULT_POLL_SECONDS = 5
        const val DEFAULT_POLL_MS = 5_000
        const val MIN_POLL_MS = 500
        const val MAX_POLL_MS = 60_000

        private const val KEY_HOST = "IPAddress"
        private const val KEY_SERIAL = "Serial"
        private const val KEY_ALERT_ENABLED = "GridAlertEnabled"
        private const val KEY_ALERT_THRESHOLD = "GridAlertThresholdW"
        private const val KEY_POLL_SECONDS = "PollIntervalSeconds"
        private const val KEY_POLL_MS = "PollIntervalMs"
        private const val KEY_THEME_MODE = "ThemeMode"
        private const val KEY_DEVICE_TYPE = "DeviceType"
        private const val KEY_DEVICE_FAMILY = "DeviceFamily"
        private const val KEY_DEVICE_SN = "DeviceSn"
        private const val KEY_PROTOCOL_MODE = "ProtocolMode"
    }
}
