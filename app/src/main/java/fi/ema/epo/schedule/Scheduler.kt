package fi.ema.epo.schedule

import kotlin.random.Random

/**
 * Stratified semi-random sampling (pure logic, no Android code, unit-tested).
 *
 * The waking window [startMin, endMin) is split into [n] equal blocks and one
 * prompt time is drawn uniformly at random inside each block. Draws are repeated
 * until every pair of consecutive prompts is at least [minGap] minutes apart.
 * Times are minutes since midnight.
 */
object Scheduler {

    fun generate(
        startMin: Int,
        endMin: Int,
        n: Int,
        minGap: Int,
        random: Random = Random.Default,
    ): List<Int> {
        require(n > 0) { "n must be positive" }
        require(endMin > startMin) { "end must be after start" }
        val length = endMin - startMin
        val block = length.toDouble() / n

        // If the blocks are too short for the gap rule, fall back to block midpoints
        // (evenly spaced, as far apart as the window allows).
        if (block < minGap) return midpoints(startMin, block, n)

        repeat(10_000) {
            val times = (0 until n).map { i ->
                val from = startMin + (i * block).toInt()
                val to = startMin + ((i + 1) * block).toInt()   // exclusive
                from + random.nextInt(to - from)
            }
            if (times.zipWithNext().all { (a, b) -> b - a >= minGap }) return times
        }
        return midpoints(startMin, block, n)
    }

    private fun midpoints(startMin: Int, block: Double, n: Int): List<Int> =
        (0 until n).map { i -> startMin + ((i + 0.5) * block).toInt() }

    /** Index of the block (0-based) that [minute] falls into. */
    fun blockOf(minute: Int, startMin: Int, endMin: Int, n: Int): Int {
        val block = (endMin - startMin).toDouble() / n
        return ((minute - startMin) / block).toInt().coerceIn(0, n - 1)
    }
}
