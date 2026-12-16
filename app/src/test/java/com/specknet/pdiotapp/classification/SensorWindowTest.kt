package com.specknet.pdiotapp.classification

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SensorWindowTest {
    private val window = SensorWindow(50)

    private fun addReading(index: Int) {
        val x = index.toFloat()
        window.add(x, -x, x + 0.5f)
    }

    @Test
    fun becomesReadyAtFiftyAndKeepsTheLatestFiftyInOrder() {
        (1..49).forEach(::addReading)
        assertEquals(49, window.size)
        assertFalse(window.isReady)

        addReading(50)
        assertTrue(window.isReady)
        val first = window.snapshot()

        addReading(51)
        assertTrue(window.isReady)
        val second = window.snapshot()

        assertEquals(50, first.size)
        assertEquals(50, second.size)
        for (i in first.indices) {
            val x = i + 1f
            assertArrayEquals(floatArrayOf(x, -x, x + 0.5f), first[i], 0f)
            assertArrayEquals(floatArrayOf(x + 1f, -x - 1f, x + 1.5f), second[i], 0f)
        }
    }

    @Test
    fun changingASnapshotDoesNotChangeTheWindow() {
        (1..50).forEach(::addReading)
        window.snapshot()[0][0] = 99f

        assertEquals(1f, window.snapshot()[0][0], 0f)
    }
}
