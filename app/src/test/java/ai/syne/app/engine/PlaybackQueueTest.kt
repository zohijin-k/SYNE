package ai.syne.app.engine

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.SECONDS
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class PlaybackQueueTest {
    @Test fun blockedWriteKeepsExclusiveOwnership() = runBlocking {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val events = java.util.Collections.synchronizedList(mutableListOf<String>())
        val queue = PlaybackQueue { events.add("error") }
        val old = queue.start { stopping ->
            entered.countDown()
            if (release.await(5, SECONDS) && stopping()) events.add("released")
        }
        try {
            assertTrue(entered.await(2, SECONDS))
            queue.stop()
            val cancelled = queue.start { events.add("cancelled") }
            queue.stop()
            assertTrue(cancelled.isCompleted)
            val next = queue.start { events.add("next") }
            assertSame(next, queue.start { events.add("duplicate") })
            assertFalse(old.isCompleted)
            assertTrue(events.isEmpty())
            release.countDown()
            withTimeout(3000) { next.join() }
            assertTrue(old.isCompleted)
            assertEquals(listOf("released", "next"), events)
        } finally {
            release.countDown()
        }
    }

    @Test fun failureBeforePlayingCompletesAndAllowsRestart() = runBlocking {
        val errors = AtomicInteger()
        val queue = PlaybackQueue { errors.incrementAndGet() }
        withTimeout(3000) {
            queue.start { error("track init") }.join()
            queue.start { error("write") }.join()
            queue.start { }.join()
        }
        assertEquals(2, errors.get())
    }
}
