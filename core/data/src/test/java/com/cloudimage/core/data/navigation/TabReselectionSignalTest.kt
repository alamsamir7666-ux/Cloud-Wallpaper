package com.cloudimage.core.data.navigation

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * UI-audit R15: the reselect mailbox's contract — ticks only grow, a tick
 * belongs to exactly one destination, and a collector sees exactly what
 * was fired while it was listening.
 */
class TabReselectionSignalTest {
    @Test
    fun `ticks increase monotonically`() {
        val signal = TabReselectionSignal()
        val first = signal.fire("browse")
        val second = signal.fire("browse")
        val third = signal.fire("library")

        assertEquals(1L, first.value)
        assertEquals(2L, second.value)
        assertEquals(3L, third.value)
        assertTrue(second.value > first.value)
        assertTrue(third.value > second.value)
    }

    @Test
    fun `a tick answers only its own destination`() {
        val signal = TabReselectionSignal()
        val browseTick = signal.fire("browse")

        assertTrue(browseTick.isFor("browse"))
        assertFalse(browseTick.isFor("settings"))
    }

    @Test
    fun `a collector sees every tick it is shown one at a time`() =
        runTest {
            val signal = TabReselectionSignal()
            val received = mutableListOf<TabReselectionSignal.Tick>()
            val collector =
                // UNDISPATCHED so the collector has actually subscribed
                // before the first fire — a SharedFlow with no replay drops
                // emissions that land before subscription, and the test
                // dispatcher does not run a plain launch until a yield.
                launch(start = CoroutineStart.UNDISPATCHED) {
                    signal.ticks.collect { received.add(it) }
                }

            signal.fire("browse")
            yield()
            signal.fire("browse")
            yield()
            signal.fire("library")
            yield()

            collector.cancel()

            assertEquals(3, received.size)
            assertEquals("browse", received[0].route)
            assertEquals("browse", received[1].route)
            assertEquals("library", received[2].route)
            assertTrue(received[1].value > received[0].value)
            assertTrue(received[2].value > received[1].value)
        }

    @Test
    fun `a burst keeps only the latest tick`() =
        runTest {
            // The buffer is one tick deep and drops the oldest, so rapid
            // re-taps coalesce: whatever the screen is doing when it comes
            // up for air, it lands on the newest tick, never an older one.
            val signal = TabReselectionSignal()
            val received = mutableListOf<TabReselectionSignal.Tick>()
            val collector =
                launch(start = CoroutineStart.UNDISPATCHED) {
                    signal.ticks.collect { received.add(it) }
                }

            signal.fire("browse")
            signal.fire("browse")
            signal.fire("library")
            yield()

            collector.cancel()

            assertTrue(received.isNotEmpty())
            val last = received.last()
            assertEquals("library", last.route)
            assertEquals(3L, last.value)
        }

    @Test
    fun `each instance counts from one`() {
        // A fresh process is a fresh signal: no stale counters, no replayed
        // history — a screen that missed a tick while dead simply handles
        // the next one it sees.
        val a = TabReselectionSignal()
        val b = TabReselectionSignal()

        assertEquals(1L, a.fire("browse").value)
        assertEquals(1L, b.fire("search").value)
    }
}
