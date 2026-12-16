package com.specknet.pdiotapp.history

import com.specknet.pdiotapp.database.ActivityHistoryManager
import com.specknet.pdiotapp.database.ActivityLog
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class ActivityRepositoryTest {
    @Test
    fun recorderDrainsAcceptedWriteAndRejectsNewWritesDuringShutdown() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val saved = CompletableDeferred<ActivityLog>()
        val dao = object : ActivityHistoryManager by RecordingDao() {
            override suspend fun insert(element: ActivityLog) {
                started.complete(Unit)
                release.await()
                saved.complete(element)
            }
        }
        val recorder = PredictionRecorder(ActivityRepository(dao))
        try {
            assertTrue(recorder.record("a@example.com", "running"))
            withTimeout(5000) { started.await() }
            recorder.close()
            assertFalse(recorder.record("a@example.com", "walking"))
            release.complete(Unit)
            val entry = withTimeout(5000) { saved.await() }
            assertEquals("a@example.com", entry.userEmail)
            assertEquals("running", entry.activity)
        } finally {
            release.complete(Unit)
            recorder.close()
        }
    }

    @Test
    fun recordsEachPredictionWithTheOriginalUserAndLocalTimestamp() = runBlocking {
        val dao = RecordingDao()
        val time = Calendar.getInstance().apply { set(2026, Calendar.JANUARY, 23, 14, 5, 6) }.time
        val repository = ActivityRepository(dao) { time }

        repeat(3) { repository.recordPrediction("No User", "normal walking") }

        val expected = ActivityLog(userEmail = "No User", timeStamp = "23-01-2026 14:05:06", activity = "normal walking")
        assertEquals(List(3) { expected }, dao.records)
    }

    @Test
    fun filtersByUserDateAndSelectedActivity() = runBlocking {
        val dao = RecordingDao()
        val prediction = ActivityLog(userEmail = "a@example.com", timeStamp = "2026-01-23 08:00:00", activity = "running")
        dao.records.add(prediction)

        val result = ActivityRepository(dao).getPredictionsOnDate("a@example.com", "2026-01-23", "running")

        assertEquals(listOf("a@example.com", "2026-01-23", "running"), dao.queryArguments)
        assertEquals(listOf(prediction), result)
    }

    @Test
    fun omittingActivityReturnsAllActivitiesForUserAndDate() = runBlocking {
        val dao = RecordingDao()
        val predictions = listOf(
            ActivityLog(userEmail = "b@example.com", timeStamp = "2026-02-12 09:00:00", activity = "running"),
            ActivityLog(userEmail = "b@example.com", timeStamp = "2026-02-12 09:30:00", activity = "misc")
        )
        dao.records.addAll(predictions)

        val result = ActivityRepository(dao).getPredictionsOnDate("b@example.com", "2026-02-12")

        assertEquals(listOf("b@example.com", "2026-02-12"), dao.queryArguments)
        assertEquals(predictions, result)
    }

    private class RecordingDao : ActivityHistoryManager {
        val records = mutableListOf<ActivityLog>()
        var queryArguments = emptyList<String>()

        override suspend fun insert(element: ActivityLog) {
            records.add(element)
        }

        override suspend fun insertAll(activityLogs: List<ActivityLog>) = error("Unexpected bulk insert")

        override suspend fun getAllDataOnDate(email: String, selectedDate: String): List<ActivityLog> {
            queryArguments = listOf(email, selectedDate)
            return records
        }

        override suspend fun getUserActivityOnDate(
            email: String,
            selectedDate: String,
            activity: String
        ): List<ActivityLog> {
            queryArguments = listOf(email, selectedDate, activity)
            return records
        }
    }
}
