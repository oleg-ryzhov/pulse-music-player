package com.example.pulse_music_player.engine

import com.example.pulse_music_player.data.repo.EnergyPoint
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

/** A plan may stop this much before the event ends and still count as covering it. */
const val PLAN_TOLERANCE_MS = 5_000L

/** When this much music or less is missing, the event starts later instead of ending early. */
const val LATEST_START_MS = 5 * 60_000L

/** Waiting this long is always fine, even when another song could still fill the time. */
private const val SHORT_WAIT_MS = 30_000L

/** Different plans tried for one request. The best one is kept. */
private const val ATTEMPTS = 40

/** The curve is compared with the music in pieces this long. */
private const val FIT_WINDOW_MS = 30_000L
private const val CURVE_STEP_MS = 10_000L

/**
 * How much of the music after a place decides whether it falls there. Short, because a cut
 * several seconds before the fall is heard as a cut in the middle of a loud part.
 */
private const val AFTER_CUT_MS = 4_000L

/** A song that is cut still plays for at least this long, and for at least half of itself. */
private const val SHORTEST_CUT_MS = 60_000L

/** The Pivot song goes on for at least this long after its moment. */
private const val AFTER_PIVOT_MS = 30_000L

/** Two songs at fixed times are at least this far apart. */
private const val PLACED_APART_MS = 10_000L

/** The music this close to a moment decides how strong the moment is. */
private const val MOMENT_MS = 20_000L

/** One track of a plan. Times count from the start of the event. */
data class PlannedTrack(
    val trackId: Long,
    val startOffsetMs: Long,
    /** How long until the next song starts, or until this one ends if it is the last. */
    val durationMs: Long,
    val energy: Int,
    /** Where in the song it starts. More than 0 when the beginning is skipped. */
    val songStartMs: Long = 0,
    /** How long the song before it goes on sounding while this one has already started. */
    val overlapMs: Long = 0
)

/** The time when a song's big moment has to be heard. [trackId] is null to let Pulse choose. */
data class PivotAim(val atMs: Long, val trackId: Long?)

/** A song the user wants to start at [atMs]. */
data class Placement(val trackId: Long, val atMs: Long)

sealed interface PlanWarning {
    /** The pool has no track that can be played. */
    data object NoTracks : PlanWarning

    /** Every track is used once and the event is not over yet. */
    data class PoolTooSmall(val coveredMs: Long, val eventMs: Long) : PlanWarning

    /** A little music is missing, so the first song starts [lateMs] after the event does. */
    data class StartsLate(val lateMs: Long) : PlanWarning

    /** How many times the same artist plays twice in a row. */
    data class ArtistRepeats(val count: Int) : PlanWarning

    /** Nobody knows where this song's big moment is, so its beginning is on the Pivot. */
    data class PivotWithoutMoment(val trackId: Long) : PlanWarning

    /** The big moment comes [lateMs] after the Pivot, or before it when negative. */
    data class PivotMissed(val trackId: Long, val lateMs: Long) : PlanWarning

    /** Another song with a fixed time starts [missingMs] before this one is over. */
    data class PlacedCut(val trackId: Long, val missingMs: Long) : PlanWarning

    /** The song cannot play at the time it was given. */
    data class PlacedLeftOut(val trackId: Long) : PlanWarning
}

data class Plan(
    val tracks: List<PlannedTrack>,
    val warnings: List<PlanWarning>
)

/**
 * Everything a plan depends on. The same request always gives the same plan.
 *
 * [fromMs], [alreadyUsed] and [artistBefore] plan the rest of a running event, for example
 * after a skip. [tolerance] lets songs that fit the curve almost equally well take turns.
 */
class PlanRequest(
    val pool: List<Candidate>,
    val curve: List<EnergyPoint>,
    val durationMs: Long,
    val seed: Int,
    val pivot: PivotAim? = null,
    val placed: List<Placement> = emptyList(),
    val tolerance: Int = 0,
    /** How long two songs play together when one ends and the next begins. */
    val overlapMs: Long = 0,
    val fromMs: Long = 0,
    val alreadyUsed: Set<Long> = emptySet(),
    val artistBefore: String? = null
)

/**
 * Fills an event with songs that follow the curve the user drew.
 *
 * Some songs have a fixed time: the Pivot song starts early, so that its big moment is heard
 * exactly at the Pivot, and placed songs start when the user said. The gaps between them are
 * filled with whole songs. What does not fit is cut off where the music is quiet or falls.
 *
 * Songs repeat only when the gap before a fixed song cannot be filled otherwise, and the same
 * artist does not play twice in a row while there is a choice.
 */
