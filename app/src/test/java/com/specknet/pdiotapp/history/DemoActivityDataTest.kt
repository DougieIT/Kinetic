package com.specknet.pdiotapp.history

import com.specknet.pdiotapp.database.ActivityLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DemoActivityDataTest {
    private val today = LocalDate.of(2026, 2, 3)

    @Test
    fun sampleRecordsKeepTheirOriginalValuesAndOrder() {
        val expected = listOf(
            ActivityLog(userEmail = "user@pdiot.com", timeStamp = "2024-11-17 08:00:01", activity = "running"),
            ActivityLog(userEmail = "user@pdiot.com", timeStamp = "2024-11-17 09:00:01", activity = "walking"),
            ActivityLog(userEmail = "user@pdiot.com", timeStamp = "2024-11-17 10:00:01", activity = "misc")
        )
        assertEquals(expected, DemoActivityData.sampleRecords())
    }

    @Test
    fun includesBothEndpointsAndUsesTenSecondIntervalsOnTheSeventeenth() {
        val records = DemoActivityData.syntheticRecords(today) { 0f }

        assertEquals(2881, records.size)
        assertEquals("2026-02-17 09:00:00", records.first().timeStamp)
        assertEquals("2026-02-17 09:00:10", records[1].timeStamp)
        assertEquals("2026-02-17 17:00:00", records.last().timeStamp)
        assertTrue(records.all { it.userEmail == "user@pdiot.com" && it.activity == "sitting/ Standing" })
    }

    @Test
    fun halfProbabilityThresholdIncludesTheMidpointAndAllLaterReadings() {
        val records = DemoActivityData.syntheticRecords(today) { 0.5f }

        assertEquals(1441, records.size)
        assertEquals("2026-02-17 13:00:00", records.first().timeStamp)
        assertEquals("2026-02-17 17:00:00", records.last().timeStamp)
    }
}
