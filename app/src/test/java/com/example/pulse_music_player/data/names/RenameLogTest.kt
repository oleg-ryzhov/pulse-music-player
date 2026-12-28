package com.example.pulse_music_player.data.names

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RenameLogTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val first = listOf(OldName(1, 11, null, null, "a.mp3", "A - B.mp3"))
    private val second = listOf(OldName(2, 12, "Old \"title\"", "Кино", null, null, "New", "Queen"))

    @Test
    fun remembersAndForgetsInOrder() {
        val file = folder.root.resolve("names.json")
        val log = RenameLog(file)
        assertEquals(emptyList<List<OldName>>(), log.read())
        log.add(first)
        log.add(second)
        // A new object reads the file again, like the app after a restart.
        assertEquals(listOf(first, second), RenameLog(file).read())
        log.removeLast()
        assertEquals(listOf(first), log.read())
    }

    @Test
    fun aPartlyUndoneRenameKeepsOnlyTheRest() {
        val log = RenameLog(folder.root.resolve("names.json"))
        log.add(first)
        log.add(second + first)
        log.replaceLast(second)
        assertEquals(listOf(first, second), log.read())
    }

    @Test
    fun aDamagedFileCountsAsEmpty() {
        val file = folder.newFile()
        file.writeText("[[{")
        assertEquals(emptyList<List<OldName>>(), RenameLog(file).read())
    }
}
