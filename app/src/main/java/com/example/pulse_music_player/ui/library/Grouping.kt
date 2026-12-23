package com.example.pulse_music_player.ui.library

/** An album or an artist with its songs. */
data class Group<T>(val name: String, val items: List<T>)

/** Groups by a name, ignoring case. Items without one end up together, last. */
fun <T> groupByName(items: List<T>, unknown: String, name: (T) -> String?): List<Group<T>> {
    val named = items.groupBy { name(it)?.trim()?.lowercase().orEmpty() }
    return named.entries
        .sortedWith(compareBy<Map.Entry<String, List<T>>> { it.key.isEmpty() }.thenBy { it.key })
        .map { (key, list) ->
            Group(if (key.isEmpty()) unknown else name(list.first())!!.trim(), list)
        }
}
