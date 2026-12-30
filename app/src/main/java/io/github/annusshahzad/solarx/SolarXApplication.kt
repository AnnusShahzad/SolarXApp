package io.github.annusshahzad.solarx

import android.app.Application
import io.github.annusshahzad.solarx.data.HistoryDatabase
import io.github.annusshahzad.solarx.data.HistoryRepository
import io.github.annusshahzad.solarx.data.InverterCatalog
import io.github.annusshahzad.solarx.data.InverterClient
import io.github.annusshahzad.solarx.data.LocalSession
import io.github.annusshahzad.solarx.data.SettingsRepository
import io.github.annusshahzad.solarx.notify.AlertNotifier
import io.github.annusshahzad.solarx.update.AppUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Holds the app-wide dependencies and active in-memory session handed out by ViewModel factories. */
class SolarXApplication : Application() {
    val catalog by lazy { InverterCatalog.fromAssets(this) }
    val inverterClient by lazy { InverterClient(catalog = catalog) }
    val settings by lazy { SettingsRepository(this) }
    val history by lazy { HistoryRepository(HistoryDatabase(this)) }
    val alertNotifier by lazy { AlertNotifier(this) }
    val appUpdater by lazy { AppUpdater(this) }

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Ephemeral authenticated session; kept in memory only (never persisted to disk). */
    @Volatile
    var activeSession: LocalSession? = null

    override fun onCreate() {
        super.onCreate()
        alertNotifier.ensureChannels()
        appScope.launch {
            runCatching { appUpdater.checkAndDownload() }
        }
    }
}
