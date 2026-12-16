package com.specknet.pdiotapp.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface ActivityHistoryManager {

    @Insert
    suspend fun insert(element: ActivityLog)

    @Query("SELECT * FROM activity_log WHERE userEmail = :email AND timeStamp LIKE :selectedDate || '%' AND activity = :activity")
    suspend fun getUserActivityOnDate(email: String, selectedDate: String, activity: String): List<ActivityLog>

    @Query("SELECT * FROM activity_log WHERE userEmail = :email AND timeStamp LIKE :selectedDate || '%'")
    suspend fun getAllDataOnDate(email: String, selectedDate: String) : List<ActivityLog>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(activityLogs: List<ActivityLog>)



}



