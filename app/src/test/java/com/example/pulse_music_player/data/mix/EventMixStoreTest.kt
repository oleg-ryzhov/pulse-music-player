package com.example.pulse_music_player.data.mix

import com.example.pulse_music_player.engine.PlannedTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EventMixStoreTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val plan = listOf(PlannedTrack(5, 0, 1000, 40), PlannedTrack(6, 1000, 2000, 70, 300, 200))

    private fun mix(store: EventMixStore, pivot: Long? = 1500) = EventMix(
        3, "New \"Year\"", store.audio(3), 3000, pivot, plan, mapOf(5L to "Песня", 6L to "B")
    )

    @Test
    fun aMixComesBackAsItWas() {
        val store = EventMixStore(temp.root)
        assertNull(store.read(3))
        for (pivot in listOf(1500L, null)) {
            store.unfinished(3).writeText("music")
            store.finish(mix(store, pivot))
            val read = store.read(3)!!
            assertEquals("music", read.file.readText())
            assertEquals(mix(store, pivot).copy(plan = plan.map { it.copy(energy = 0) }), read)
            assertTrue(read.isMadeFrom(plan, pivot))
            assertFalse(store.unfinished(3).exists())
        }
        store.delete(3)
        assertNull(store.read(3))
        assertEquals(0, temp.root.list()!!.size)
    }

    @Test
    fun aChangedPlanOrPivotMakesItOutOfDate() {
        val mix = mix(EventMixStore(temp.root))
        assertFalse(mix.isMadeFrom(plan.dropLast(1), 1500))
        assertFalse(mix.isMadeFrom(plan.map { it.copy(songStartMs = 9) }, 1500))
        assertFalse(mix.isMadeFrom(plan, 1501))
        // The energy of a song changes nothing that is heard.
        assertTrue(mix.isMadeFrom(plan.map { it.copy(energy = 1) }, 1500))
    }

    @Test
    fun nothingIsLeftOfAnInterruptedMix() {
        val store = EventMixStore(temp.root)
        store.unfinished(3).writeText("half")
        store.delete(3)
        assertEquals(0, temp.root.list()!!.size)

        store.unfinished(3).writeText("music")
        store.finish(mix(store))
        store.unfinished(4).writeText("half")
        temp.newFile("event-3.json.new")
        store.deleteUnfinished()
        assertEquals(setOf("event-3.m4a", "event-3.json"), temp.root.list()!!.toSet())
    }

    @Test
    fun musicWithoutADescriptionOrWithADamagedOneDoesNotCount() {
        val store = EventMixStore(temp.root)
        store.audio(3).writeText("music")
        assertNull(store.read(3))
        temp.newFile("event-3.json").writeText("{\"name\":")
        assertNull(store.read(3))
    }
}
