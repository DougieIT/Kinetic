package com.specknet.pdiotapp.classification

import java.util.ArrayDeque

/** Owned by one receiver thread. Only snapshots should cross threads. */
class SensorWindow(private val capacity: Int) {
    init {
        require(capacity > 0) { "Window capacity must be positive" }
    }

    private val readings = ArrayDeque<FloatArray>(capacity)

    val size: Int get() = readings.size
    val isReady: Boolean get() = size == capacity

    fun add(x: Float, y: Float, z: Float) {
        if (isReady) readings.removeFirst()
        readings.addLast(floatArrayOf(x, y, z))
    }

    fun snapshot(): Array<FloatArray> = readings.map { it.copyOf() }.toTypedArray()
}
