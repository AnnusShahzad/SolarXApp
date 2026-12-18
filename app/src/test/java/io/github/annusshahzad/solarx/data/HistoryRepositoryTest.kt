package io.github.annusshahzad.solarx.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class HistoryRepositoryTest {

    @Test
    fun `throttles power samples to 30s while keeping daily peaks updated`() {
        val store = InMemoryHistoryStore()
        val repo = HistoryRepository(
            store = store,
            sampleIntervalMs = 30_000L,
            zoneId = ZoneOffset.UTC,
        )
        val baseTs = 1_765_000_000_000L

        val s1 = InverterSnapshot(
            inverterSn = "INV001",
            solarW = 1_000,
            loadW = 600,
            yieldTodayKwh = 4.2,
            yieldTotalKwh = 100.0,
            timestampMs = baseTs,
        )
        val s2 = s1.copy(solarW = 2_400, yieldTodayKwh = 4.5, timestampMs = baseTs + 10_000L)
        val s3 = s1.copy(solarW = 1_800, yieldTodayKwh = 4.8, timestampMs = baseTs + 35_000L)

        assertTrue(repo.recordSnapshot(s1))
        assertFalse(repo.recordSnapshot(s2))
        assertTrue(repo.recordSnapshot(s3))

        val samples = repo.getTodaySamples("INV001", nowMs = baseTs + 40_000L)
        assertEquals(2, samples.size)
        assertEquals(1_000, samples[0].solarW)
        assertEquals(1_800, samples[1].solarW)

        val daily = repo.getDailyEnergy("INV001", 7)
        assertEquals(1, daily.size)
        assertEquals(4.8, daily[0].yieldTodayKwh, 1e-6)
        assertEquals(2_400, daily[0].peakSolarW)
    }

    @Test
    fun `prunes samples older than retention window and supports clear`() {
        val store = InMemoryHistoryStore()
        val repo = HistoryRepository(
            store = store,
            sampleIntervalMs = 1_000L,
            retentionDays = 30L,
            zoneId = ZoneOffset.UTC,
        )
        val nowMs = 1_765_000_000_000L
        val oldMs = nowMs - 35L * 86_400_000L

        store.insertSample("INV001", PowerSample(oldMs, 500, 0, null, 0, 500))
        repo.recordSnapshot(InverterSnapshot(inverterSn = "INV001", solarW = 900, timestampMs = nowMs))

        assertEquals(1, store.querySamplesSince("INV001", 0L).size)
        repo.clearHistory("INV001")
        assertTrue(store.querySamplesSince("INV001", 0L).isEmpty())
        assertTrue(repo.getDailyEnergy("INV001").isEmpty())
    }
}
