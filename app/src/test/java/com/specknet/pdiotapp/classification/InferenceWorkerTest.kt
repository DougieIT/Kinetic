package com.specknet.pdiotapp.classification

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class InferenceWorkerTest {
    @Test
    fun keepsOnlyNewestWaitingWindow() = runBlocking {
        val owner = Job()
        val started = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val done = CompletableDeferred<Unit>()
        val results = mutableListOf<Float>()
        val caller = Thread.currentThread()
        val worker = InferenceWorker<Array<FloatArray>, Float>(this + owner, { input ->
            assertNotSame(caller, Thread.currentThread())
            started.complete(Unit)
            check(release.await(5, TimeUnit.SECONDS))
            input.single().single()
        }, {
            assertSame(caller, Thread.currentThread())
            results.add(it)
            if (it == 3f) done.complete(Unit)
        }, {})
        try {
            worker.submit(arrayOf(floatArrayOf(1f)))
            withTimeout(5000) { started.await() }
            worker.submit(arrayOf(floatArrayOf(2f)))
            worker.submit(arrayOf(floatArrayOf(3f)))
            release.countDown()
            withTimeout(5000) { done.await() }
            assertEquals(listOf(1f, 3f), results)
        } finally {
            release.countDown()
            owner.cancelAndJoin()
        }
    }

    @Test
    fun cancellationWaitsForNativeRunAndDiscardsResults() = runBlocking {
        val owner = Job()
        val started = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val events = mutableListOf<String>()
        val worker = InferenceWorker<Array<FloatArray>, Unit>(this + owner, {
            events.add("run")
            started.complete(Unit)
            check(release.await(5, TimeUnit.SECONDS))
            events.add("returned")
        }, { events.add("published") }, { events.add("closed") })
        worker.submit(emptyArray())
        withTimeout(5000) { started.await() }
        worker.submit(emptyArray())
        owner.cancel()
        assertFalse(owner.isCompleted)
        release.countDown()
        withTimeout(5000) { owner.join() }
        worker.submit(emptyArray())
        assertEquals(listOf("run", "returned", "closed"), events)
    }
}
