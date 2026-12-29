package com.example.pulse_music_player.engine.graph

import kotlin.math.abs
import kotlin.math.roundToInt

// How much each part counts. Together they are 1.
private const val LOUDNESS_WEIGHT = 0.5
private const val BRIGHTNESS_WEIGHT = 0.2
private const val ACTIVITY_WEIGHT = 0.3

// Where each part begins to count, and where it counts fully.
private const val QUIET_DB = -35.0
private const val LOUD_DB = -8.0
private const val DARK_DB = -30.0
private const val BRIGHT_DB = -8.0
private const val BUSY = 120.0

/** The loud parts of a modern recording are about this loud. */
private const val USUAL_LOUD_PART_DB = -12.0

/** Each value is averaged with this many seconds on both sides, the nearest ones the most. */
private const val SMOOTH_STEPS = 4

/** A rise has to last this long, and is compared with as much music before it. */
private const val MOMENT_WINDOW_STEPS = 20

/** The music just before the moment must be weaker too, not only the music long before it. */
private const val JUST_BEFORE_STEPS = 10

/** The music after the moment must be nearly as strong as the strongest part of the song. */
private const val NEAR_THE_TOP = 10.0

/** With a smaller rise than this the song has no clear big moment. */
private const val SMALLEST_MOMENT_RISE = 5.0

/** How many places are suggested at most. */
const val MOST_MOMENTS = 3

/** Suggestions closer together than this would be the same moment. */
private const val MOMENTS_APART_STEPS = 15

/** A hit is one second compared with this many seconds before it. */
private const val HIT_WINDOW_STEPS = 8

/**
 * The extra energy of this many seconds is added up. One second is not enough: a hit often
 * falls on the border of two, and then it would be found on one phone and missed on another.
 */
private const val HIT_STEPS = 3

/** Less extra energy than this is the normal beat of the music. */
private const val SMALLEST_HIT = 9.0

/** A hit counts only when the music before it was already about as strong as it gets. */
private const val STRONG_BEFORE = 8.0

/** The song clearly changes at a rise like this. A smaller one is a weaker idea than a hit. */
private const val BIG_RISE = 15.0

/** What a moment at the very end would gain over one at the beginning. */
private const val LATE_BONUS = 10.0

/** The energy of a song over time, 0 to 100 for every step. Empty when nothing was measured. */
fun energyGraph(measures: SongMeasures): IntArray {
    val raw = rawEnergy(measures)
    return IntArray(raw.size) { at ->
        var sum = 0.0
        var weights = 0
        for (i in maxOf(0, at - SMOOTH_STEPS)..minOf(raw.lastIndex, at + SMOOTH_STEPS)) {
            val weight = SMOOTH_STEPS + 1 - abs(i - at)
            sum += raw[i] * weight
            weights += weight
        }
        (sum / weights).roundToInt()
    }
}

/** One number for the whole song, or null when nothing was measured. */
fun averageEnergy(graph: IntArray): Int? =
    if (graph.isEmpty()) null else graph.average().roundToInt()

/** Moves the whole graph up or down, so its average becomes [energy]. The shape stays. */
fun movedTo(graph: IntArray, energy: Int): IntArray {
    val change = energy - (averageEnergy(graph) ?: return graph)
    return IntArray(graph.size) { (graph[it] + change).coerceIn(0, 100) }
}

/** Where the song's big moment most likely begins, or null when the song has no clear one. */
fun suggestMomentMs(measures: SongMeasures): Long? = suggestMomentsMs(measures).firstOrNull()

/**
 * Up to [MOST_MOMENTS] places where the song's big moment may begin, the best one first. Empty
 * when the song has no clear one.
 *
 * There are two kinds. A rise is where the music becomes stronger and stays strong. A hit is a
 * short stronger moment in music that is strong already, such as the scream in Dream On: a
 * rise can never find that. The best of each kind is always offered, because they are
 * different ideas. The rise comes first when it is a big one.
 */
