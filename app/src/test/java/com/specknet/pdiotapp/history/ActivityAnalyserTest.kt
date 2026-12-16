package com.specknet.pdiotapp.history

import com.specknet.pdiotapp.database.ActivityLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivityAnalyserTest {
    private fun log(time: String, activity: String = "running") =
        ActivityLog(userEmail = "user@pdiot.com", timeStamp = "2026-01-23 $time", activity = activity)

    @Test
    fun splitsAtThirtyMinutesAndScalesRelativeToTheBusiestInterval() {
        val logs = listOf(log("09:29:59"), log("09:30:00"), log("09:59:59"), log("23:59:59"))
        val expected = MutableList(48) { 0f }
        expected[18] = 50f
        expected[19] = 100f
        expected[47] = 50f

        assertEquals(expected, ActivityAnalyser.halfHourPercentagesOfPeak(logs))
    }

    @Test
    fun countsRepeatedActivitiesInFirstSeenOrder() {
        val logs = listOf(log("09:00:00"), log("09:01:00", "ascending"), log("09:02:00"))

        val counts = ActivityAnalyser.activityCounts(logs)

        assertEquals(listOf("running" to 2, "ascending" to 1), counts.toList())
    }

    @Test
    fun emptyHistoryPreservesUndefinedPercentagesAndNoActivityCounts() {
        val percentages = ActivityAnalyser.halfHourPercentagesOfPeak(emptyList())

        assertEquals(48, percentages.size)
        assertTrue(percentages.all { it.isNaN() })
        assertTrue(ActivityAnalyser.activityCounts(emptyList()).isEmpty())
    }
}
