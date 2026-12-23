package com.example.pulse_music_player.ui.library

import org.junit.Assert.assertEquals
import org.junit.Test

class GroupingTest {
    @Test
    fun ignoresCaseAndPutsUnknownLast() {
        val groups = groupByName(listOf("b", null, "A ", "a", " "), "Unknown") { it }
        assertEquals(listOf("A", "b", "Unknown"), groups.map { it.name })
        assertEquals(listOf(2, 1, 2), groups.map { it.items.size })
    }
}
