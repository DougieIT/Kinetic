package com.specknet.pdiotapp.classification

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit.SECONDS
import java.util.concurrent.atomic.AtomicReference

class MonitoringClassifierTest {
    private val alice = MonitoringSession.User("a", "alice@example.com")
    private val bob = MonitoringSession.User("b", "bob@example.com")
    private val login = AtomicReference<MonitoringSession.User?>()
    private val results = LinkedBlockingQueue<Pair<String, List<String>>>()
    private val released = CountDownLatch(1)

    private fun classifier(beforePredict: () -> Unit = {}) = MonitoringClassifier(
        currentUser = login::get,
        predict = { readings ->
            beforePredict()
            listOf(readings.first()[0].toString(), readings.last()[0].toString(), readings.size.toString())
        },
        publish = { user, labels -> results.add(user.email to labels) },
        release = { released.countDown() }
    )

    private fun MonitoringClassifier.feed(range: IntRange) {
        for (n in range) onReading(n.toFloat(), 0f, 0f)
    }

    @Test
    fun sensorFirstIgnoresReadingsBeforeLogin() {
        val monitor = classifier()
        try {
            monitor.feed(1..100)
            login.set(alice)
            monitor.feed(101..150)
            assertEquals(alice.email to listOf("101.0", "150.0", "50"), results.poll(5, SECONDS))
        } finally {
            monitor.close()
        }
    }

    @Test
    fun loginFirstRequiresFreshWindowAfterDisconnectAndAccountChange() {
        login.set(alice)
        val monitor = classifier()
        try {
            monitor.feed(1..49)
            monitor.reset()
            monitor.feed(50..99)
            assertEquals(alice.email to listOf("50.0", "99.0", "50"), results.poll(5, SECONDS))
            login.set(bob)
            monitor.feed(100..149)
            assertEquals(bob.email to listOf("100.0", "149.0", "50"), results.poll(5, SECONDS))
        } finally {
            monitor.close()
        }
    }

    @Test
    fun changedLoginDiscardsInFlightResultBeforeNextWindow() {
        verifyStaleResult { login.set(bob) }
    }

    @Test
    fun disconnectDiscardsInFlightResultEvenForSameUser() {
        verifyStaleResult { it.reset() }
    }

    private fun verifyStaleResult(change: (MonitoringClassifier) -> Unit) {
        login.set(alice)
        val started = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val monitor = classifier {
            started.countDown()
            check(resume.await(5, SECONDS))
        }
        try {
            monitor.feed(1..50)
            assertTrue(started.await(5, SECONDS))
            change(monitor)
            monitor.feed(51..100)
            resume.countDown()
            assertEquals(login.get()!!.email to listOf("51.0", "100.0", "50"), results.poll(5, SECONDS))
        } finally {
            resume.countDown()
            monitor.close()
        }
    }

    @Test
    fun shutdownDiscardsInFlightResultAndReleasesAfterRun() {
        login.set(alice)
        val started = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val monitor = classifier {
            started.countDown()
            check(resume.await(5, SECONDS))
        }
        try {
            monitor.feed(1..50)
            assertTrue(started.await(5, SECONDS))
            monitor.close()
            monitor.feed(51..100)
            assertEquals(1L, released.count)
        } finally {
            resume.countDown()
            monitor.close()
        }
        assertTrue(released.await(5, SECONDS))
        assertTrue(results.isEmpty())
    }
}
