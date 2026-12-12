package com.example.pulse_music_player.playback

/** What gets saved: the queue as MediaStore ids, which item is current, and where in it. */
data class SavedQueue(val ids: List<Long>, val index: Int, val positionMs: Long)

data class RestorePlan(val ids: List<Long>, val index: Int, val positionMs: Long)

fun encodeIds(ids: List<Long>): String = ids.joinToString(",")

fun decodeIds(text: String?): List<Long> =
    text?.split(',')?.mapNotNull { it.trim().toLongOrNull() } ?: emptyList()

/**
 * Turns a saved queue into what can really be restored. Tracks that no longer exist are
 * dropped. If the current track is gone, restore starts at the track now in its place,
 * from the beginning. Returns null when nothing is left.
 */
fun planRestore(saved: SavedQueue, known: Set<Long>): RestorePlan? {
    val kept = saved.ids.filter { it in known }
    if (kept.isEmpty()) return null

    val savedIndex = saved.index.coerceIn(0, saved.ids.size - 1)
    val before = saved.ids.take(savedIndex).count { it in known }
    val currentSurvived = saved.ids[savedIndex] in known

    return if (currentSurvived) {
        RestorePlan(kept, before, saved.positionMs.coerceAtLeast(0))
    } else {
        RestorePlan(kept, before.coerceAtMost(kept.size - 1), 0)
    }
}