fun planEvent(request: PlanRequest): Plan {
    val planner = Planner(request)
    val tracks = planner.best()
    val byId = request.pool.associateBy { it.trackId }
    val rows = tracks.mapIndexed { index, it ->
        val song = byId.getValue(it.trackId)
        PlanRow(
            song.artist, it.startOffsetMs, it.durationMs, it.trackId, it.songStartMs,
            tracks.getOrNull(index + 1)?.overlapMs ?: 0, song.momentMs,
            song.shape?.endMs ?: song.durationMs
        )
    }
    return Plan(
        tracks,
        checkPlan(rows, request.durationMs, planner.pivot?.atMs, planner.wanted)
    )
}

/** A candidate with everything that is asked about it many times worked out once. */
private class Song(val candidate: Candidate) {
    val id = candidate.trackId
    val artist = candidate.artist
    private val shape = candidate.shape
    val length = candidate.durationMs

    /** A moment outside the music would be a mistake in the measuring, and the user's word wins. */
    val moment = candidate.momentMs?.takeIf { it in 0 until length }
    val start = minOf(shape?.startMs ?: 0, moment ?: Long.MAX_VALUE).coerceIn(0, length - 1)
    val end = maxOf(shape?.endMs ?: length, (moment ?: 0) + 1).coerceIn(start + 1, length)
    val average = candidate.effectiveEnergy.toDouble()
    private val sums = shape?.energy?.takeIf { it.isNotEmpty() }?.let { energy ->
        DoubleArray(energy.size + 1).also { for (i in energy.indices) it[i + 1] = it[i] + energy[i] }
    }
    private val mean = sums?.let { it.last() / (it.size - 1) } ?: average

    /** The average energy between two places in the song. */
    fun energy(fromMs: Long, toMs: Long): Double {
        if (sums == null || shape == null) return average
        val last = sums.size - 2
        val from = (fromMs / shape.stepMs).toInt().coerceIn(0, last)
        val to = ((toMs - 1) / shape.stepMs).toInt().coerceIn(from, last)
        return (sums[to + 1] - sums[from]) / (to + 1 - from)
    }

    /** 0 when the music before [atMs] is quiet or falls there, up to 40 in the middle of a loud part. */
    fun loudAt(atMs: Long, fadeMs: Long): Double {
        val fading = energy((atMs - maxOf(fadeMs, 1_000)).coerceAtLeast(0), atMs)
        val drop = (fading - energy(atMs, atMs + AFTER_CUT_MS)).coerceAtLeast(0.0)
        return (fading - mean + 20 - drop).coerceIn(0.0, 40.0)
    }
}

/** One song in a plan being made. It is heard from [from] to [to], its own times. */
private class Piece(val song: Song, overlapMs: Long, var start: Long = 0, var from: Long = song.start) {
    var to = song.end

    /** How long it goes on under the next song. */
    var under = minOf(overlapMs, (to - from) / 3)

    /** The time from its start to the start of the next song. */
    val space get() = to - from - under
}

private class Planner(private val request: PlanRequest) {
    /** Sorted, so that the order of the pool does not change the plan. */
    private val songs = request.pool.filter { it.durationMs > 0 }
        .distinctBy { it.trackId }.sortedBy { it.trackId }.map { Song(it) }
    private val from = request.fromMs
    private val until = request.durationMs
    private val overlap = request.overlapMs
    private val random = Random(request.seed)

    /** Null when there is none, or when it has already been heard. */
    val pivot = request.pivot?.takeIf { from <= it.atMs && it.atMs < until }

    /** Songs that still have to start at the time the user gave them. */
    val wanted = request.placed.filter {
        it.atMs in from until until && it.trackId !in request.alreadyUsed
    }.sortedBy { it.atMs }

    private val curve = IntArray(((until - from).coerceAtLeast(0) / CURVE_STEP_MS + 1).toInt()) {
        energyAt(request.curve, from + it * CURVE_STEP_MS)
    }

    /**
     * True when all songs together are only a little too short for the whole event. The rest
     * of a running event never waits: that would be a silence in the middle.
     */
    private val missingMs = until - songs.sumOf { Piece(it, overlap).space }
    private val nearlyEnough = from == 0L && request.alreadyUsed.isEmpty() &&
        missingMs in 1..LATEST_START_MS + overlap

    private fun curveAt(timeMs: Long) =
        curve[((timeMs - from) / CURVE_STEP_MS).toInt().coerceIn(0, curve.lastIndex)]

