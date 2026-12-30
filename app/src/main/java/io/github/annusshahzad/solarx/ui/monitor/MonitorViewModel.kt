package io.github.annusshahzad.solarx.ui.monitor

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.annusshahzad.solarx.SolarXApplication
import io.github.annusshahzad.solarx.data.AlarmEntry
import io.github.annusshahzad.solarx.data.AuthException
import io.github.annusshahzad.solarx.data.CachedDeviceMeta
import io.github.annusshahzad.solarx.data.DailyEnergyRecord
import io.github.annusshahzad.solarx.data.GridAlert
import io.github.annusshahzad.solarx.data.HistoryRepository
import io.github.annusshahzad.solarx.data.InverterClient
import io.github.annusshahzad.solarx.data.InverterReading
import io.github.annusshahzad.solarx.data.InverterSnapshot
import io.github.annusshahzad.solarx.data.LocalSession
import io.github.annusshahzad.solarx.data.PowerSample
import io.github.annusshahzad.solarx.data.SettingsRepository
import io.github.annusshahzad.solarx.notify.AlertNotifier
import io.github.annusshahzad.solarx.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

data class MonitorUiState(
    /** The latest successful snapshot, kept on screen while the inverter is unreachable. */
    val snapshot: InverterSnapshot? = null,
    val session: LocalSession? = null,
    val isOnline: Boolean = true,
    val sessionExpired: Boolean = false,
    val gridAlert: GridAlert = GridAlert(),
    val pollIntervalMs: Int = SettingsRepository.DEFAULT_POLL_MS,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val todaySamples: List<PowerSample> = emptyList(),
    val dailyEnergy: List<DailyEnergyRecord> = emptyList(),
    val alarmHistory: List<AlarmEntry> = emptyList(),
    val isLoadingAlarms: Boolean = false,
    val alarmError: Boolean = false,
    val hostAddress: String = "",
) {
    /** Compatibility projection for legacy callers/tests. */
    val reading: InverterReading? get() = snapshot?.toLegacyReading()

    val isGridAlertActive: Boolean
        get() = gridAlert.enabled && snapshot != null && snapshot.gridImportW > gridAlert.thresholdW

    /** Combined active (G5/live) + historical alarms for badge counts and the Alarms view. */
    val allAlarms: List<AlarmEntry>
        get() = (snapshot?.activeAlarms.orEmpty() + alarmHistory)
            .distinctBy { Triple(it.code, it.timestamp, it.active) }
}

/** Remaining wait so the next poll starts one interval after the previous poll started. */
internal fun remainingPollDelayMs(elapsedMs: Long, intervalMs: Int): Long =
    (intervalMs.toLong() - elapsedMs).coerceAtLeast(0L)

/**
 * Polls the local inverter while monitor screens are visible, persists power samples & daily
 * energy counters locally, reconnects once on session expiry, and halts on rejected credentials.
 */
