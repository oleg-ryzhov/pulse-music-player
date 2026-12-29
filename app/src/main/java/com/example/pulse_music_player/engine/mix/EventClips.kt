package com.example.pulse_music_player.engine.mix

import com.example.pulse_music_player.engine.PlannedTrack

/** Fades for places where no other song covers the change. */
private const val CUT_FADE_MS = 3_000L
private const val LAST_FADE_MS = 6_000L
private const val SOFT_END_MS = 1_000L
private const val INSIDE_FADE_MS = 1_500L

/** The next song may cover the way into a moment, but at least this much of a change is soft. */
private const val SHORTEST_OVERLAP_MS = 500L

/** What the mix has to know about a song: where its music is, and how loud it is. */
data class MixSound(val startMs: Long, val endMs: Long, val loudnessDb: Double)

/**
 * The clips of a whole event. The plan's times are kept exactly, so a moment that is planned
 * for the Pivot is there in the file too. [sounds] needs an entry for every planned song.
 */
fun eventClips(
    plan: List<PlannedTrack>, sounds: Map<Long, MixSound>, pivotAtMs: Long?
): List<MixClip> {
    /** How long the song at [index] and the one before it play together. */
    fun overlap(index: Int): Long {
        val item = plan.getOrNull(index) ?: return 0
        val lead = (pivotAtMs ?: -1) - item.startOffsetMs
        // A moment near the song's beginning must not be lost in the change of songs.
        return if (lead in 0 until item.durationMs) {
            minOf(item.overlapMs, maxOf(lead, SHORTEST_OVERLAP_MS))
        } else {
            item.overlapMs
        }
    }
    return plan.mapIndexed { index, item ->
        val sound = sounds.getValue(item.trackId)
        val under = overlap(index + 1)
        val length = item.durationMs + under
        val last = index == plan.lastIndex
        val cut = item.songStartMs + length < sound.endMs - 1_000
        val inside = item.songStartMs > sound.startMs + 1_000
        val fadeOut = when {
            cut -> maxOf(under, if (last) LAST_FADE_MS else CUT_FADE_MS)
            last -> CUT_FADE_MS
            else -> maxOf(under, SOFT_END_MS)
        }
        val fadeIn = if (inside && overlap(index) == 0L) INSIDE_FADE_MS else overlap(index)
        val start = msToFrames(item.startOffsetMs)
        MixClip(
            mixStart = start,
            songStart = msToFrames(item.songStartMs),
            frames = msToFrames(item.startOffsetMs + length) - start,
            gain = mixGain(sound.loudnessDb),
            fadeIn = msToFrames(minOf(fadeIn, length / 2)),
            fadeOut = msToFrames(minOf(fadeOut, length / 2))
        )
    }
}