    fun best(): List<PlannedTrack> {
        if (songs.isEmpty() || from >= until) return emptyList()
        val pivotSong = pivot?.let { pivotSong(it) }
        return List(ATTEMPTS) {
            // Fresh pieces every time, because an attempt changes them.
            Attempt(Random(random.nextInt()), fixedPieces(pivotSong))
        }.minBy { it.cost }.tracks
    }

    /**
     * The song the user chose, unless it has been heard. Otherwise one with a strong moment,
     * whose music up to that moment follows the curve. Its average energy does not matter.
     */
    private fun pivotSong(aim: PivotAim): Song {
        songs.firstOrNull { it.id == aim.trackId && it.id !in request.alreadyUsed }?.let { return it }
        val taken = request.alreadyUsed + wanted.map { it.trackId }
        val free = songs.filter { it.id !in taken }.ifEmpty { songs }
        val withMoment = free.filter { it.moment != null }
        if (withMoment.isEmpty()) return pick(free) { -it.average }
        return pick(withMoment) { song ->
            val moment = song.moment!!
            val lead = moment - song.start
            val before = song.energy((moment - MOMENT_MS).coerceAtLeast(0), moment)
            val after = song.energy(moment, moment + MOMENT_MS)
            val tooLong = if (lead > aim.atMs - from) 15 else 0
            misfit(song, song.start, aim.atMs - lead, aim.atMs) + tooLong -
                0.5 * (after - before).coerceAtLeast(0.0) - 0.3 * after
        }
    }

    /** One of the songs with nearly the lowest cost. */
    private fun pick(from: List<Song>, chance: Random = random, cost: (Song) -> Double): Song {
        val costs = from.map(cost)
        val limit = costs.min() + request.tolerance
        return from.filterIndexed { index, _ -> costs[index] <= limit }.random(chance)
    }

    /**
     * How far the song is from the curve on average, when its place [songMs] is heard at
     * [startMs]. Only what is heard before [endMs] counts.
     */
    private fun misfit(song: Song, songMs: Long, startMs: Long, endMs: Long): Double {
        var place = songMs + (from - startMs).coerceAtLeast(0)
        var time = maxOf(startMs, from)
        val last = minOf(endMs, startMs + song.end - songMs)
        if (time >= last) return abs(song.average - curveAt(time))
        var sum = 0.0
        var count = 0
        while (time < last) {
            val length = minOf(FIT_WINDOW_MS, last - time)
            sum += abs(song.energy(place, place + length) - curveAt(time + length / 2))
            count++
            place += length
            time += length
        }
        return sum / count
    }

    /** The Pivot song and the placed songs that can keep their time, in order. */
    private fun fixedPieces(pivotSong: Song?): List<Piece> {
        val main = pivotSong?.let { song ->
            val at = pivot!!.atMs
            val moment = song.moment ?: song.start
            // Without enough time for the whole beginning, the song starts further in.
            val start = maxOf(from, at - (moment - song.start))
            Piece(song, overlap, start, moment - (at - start)).also {
                // The next song must not start over the moment when it is near the song's end.
                it.under = minOf(it.under, it.to - moment - AFTER_PIVOT_MS).coerceAtLeast(0)
            }
        }
        val pieces = mutableListOf<Piece>()
        for (place in wanted) {
            val song = songs.firstOrNull { it.id == place.trackId } ?: continue
            if (song === pivotSong) continue
            if (main != null && tooCloseToPivot(place.atMs, main, pivot!!.atMs)) continue
            val before = pieces.lastOrNull()
            if (before != null && place.atMs - before.start < PLACED_APART_MS) continue
            if (pieces.any { it.song === song }) continue
            pieces += Piece(song, overlap, place.atMs)
        }
        return (pieces + listOfNotNull(main)).sortedBy { it.start }
    }

    /**
     * True when a song must not start at [timeMs] because of the Pivot song [main]. Nothing may
     * cover the way into the big moment, or the moment itself. A song may follow sooner when
     * the Pivot song is over, but then at once: a few seconds are too short for another song.
     */
    private fun tooCloseToPivot(timeMs: Long, main: Piece, pivotMs: Long): Boolean {
        val over = main.start + main.space
        if (timeMs < main.start - PLACED_APART_MS) return false
        return timeMs < minOf(over, pivotMs + AFTER_PIVOT_MS) ||
            timeMs in over + main.under + 1..over + overlap
    }

