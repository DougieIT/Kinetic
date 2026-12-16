package com.specknet.pdiotapp.classification

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ClassificationSessionTest {
    private var now = 10_000L
    private val session = ClassificationSession { now }
    private val window = SensorWindow(50)

    @Test
    fun firstFullWindowCanPredictImmediately() {
        repeat(49) { window.add(1f, 2f, 3f) }
        assertNull(session.snapshotIfDue(window))

        window.add(1f, 2f, 3f)
        assertNotNull(session.snapshotIfDue(window))
    }

    @Test
    fun skippedReadingsDoNotRestartTheTwoSecondInterval() {
        repeat(50) { window.add(1f, 2f, 3f) }
        assertNotNull(session.snapshotIfDue(window))

        now += 1_999L
        assertNull(session.snapshotIfDue(window))
        now += 1L
        assertNotNull(session.snapshotIfDue(window))
        assertNull(session.snapshotIfDue(window))
    }
}
