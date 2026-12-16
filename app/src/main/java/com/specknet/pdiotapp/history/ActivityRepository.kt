package com.specknet.pdiotapp.history

import com.specknet.pdiotapp.database.ActivityHistoryManager
import com.specknet.pdiotapp.database.ActivityLog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ActivityRepository @JvmOverloads constructor(
    private val historyManager: ActivityHistoryManager,
    private val now: () -> Date = { Date() }
) {
    suspend fun recordPrediction(userEmail: String, activity: String): ActivityLog {
        val timestamp = SimpleDateFormat("dd-MM-yyyy HH:mm:ss", Locale.getDefault()).format(now())
        val prediction = ActivityLog(userEmail = userEmail, timeStamp = timestamp, activity = activity)
        historyManager.insert(prediction)
        return prediction
    }

    suspend fun getPredictionsOnDate(
        userEmail: String,
        date: String,
        activity: String? = null
    ): List<ActivityLog> = if (activity == null) {
        historyManager.getAllDataOnDate(userEmail, date)
    } else {
        historyManager.getUserActivityOnDate(userEmail, date, activity)
    }
}
