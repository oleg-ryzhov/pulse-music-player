package com.example.pulse_music_player.data.files

import com.example.pulse_music_player.engine.files.Place
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FolderStoreTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val rock = Place("external_primary", "Music/Rock/")
    private val card = Place("1a2b-3c4d", "Music/Rock/")

    private fun file() = temp.root.resolve("folders.json")

    @Test
    fun remembersAndForgets() {
        FolderStore(file()).add(listOf(rock, card))
        FolderStore(file()).add(listOf(Place("external_primary", "music/rock/")))
        assertEquals(listOf(rock, card), FolderStore(file()).read())
        FolderStore(file()).remove(listOf(rock))
        assertEquals(listOf(card), FolderStore(file()).read())
    }

    @Test
    fun aDamagedFileCountsAsEmpty() {
        file().writeText("[{\"volume\":")
        assertEquals(emptyList<Place>(), FolderStore(file()).read())
        FolderStore(file()).add(listOf(rock))
        assertEquals(listOf(rock), FolderStore(file()).read())
    }
}