    /** One way to fill the event. Lower [cost] is better. */
    private inner class Attempt(private val chance: Random, private val fixed: List<Piece>) {
        private val used = (request.alreadyUsed + fixed.map { it.song.id }).toMutableSet()
        private val pieces = mutableListOf<Piece>()
        private var cuts = 0.0
        private var repeated = 0

        init {
            var left: Piece? = null
            for (right in fixed + null) {
                val gapStart = left?.let { it.start + it.space } ?: from
                val gapEnd = right?.start ?: until
                // A song that nearly reaches the next fixed one just plays on under it.
                val enough = if (right == null) PLAN_TOLERANCE_MS else left?.under ?: 0
                if (gapEnd - gapStart > enough) {
                    if (right == null) fillToTheEnd(gapStart, left) else fillUpTo(right, gapStart, left)
                }
                right?.let { pieces += it }
                left = right
            }
        }

        val tracks: List<PlannedTrack> = pieces.mapIndexed { index, piece ->
            val next = pieces.getOrNull(index + 1)
            val whole = piece.to - piece.from
            val length = next?.let { it.start - piece.start } ?: minOf(whole, until - piece.start)
            val before = pieces.getOrNull(index - 1)
            val under = before?.let { it.to - it.from - (piece.start - it.start) } ?: 0
            PlannedTrack(
                piece.song.id, piece.start, length, piece.song.candidate.effectiveEnergy, piece.from,
                under.coerceIn(0, minOf(overlap, length / 2))
            )
        }

        /** Songs that follow the curve count most, then good cuts and artists that take turns. */
        val cost: Double = run {
            var misfits = 0.0
            var time = 0L
            pieces.forEachIndexed { index, piece ->
                val length = tracks[index].durationMs
                // Within the tolerance songs are equal here too. Otherwise the best attempt would
                // always have the same songs, and Regenerate would change nothing.
                val off = misfit(piece.song, piece.from, piece.start, piece.start + length)
                misfits += length * (off - request.tolerance).coerceAtLeast(0.0)
                time += length
            }
            val joins = pieces.zipWithNext { a, b ->
                abs(
                    a.song.energy((a.to - MOMENT_MS).coerceAtLeast(a.from), a.to) -
                        b.song.energy(b.from, b.from + MOMENT_MS)
                )
            }
            val artists = listOf(request.artistBefore) + pieces.map { it.song.artist }
            val sameTwice = artists.zipWithNext().count { (a, b) -> sameArtist(a, b) }
            // With just too little music, the attempts that leave the least silence are better.
            val silent = if (nearlyEnough) (until - from - time) / 10_000.0 else 0.0
            silent + misfits / maxOf(time, 1) + (if (joins.isEmpty()) 0.0 else 0.15 * joins.average()) +
                cuts / 10 + 4 * sameTwice + 6 * repeated
        }

        /**
         * Chooses the songs before [right] backwards, so that every one of them ends where the
         * next begins, and then takes off what sticks out at [gapStart]. The event may start a
         * little late when songs are missing. The time of [right] never changes.
         */
        private fun fillUpTo(right: Piece, gapStart: Long, left: Piece?) {
            val chosen = ArrayDeque<Piece>()
            var time = right.start
            var after = right.song
            while (time > gapStart) {
                // Never wait longer than music is missing while songs are left, and once songs
                // have to repeat anyway, a long silence makes no sense either.
                val longest = when {
                    songs.all { it.id in used } ->
                        if (repeated == 0) LATEST_START_MS else SHORT_WAIT_MS
                    nearlyEnough -> missingMs.coerceIn(SHORT_WAIT_MS, LATEST_START_MS)
                    else -> 0L
                }
                if (left == null && from == 0L && time - gapStart <= longest) break
                val song = choose(after, repeats = true) { song ->
                    val space = Piece(song, overlap).space
                    misfit(song, song.start, maxOf(time - space, from - song.length), time)
                } ?: break
                val piece = Piece(song, overlap)
                chosen.addFirst(piece)
                time -= piece.space
                after = song
            }
            cutOff(chosen, gapStart - time, opening = left == null, closing = false)
            place(chosen, maxOf(time, gapStart))
        }

        /** Chooses songs until the event ends. The last one may be cut off by the end. */
        private fun fillToTheEnd(gapStart: Long, left: Piece?) {
            val chosen = ArrayDeque<Piece>()
            var time = gapStart
            var before = left?.song
            while (until - time > PLAN_TOLERANCE_MS) {
                val song = choose(before, repeats = false) { misfit(it, it.start, time, until) } ?: break
                val piece = Piece(song, overlap)
                // Nothing comes after the last song.
                if (time + piece.to - piece.from >= until - PLAN_TOLERANCE_MS) piece.under = 0
                chosen.addLast(piece)
                time += piece.space
                before = song
            }
            cutOff(chosen, time - until, opening = false, closing = true)
            // Nothing follows the last song, so all of it is heard.
            val missing = until - time - (chosen.lastOrNull()?.under ?: 0)
            // Without a song at a fixed time everything can move: start late, end on time.
            val late = left == null && from == 0L && chosen.isNotEmpty() &&
                missing in PLAN_TOLERANCE_MS + 1..LATEST_START_MS
            place(chosen, if (late) gapStart + missing else gapStart)
        }

        private fun place(chosen: List<Piece>, gapStart: Long) {
            var time = gapStart
            for (piece in chosen) {
                piece.start = time
                time += piece.space
                pieces += piece
            }
        }

        /** The best song next to [neighbour]. Null when all are used and may not be repeated. */
        private fun choose(neighbour: Song?, repeats: Boolean, cost: (Song) -> Double): Song? {
            val unused = songs.filter { it.id !in used }
            val choices = unused.ifEmpty {
                if (!repeats) return null
                repeated++
                songs.filter { it !== neighbour }.ifEmpty { songs }
            }
            val artist = if (neighbour == null) request.artistBefore else neighbour.artist
            val spaced = choices.filterNot { sameArtist(it.artist, artist) }.ifEmpty { choices }
            return pick(spaced, chance, cost).also { used += it.id }
        }

        /**
         * Makes [chosen] shorter by [excess], in the way that is heard least: at the end of one
         * or two songs where the music is quiet or falls. At the [opening] of the event the
         * first song may start further in, and at the [closing] the last one may just fade out.
         */
        private fun cutOff(chosen: List<Piece>, excess: Long, opening: Boolean, closing: Boolean) {
            if (excess <= 0 || chosen.isEmpty()) return

            // The simple way out, which is always possible.
            val edge = if (closing) chosen.last() else chosen.first()
            val left = edge.space - excess
            var least = (if (opening || closing) 6.0 else 60.0) + if (left < SHORTEST_CUT_MS) 30 else 0
            var best = listOf(edge to excess)
            var skipBeginning = opening

            // For every number of seconds: the two songs that can lose them at the least cost.
            val seconds = ((excess + 999) / 1000).toInt()
            val first = IntArray(seconds + 1) { -1 }
            val second = IntArray(seconds + 1) { -1 }
            val costs = Array(chosen.size) { DoubleArray(seconds + 1) { Double.MAX_VALUE } }
            chosen.forEachIndexed { index, piece ->
                val whole = piece.to - piece.from
                val most = minOf(whole / 2, whole - SHORTEST_CUT_MS)
                for (s in 1..seconds) {
                    if (s * 1000L > most) break
                    costs[index][s] = cutCost(piece, s * 1000L)
                    if (first[s] < 0 || costs[index][s] < costs[first[s]][s]) {
                        second[s] = first[s]
                        first[s] = index
                    } else if (second[s] < 0 || costs[index][s] < costs[second[s]][s]) {
                        second[s] = index
                    }
                }
            }
            if (first[seconds] >= 0 && costs[first[seconds]][seconds] < least) {
                least = costs[first[seconds]][seconds]
                best = listOf(chosen[first[seconds]] to excess)
                skipBeginning = false
            }
            for (s in 1 until seconds) {
                val rest = ((excess - s * 1000L) / 1000.0).roundToInt().coerceAtLeast(1)
                for (a in intArrayOf(first[s], second[s])) {
                    val b = if (first[rest] != a) first[rest] else second[rest]
                    if (a < 0 || b < 0 || costs[a][s] + costs[b][rest] >= least) continue
                    least = costs[a][s] + costs[b][rest]
                    best = listOf(chosen[a] to s * 1000L, chosen[b] to excess - s * 1000L)
                    skipBeginning = false
                }
            }
            cuts += least
            for ((piece, length) in best) {
                if (skipBeginning) piece.from += length else piece.to -= length
            }
        }

        private fun cutCost(piece: Piece, length: Long): Double {
            val at = piece.to - length
            val moment = piece.song.moment
            // People wait for the big moment of a song they know.
            val missed = if (moment != null && at < moment + MOMENT_MS) 15 else 0
            return 10 + 20.0 * length / (piece.to - piece.from) + missed +
                piece.song.loudAt(at, piece.under)
        }
    }
}
