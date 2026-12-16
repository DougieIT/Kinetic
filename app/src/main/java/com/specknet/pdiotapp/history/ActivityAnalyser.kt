package com.specknet.pdiotapp.history

import androidx.annotation.RequiresApi
import com.specknet.pdiotapp.database.ActivityLog
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

object ActivityAnalyser {
    @RequiresApi(26)
    fun halfHourPercentagesOfPeak(logs: List<ActivityLog>): List<Float> {
        val counts = IntArray(48)
        val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
        for (log in logs) {
            val time = LocalDateTime.parse(log.timeStamp, formatter)
            val interval = time.hour * 2 + time.minute / 30
            counts[interval]++
        }

        // Preserve the existing NaN values when all intervals are empty.
        val peak = counts.maxOrNull() ?: 0
        return counts.map { (it.toFloat() / peak) * 100 }
    }

    fun activityCounts(logs: List<ActivityLog>): Map<String, Int> =
        logs.groupingBy { it.activity }.eachCount()
}
