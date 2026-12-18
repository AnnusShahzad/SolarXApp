package io.github.annusshahzad.solarx.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** One recorded power telemetry point for the local power curve chart. */
data class PowerSample(
    val timestampMs: Long,
    val solarW: Int,
    val batteryW: Int,
    val batterySoc: Int?,
    val gridW: Int,
    val loadW: Int,
)

/** Daily cumulative energy and peak power summary persisted from native inverter registers. */
data class DailyEnergyRecord(
    val dateIso: String,
    val yieldTodayKwh: Double,
    val yieldTotalKwh: Double,
    val feedInKwh: Double,
    val consumeKwh: Double,
    val peakSolarW: Int,
    val peakLoadW: Int,
)

/** Storage abstraction allowing SQLite on Android and an in-memory store in JVM unit tests. */
interface HistoryStore {
    fun insertSample(inverterKey: String, sample: PowerSample)
    fun querySamplesSince(inverterKey: String, sinceMs: Long): List<PowerSample>
    fun pruneSamplesBefore(cutoffMs: Long)
    fun upsertDailyEnergy(inverterKey: String, record: DailyEnergyRecord)
    fun queryDailyEnergy(inverterKey: String, limitDays: Int): List<DailyEnergyRecord>
    fun clear(inverterKey: String?)
}

/**
 * Local SQLite database storing power curve samples and daily energy records.
 * Uses Android's built-in SQLiteOpenHelper to avoid extra build-time codegen plugins.
 */
