package com.specknet.pdiotapp.classification

class ClassificationSession(private val nowMillis: () -> Long = System::currentTimeMillis) {
    private var lastPredictionMillis = 0L

    fun snapshotIfDue(window: SensorWindow): Array<FloatArray>? {
        if (!window.isReady) return null

        val now = nowMillis()
        if (now - lastPredictionMillis < MIN_INTERVAL_MILLIS) return null

        lastPredictionMillis = now
        return window.snapshot()
    }

    private companion object {
        const val MIN_INTERVAL_MILLIS = 2_000L
    }
}
