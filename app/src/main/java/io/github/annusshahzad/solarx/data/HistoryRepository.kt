package io.github.annusshahzad.solarx.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max

/**
 * Coordinates throttled on-device recording of real-time power samples and daily cumulative
 * energy counters, plus 30-day retention pruning.
 */
class HistoryRepository(
    private val store: HistoryStore,
    private val sampleIntervalMs: Long = DEFAULT_SAMPLE_INTERVAL_MS,
    private val retentionDays: Long = DEFAULT_RETENTION_DAYS,
    private val zoneId: ZoneId = ZoneId.systemDefault(),
) {
    private val lastSampleAtMs = ConcurrentHashMap<String, Long>()
    private var lastPruneAtMs: Long = 0L

    fun inverterKeyFor(snapshot: InverterSnapshot): String =
        snapshot.inverterSn.ifBlank { snapshot.moduleSn.ifBlank { "type_${snapshot.inverterType}" } }

    /**
     * Records daily cumulative counters on every snapshot and inserts a power-curve sample
     * at most once per [sampleIntervalMs]. Returns true if a new sample point was persisted.
     */
    fun recordSnapshot(snapshot: InverterSnapshot): Boolean {
        val key = inverterKeyFor(snapshot)
        val nowMs = snapshot.timestampMs
        val todayIso = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate().toString()

        store.upsertDailyEnergy(
            inverterKey = key,
            record = DailyEnergyRecord(
                dateIso = todayIso,
                yieldTodayKwh = max(0.0, snapshot.yieldTodayKwh),
                yieldTotalKwh = max(0.0, snapshot.yieldTotalKwh),
                feedInKwh = max(0.0, snapshot.feedInEnergyKwh),
                consumeKwh = max(0.0, snapshot.consumeEnergyKwh),
                peakSolarW = max(0, snapshot.solarW),
                peakLoadW = max(0, snapshot.displayedLoadW),
            ),
        )

        val previous = lastSampleAtMs[key]
        val shouldInsert = previous == null || (nowMs - previous) >= sampleIntervalMs
        if (shouldInsert) {
            store.insertSample(
                inverterKey = key,
                sample = PowerSample(
                    timestampMs = nowMs,
                    solarW = snapshot.solarW,
                    batteryW = snapshot.batteryW,
                    batterySoc = snapshot.battery?.socPercent,
                    gridW = snapshot.displayedGridW,
                    loadW = snapshot.displayedLoadW,
                ),
            )
            lastSampleAtMs[key] = nowMs
        }

        if (nowMs - lastPruneAtMs >= PRUNE_CHECK_INTERVAL_MS) {
            val cutoffMs = nowMs - retentionDays * MILLIS_PER_DAY
            store.pruneSamplesBefore(cutoffMs)
            lastPruneAtMs = nowMs
        }
        return shouldInsert
    }

    fun getTodaySamples(inverterKey: String, nowMs: Long = System.currentTimeMillis()): List<PowerSample> {
        val startOfDayMs = Instant.ofEpochMilli(nowMs)
            .atZone(zoneId)
            .toLocalDate()
            .atStartOfDay(zoneId)
            .toInstant()
            .toEpochMilli()
        return store.querySamplesSince(inverterKey, startOfDayMs)
    }

    fun getDailyEnergy(inverterKey: String, days: Int = 7): List<DailyEnergyRecord> =
        store.queryDailyEnergy(inverterKey, days)

    fun clearHistory(inverterKey: String? = null) {
        if (inverterKey == null) lastSampleAtMs.clear() else lastSampleAtMs.remove(inverterKey)
        store.clear(inverterKey)
    }

    companion object {
        const val DEFAULT_SAMPLE_INTERVAL_MS = 30_000L
        const val DEFAULT_RETENTION_DAYS = 30L
        private const val MILLIS_PER_DAY = 86_400_000L
        private const val PRUNE_CHECK_INTERVAL_MS = 3_600_000L
    }
}
