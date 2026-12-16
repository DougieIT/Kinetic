package com.specknet.pdiotapp.history

import androidx.annotation.RequiresApi
import com.specknet.pdiotapp.database.ActivityLog
import java.time.Duration
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.random.Random

object DemoActivityData {
    fun sampleRecords(): List<ActivityLog> = listOf(
        ActivityLog(userEmail = "user@pdiot.com", timeStamp = "2024-11-17 08:00:01", activity = "running"),
        ActivityLog(userEmail = "user@pdiot.com", timeStamp = "2024-11-17 09:00:01", activity = "walking"),
        ActivityLog(userEmail = "user@pdiot.com", timeStamp = "2024-11-17 10:00:01", activity = "misc")
    )

    @RequiresApi(26)
    fun syntheticRecords(
        today: LocalDate = LocalDate.now(),
        nextFloat: () -> Float = { Random.nextFloat() }
    ): List<ActivityLog> {
        val date = today.withDayOfMonth(17)
        val start = date.atTime(9, 0)
        val durationSeconds = Duration.between(start, date.atTime(17, 0)).seconds
        val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
        val records = mutableListOf<ActivityLog>()

        for (elapsedSeconds in 0L..durationSeconds step 10L) {
            val fraction = elapsedSeconds.toDouble() / durationSeconds
            val probability = (1 - abs(fraction - 1)).coerceIn(0.0, 1.0)
            if (nextFloat() <= probability) {
                records.add(
                    ActivityLog(
                        userEmail = "user@pdiot.com",
                        timeStamp = start.plusSeconds(elapsedSeconds).format(formatter),
                        activity = "sitting/ Standing"
                    )
                )
            }
        }
        return records
    }
}