class MonitorViewModel(
    private val client: InverterClient,
    private val settings: SettingsRepository,
    private val history: HistoryRepository,
    private val alerts: AlertNotifier,
    initialSession: LocalSession?,
    private val onSessionUpdated: (LocalSession?) -> Unit = {},
) : ViewModel() {

    private val connection get() = settings.connection
    private var currentSession: LocalSession? = initialSession
    private var wasGridAlertActive = false
    private val historyMutex = Mutex()

    private val state = MutableStateFlow(
        MonitorUiState(
            session = initialSession,
            gridAlert = settings.gridAlert,
            pollIntervalMs = settings.pollIntervalMs,
            themeMode = settings.themeMode,
            hostAddress = connection.host,
        )
    )

    val uiState: StateFlow<MonitorUiState> = channelFlow {
        launch { poll() }
        state.collect { send(it) }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = state.value,
    )

    private suspend fun poll() {
        while (true) {
            if (state.value.sessionExpired) return
            val startedAt = SystemClock.elapsedRealtime()

            val active = currentSession ?: try {
                establishSession()
            } catch (_: AuthException) {
                haltOnAuthFailure()
                return
            } catch (_: IOException) {
                state.update { it.copy(isOnline = false) }
                delayRemaining(startedAt)
                continue
            }

            try {
                publishSnapshot(client.readSnapshot(active, connection), active)
            } catch (_: AuthException.SessionExpired) {
                if (!recoverExpiredSession()) return
            } catch (_: AuthException) {
                haltOnAuthFailure()
                return
            } catch (_: IOException) {
                state.update { it.copy(isOnline = false) }
            }

            delayRemaining(startedAt)
        }
    }

    /**
     * Re-login once with the saved host/password after a 401. Returns false when polling
     * must stop (rejected credentials, lockout, or a second 401 after a fresh login).
     */
    private suspend fun recoverExpiredSession(): Boolean {
        val recovered = try {
            establishSession()
        } catch (_: AuthException) {
            haltOnAuthFailure()
            return false
        } catch (_: IOException) {
            currentSession = null
            onSessionUpdated(null)
            state.update { it.copy(session = null, isOnline = false) }
            return true
        }

        return try {
            publishSnapshot(client.readSnapshot(recovered, connection), recovered)
            true
        } catch (_: AuthException) {
            haltOnAuthFailure()
            false
        } catch (_: IOException) {
            state.update { it.copy(isOnline = false) }
            true
        }
    }

    private suspend fun establishSession(): LocalSession {
        val established = client.connect(connection)
        currentSession = established
        onSessionUpdated(established)
        state.update { it.copy(session = established, sessionExpired = false, hostAddress = connection.host) }
        return established
    }

    private fun publishSnapshot(snapshot: InverterSnapshot, session: LocalSession) {
        state.update {
            it.copy(
                snapshot = snapshot,
                session = session,
                isOnline = true,
                sessionExpired = false,
            )
        }
        syncGridAlertNotification()
        recordHistoryAsync(snapshot)
    }

    private fun recordHistoryAsync(snapshot: InverterSnapshot) {
        viewModelScope.launch {
            historyMutex.withLock {
                val key = history.inverterKeyFor(snapshot)
                val inserted = withContext(Dispatchers.IO) {
                    val wroteSample = history.recordSnapshot(snapshot)
                    settings.cachedDeviceMeta = CachedDeviceMeta(
                        inverterType = snapshot.inverterType,
                        familyName = snapshot.familyName,
                        inverterSn = snapshot.inverterSn,
                        protocolMode = snapshot.protocolMode.displayName,
                    )
                    wroteSample
                }
                if (inserted || state.value.todaySamples.isEmpty()) {
                    val (samples, daily) = withContext(Dispatchers.IO) {
                        history.getTodaySamples(key) to history.getDailyEnergy(key, 30)
                    }
                    state.update { it.copy(todaySamples = samples, dailyEnergy = daily) }
                } else {
                    val daily = withContext(Dispatchers.IO) { history.getDailyEnergy(key, 30) }
                    state.update { it.copy(dailyEnergy = daily) }
                }
            }
        }
    }

    private suspend fun delayRemaining(startedAt: Long) {
        val elapsed = SystemClock.elapsedRealtime() - startedAt
        delay(remainingPollDelayMs(elapsed, state.value.pollIntervalMs))
    }

    private fun haltOnAuthFailure() {
        currentSession = null
        onSessionUpdated(null)
        state.update { it.copy(session = null, sessionExpired = true) }
        clearGridAlertEffects()
    }

    private fun syncGridAlertNotification() {
        val current = state.value
        val active = current.isGridAlertActive
        when {
            active && !wasGridAlertActive -> {
                val importW = current.snapshot?.gridImportW ?: return
                alerts.notifyGridImportAlert(importW, current.gridAlert.thresholdW)
            }
            !active && wasGridAlertActive -> clearGridAlertEffects()
        }
        wasGridAlertActive = active
    }

    private fun clearGridAlertEffects() {
        alerts.clearGridImportAlert()
        wasGridAlertActive = false
    }

    fun setGridAlertEnabled(enabled: Boolean) {
        updateGridAlert { it.copy(enabled = enabled) }
        if (!enabled) clearGridAlertEffects() else syncGridAlertNotification()
    }

    fun setGridAlertThreshold(thresholdW: Int) {
        updateGridAlert { it.copy(thresholdW = thresholdW) }
        syncGridAlertNotification()
    }

    /**
     * Applies a typed millisecond poll interval. On invalid input, keeps the last safe value
     * and posts a system notification; returns false so the UI can keep the dialog open.
     */
    fun trySetPollIntervalMs(raw: String): Boolean {
        val parsed = parsePollIntervalMs(raw)
        if (parsed == null) {
            alerts.notifyPollIntervalRejected(raw, state.value.pollIntervalMs)
            return false
        }
        settings.pollIntervalMs = parsed
        state.update { it.copy(pollIntervalMs = parsed) }
        return true
    }

    fun setThemeMode(mode: ThemeMode) {
        settings.themeMode = mode
        state.update { it.copy(themeMode = mode) }
    }

    fun loadAlarmHistory() {
        val session = currentSession ?: return
        if (state.value.isLoadingAlarms || state.value.sessionExpired) return
        val type = state.value.snapshot?.inverterType ?: session.inverterTypeHint ?: 102
        state.update { it.copy(isLoadingAlarms = true, alarmError = false) }
        viewModelScope.launch {
            try {
                val alarms = client.readAlarmHistory(session, connection, type)
                state.update { it.copy(alarmHistory = alarms, isLoadingAlarms = false, alarmError = false) }
            } catch (_: AuthException.SessionExpired) {
                recoverAlarmHistory(type)
            } catch (_: AuthException) {
                state.update { it.copy(isLoadingAlarms = false) }
                haltOnAuthFailure()
            } catch (_: IOException) {
                state.update { it.copy(isLoadingAlarms = false, alarmError = true) }
            }
        }
    }

    private suspend fun recoverAlarmHistory(type: Int) {
        val recovered = try {
            establishSession()
        } catch (_: AuthException) {
            state.update { it.copy(isLoadingAlarms = false) }
            haltOnAuthFailure()
            return
        } catch (_: IOException) {
            currentSession = null
            onSessionUpdated(null)
            state.update { it.copy(session = null, isOnline = false, isLoadingAlarms = false, alarmError = true) }
            return
        }
        try {
            val alarms = client.readAlarmHistory(recovered, connection, type)
            state.update { it.copy(alarmHistory = alarms, isLoadingAlarms = false, alarmError = false) }
        } catch (_: AuthException) {
            state.update { it.copy(isLoadingAlarms = false) }
            haltOnAuthFailure()
        } catch (_: IOException) {
            state.update { it.copy(isLoadingAlarms = false, alarmError = true) }
        }
    }

    fun clearLocalHistory() {
        val key = state.value.snapshot?.let { history.inverterKeyFor(it) }
        viewModelScope.launch(Dispatchers.IO) {
            history.clearHistory(key)
            state.update { it.copy(todaySamples = emptyList(), dailyEnergy = emptyList()) }
        }
    }

    private fun updateGridAlert(transform: (GridAlert) -> GridAlert) {
        val alert = state.updateAndGet { it.copy(gridAlert = transform(it.gridAlert)) }.gridAlert
        settings.gridAlert = alert
    }

    override fun onCleared() {
        alerts.stopAlarmSound()
        super.onCleared()
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as SolarXApplication
                MonitorViewModel(
                    client = app.inverterClient,
                    settings = app.settings,
                    history = app.history,
                    alerts = app.alertNotifier,
                    initialSession = app.activeSession,
                    onSessionUpdated = { app.activeSession = it },
                )
            }
        }
    }
}
