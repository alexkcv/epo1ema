package fi.ema.epo

import fi.ema.epo.schedule.Scheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SchedulerTest {

    private val start = 9 * 60
    private val end = 21 * 60
    private val n = Protocol.PROMPTS_PER_DAY
    private val gap = Protocol.MIN_GAP_MINUTES

    @Test
    fun fivePromptsOnePerBlockInsideWindowWithGap() {
        val rnd = Random(1234)
        repeat(5_000) {
            val times = Scheduler.generate(start, end, n, gap, rnd)
            assertEquals(n, times.size)
            times.forEachIndexed { i, t ->
                assertTrue("inside window: $t", t in start until end)
                assertEquals("block of $t", i, Scheduler.blockOf(t, start, end, n))
            }
            times.zipWithNext().forEach { (a, b) -> assertTrue("gap $a -> $b", b - a >= gap) }
        }
    }

    @Test
    fun timesAreSpreadAcrossWholeBlocks() {
        // Over many days, block 1 should produce early and late times (not stuck at one point).
        val rnd = Random(42)
        val firsts = (1..2_000).map { Scheduler.generate(start, end, n, gap, rnd).first() }
        assertTrue(firsts.min() < start + 20)
        assertTrue(firsts.max() > start + 120)
    }

    @Test
    fun shortestAllowedWindowStillWorks() {
        val s = 8 * 60
        val e = s + Protocol.MIN_WAKING_WINDOW_MINUTES
        val rnd = Random(7)
        repeat(2_000) {
            val times = Scheduler.generate(s, e, n, gap, rnd)
            assertEquals(n, times.size)
            times.zipWithNext().forEach { (a, b) -> assertTrue(b - a >= gap) }
        }
    }

    @Test
    fun tooShortWindowFallsBackToEvenSpacing() {
        val times = Scheduler.generate(600, 600 + 200, n, gap)
        assertEquals(listOf(620, 660, 700, 740, 780), times)
    }
}