fun suggestMomentsMs(measures: SongMeasures): List<Long> {
    // Not the smoothed graph, because smoothing would blur the exact second.
    val raw = rawEnergy(measures)
    // The song's own beginning is not its big moment.
    val steps = MOMENT_WINDOW_STEPS..raw.size - MOMENT_WINDOW_STEPS
    if (steps.isEmpty()) return emptyList()

    val sums = DoubleArray(raw.size + 1)
    for (i in raw.indices) sums[i + 1] = sums[i] + raw[i]
    fun average(from: Int, to: Int) = (sums[to] - sums[from]) / (to - from)

    val top = steps.maxOf { average(it, it + MOMENT_WINDOW_STEPS) }
    val rises = mutableListOf<Moment>()
    val hits = mutableListOf<Moment>()
    for (at in steps) {
        val after = average(at, at + MOMENT_WINDOW_STEPS)
        if (after < top - NEAR_THE_TOP) continue
        // Of two similar places, the later one and the one followed by stronger music is better.
        val bonus = LATE_BONUS * at / raw.size - (top - after)
        val justBefore = average(at - JUST_BEFORE_STEPS, at)
        val rise = after - maxOf(average(at - MOMENT_WINDOW_STEPS, at), justBefore)
        if (rise > SMALLEST_MOMENT_RISE) rises += Moment(at, rise, rise + bonus)

        val usual = average(at - HIT_WINDOW_STEPS, at)
        // The hit has to begin in this second, not in one of the next two.
        if (justBefore < top - STRONG_BEFORE || raw[at] < usual + 1) continue
        val hit = (at until at + HIT_STEPS).sumOf { (raw[it] - usual).coerceAtLeast(0.0) }
        if (hit > SMALLEST_HIT) hits += Moment(at, hit, hit + bonus)
    }

    val chosen = mutableListOf<Moment>()
    fun addBest(from: List<Moment>) {
        from.filter { new -> chosen.all { abs(it.at - new.at) >= MOMENTS_APART_STEPS } }
            .maxByOrNull { it.score }
            ?.let(chosen::add)
    }
    val riseFirst = (rises.maxByOrNull { it.score }?.size ?: 0.0) >= BIG_RISE
    addBest(if (riseFirst) rises else hits)
    addBest(if (riseFirst) hits else rises)
    while (chosen.size < MOST_MOMENTS) {
        val before = chosen.size
        addBest(rises + hits)
        if (chosen.size == before) break
    }
    return chosen.map { it.at.toLong() * measures.stepMs }
}

/** A step where the big moment may begin. A higher [score] is a better guess than others. */
private class Moment(val at: Int, val size: Double, val score: Double)

/** The energy of every step, 0 to 100, before smoothing. */
private fun rawEnergy(measures: SongMeasures): DoubleArray {
    val loudness = DoubleArray(measures.loudness.size) {
        (measures.loudness.at(it) / 255.0 - 1) * LOUDNESS_RANGE_DB
    }
    if (loudness.isEmpty()) return loudness
    // Old recordings are much quieter than new ones with the same energy. Making up for half
    // of the difference keeps them comparable, while a gentle song still counts as gentle.
    val loudPart = loudness.sortedArray()[loudness.lastIndex * 9 / 10]
    val makeUp = (USUAL_LOUD_PART_DB - loudPart) / 2

    return DoubleArray(loudness.size) {
        val loud = share(loudness[it] + makeUp, QUIET_DB, LOUD_DB)
        val brightnessDb = (measures.brightness.at(it) / 255.0 - 1) * BRIGHTNESS_RANGE_DB
        // Hiss in a nearly silent passage is bright, but it has no energy.
        val bright = share(brightnessDb, DARK_DB, BRIGHT_DB) * minOf(1.0, loud * 3)
        val busy = share(measures.activity.at(it).toDouble(), 0.0, BUSY)
        100 * (LOUDNESS_WEIGHT * loud + BRIGHTNESS_WEIGHT * bright + ACTIVITY_WEIGHT * busy)
    }
}

/** The byte at [index] as 0 to 255. Kotlin's bytes would go from -128 to 127. */
private fun ByteArray.at(index: Int): Int = this[index].toInt() and 0xFF

/** Where [value] lies between [from] (0) and [to] (1). */
private fun share(value: Double, from: Double, to: Double): Double =
    ((value - from) / (to - from)).coerceIn(0.0, 1.0)