class HistoryDatabase(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION), HistoryStore {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_SAMPLES (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                inverter_sn TEXT NOT NULL,
                timestamp_ms INTEGER NOT NULL,
                solar_w INTEGER NOT NULL,
                battery_w INTEGER NOT NULL,
                battery_soc INTEGER,
                grid_w INTEGER NOT NULL,
                load_w INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_samples_sn_ts ON $TABLE_SAMPLES (inverter_sn, timestamp_ms)")

        db.execSQL(
            """
            CREATE TABLE $TABLE_DAILY (
                inverter_sn TEXT NOT NULL,
                date_iso TEXT NOT NULL,
                yield_today_kwh REAL NOT NULL,
                yield_total_kwh REAL NOT NULL,
                feed_in_kwh REAL NOT NULL,
                consume_kwh REAL NOT NULL,
                peak_solar_w INTEGER NOT NULL,
                peak_load_w INTEGER NOT NULL,
                PRIMARY KEY (inverter_sn, date_iso)
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    override fun insertSample(inverterKey: String, sample: PowerSample) {
        val values = ContentValues().apply {
            put("inverter_sn", inverterKey)
            put("timestamp_ms", sample.timestampMs)
            put("solar_w", sample.solarW)
            put("battery_w", sample.batteryW)
            if (sample.batterySoc != null) put("battery_soc", sample.batterySoc) else putNull("battery_soc")
            put("grid_w", sample.gridW)
            put("load_w", sample.loadW)
        }
        writableDatabase.insert(TABLE_SAMPLES, null, values)
    }

    override fun querySamplesSince(inverterKey: String, sinceMs: Long): List<PowerSample> {
        val result = mutableListOf<PowerSample>()
        readableDatabase.query(
            TABLE_SAMPLES,
            arrayOf("timestamp_ms", "solar_w", "battery_w", "battery_soc", "grid_w", "load_w"),
            "inverter_sn = ? AND timestamp_ms >= ?",
            arrayOf(inverterKey, sinceMs.toString()),
            null,
            null,
            "timestamp_ms ASC",
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val soc = if (cursor.isNull(3)) null else cursor.getInt(3)
                result += PowerSample(
                    timestampMs = cursor.getLong(0),
                    solarW = cursor.getInt(1),
                    batteryW = cursor.getInt(2),
                    batterySoc = soc,
                    gridW = cursor.getInt(4),
                    loadW = cursor.getInt(5),
                )
            }
        }
        return result
    }

    override fun pruneSamplesBefore(cutoffMs: Long) {
        writableDatabase.delete(TABLE_SAMPLES, "timestamp_ms < ?", arrayOf(cutoffMs.toString()))
    }

    override fun upsertDailyEnergy(inverterKey: String, record: DailyEnergyRecord) {
        val existing = queryDailyEnergy(inverterKey, 60).firstOrNull { it.dateIso == record.dateIso }
        val merged = if (existing != null) {
            DailyEnergyRecord(
                dateIso = record.dateIso,
                yieldTodayKwh = maxOf(existing.yieldTodayKwh, record.yieldTodayKwh),
                yieldTotalKwh = maxOf(existing.yieldTotalKwh, record.yieldTotalKwh),
                feedInKwh = maxOf(existing.feedInKwh, record.feedInKwh),
                consumeKwh = maxOf(existing.consumeKwh, record.consumeKwh),
                peakSolarW = maxOf(existing.peakSolarW, record.peakSolarW),
                peakLoadW = maxOf(existing.peakLoadW, record.peakLoadW),
            )
        } else {
            record
        }
        val values = ContentValues().apply {
            put("inverter_sn", inverterKey)
            put("date_iso", merged.dateIso)
            put("yield_today_kwh", merged.yieldTodayKwh)
            put("yield_total_kwh", merged.yieldTotalKwh)
            put("feed_in_kwh", merged.feedInKwh)
            put("consume_kwh", merged.consumeKwh)
            put("peak_solar_w", merged.peakSolarW)
            put("peak_load_w", merged.peakLoadW)
        }
        writableDatabase.insertWithOnConflict(TABLE_DAILY, null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    override fun queryDailyEnergy(inverterKey: String, limitDays: Int): List<DailyEnergyRecord> {
        val result = mutableListOf<DailyEnergyRecord>()
        readableDatabase.query(
            TABLE_DAILY,
            arrayOf("date_iso", "yield_today_kwh", "yield_total_kwh", "feed_in_kwh", "consume_kwh", "peak_solar_w", "peak_load_w"),
            "inverter_sn = ?",
            arrayOf(inverterKey),
            null,
            null,
            "date_iso DESC",
            limitDays.toString(),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result += DailyEnergyRecord(
                    dateIso = cursor.getString(0),
                    yieldTodayKwh = cursor.getDouble(1),
                    yieldTotalKwh = cursor.getDouble(2),
                    feedInKwh = cursor.getDouble(3),
                    consumeKwh = cursor.getDouble(4),
                    peakSolarW = cursor.getInt(5),
                    peakLoadW = cursor.getInt(6),
                )
            }
        }
        return result.asReversed()
    }

    override fun clear(inverterKey: String?) {
        val db = writableDatabase
        if (inverterKey == null) {
            db.delete(TABLE_SAMPLES, null, null)
            db.delete(TABLE_DAILY, null, null)
        } else {
            db.delete(TABLE_SAMPLES, "inverter_sn = ?", arrayOf(inverterKey))
            db.delete(TABLE_DAILY, "inverter_sn = ?", arrayOf(inverterKey))
        }
    }

    companion object {
        private const val DB_NAME = "solarx_history.db"
        private const val DB_VERSION = 1
        private const val TABLE_SAMPLES = "power_samples"
        private const val TABLE_DAILY = "daily_energy"
    }
}

/** Pure JVM in-memory store used by unit tests and previews. */
class InMemoryHistoryStore : HistoryStore {
    private val samples = mutableListOf<Pair<String, PowerSample>>()
    private val daily = linkedMapOf<Pair<String, String>, DailyEnergyRecord>()

    override fun insertSample(inverterKey: String, sample: PowerSample) {
        samples += inverterKey to sample
    }

    override fun querySamplesSince(inverterKey: String, sinceMs: Long): List<PowerSample> =
        samples.filter { it.first == inverterKey && it.second.timestampMs >= sinceMs }
            .map { it.second }
            .sortedBy { it.timestampMs }

    override fun pruneSamplesBefore(cutoffMs: Long) {
        samples.removeAll { it.second.timestampMs < cutoffMs }
    }

    override fun upsertDailyEnergy(inverterKey: String, record: DailyEnergyRecord) {
        val key = inverterKey to record.dateIso
        val existing = daily[key]
        daily[key] = if (existing != null) {
            DailyEnergyRecord(
                dateIso = record.dateIso,
                yieldTodayKwh = maxOf(existing.yieldTodayKwh, record.yieldTodayKwh),
                yieldTotalKwh = maxOf(existing.yieldTotalKwh, record.yieldTotalKwh),
                feedInKwh = maxOf(existing.feedInKwh, record.feedInKwh),
                consumeKwh = maxOf(existing.consumeKwh, record.consumeKwh),
                peakSolarW = maxOf(existing.peakSolarW, record.peakSolarW),
                peakLoadW = maxOf(existing.peakLoadW, record.peakLoadW),
            )
        } else {
            record
        }
    }

    override fun queryDailyEnergy(inverterKey: String, limitDays: Int): List<DailyEnergyRecord> =
        daily.entries
            .filter { it.key.first == inverterKey }
            .map { it.value }
            .sortedBy { it.dateIso }
            .takeLast(limitDays)

    override fun clear(inverterKey: String?) {
        if (inverterKey == null) {
            samples.clear()
            daily.clear()
        } else {
            samples.removeAll { it.first == inverterKey }
            daily.keys.removeAll { it.first == inverterKey }
        }
    }
}
