package com.specknet.pdiotapp.history

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class PredictionRecorder(private val repository: ActivityRepository) {
    private val job = SupervisorJob()
    private val scope = CoroutineScope(job + Dispatchers.IO)
    private var closed = false

    /** Returns whether the write was accepted, before Room completes it. */
    @Synchronized
    fun record(email: String, prediction: String): Boolean {
        if (closed) return false
        scope.launch {
            try {
                repository.recordPrediction(email, prediction)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("PredictionRecorder", "Database write failed", e)
            }
        }
        return true
    }

    @Synchronized
    fun close() {
        // A completing job can remain active while its children finish.
        closed = true
        job.complete()
    }
}
