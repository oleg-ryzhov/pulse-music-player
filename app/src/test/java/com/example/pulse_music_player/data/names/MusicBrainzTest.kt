package com.example.pulse_music_player.data.names

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MusicBrainzTest {
    private fun song(title: String, artist: String, seconds: Long? = 200, score: Int = 100) =
        Recording(title, artist, seconds?.times(1000), score)

    @Test
    fun readsTheAnswer() {
        val json = """{"recordings":[
            {"title":"Under Pressure","score":100,"length":246306,"artist-credit":[
                {"name":"Queen","joinphrase":" & ","artist":{"name":"Queen"}},
                {"artist":{"name":"David Bowie"}}]},
            {"title":"No artist","score":90}]}"""
        assertEquals(
            listOf(Recording("Under Pressure", "Queen & David Bowie", 246306, 100)),
            readRecordings(json)
        )
        assertEquals(emptyList<Recording>(), readRecordings("{}"))
    }

    @Test
    fun sameTitleAndArtistAreSure() {
        assertEquals(
            FoundName("Dream On", "Aerosmith", sure = true),
            bestRecording("dream on", "AEROSMITH", 1, listOf(song("Dream On", "Aerosmith")))
        )
    }

    @Test
    fun keepsTheVersionOfTheSong() {
        assertEquals(
            FoundName("Lithium (Live)", "Nirvana", sure = true),
            bestRecording("Lithium (Live)", "nirvana", 1, listOf(song("Lithium", "Nirvana")))
        )
    }

    @Test
    fun aCutOffTitleIsAGuess() {
        assertEquals(
            FoundName("You're Gonna Go Far, Kid", "The Offspring", sure = false),
            bestRecording(
                "You're Gonna Go", "The Offspring", 1,
                listOf(song("You're Gonna Go Far, Kid", "The Offspring"))
            )
        )
    }

    @Test
    fun withoutAnArtistTheLengthMustFit() {
        val found = listOf(song("Always", "Erasure", 240), song("Always", "Bon Jovi", 353))
        assertEquals(
            FoundName("Always", "Bon Jovi", sure = false),
            bestRecording("Always", null, 352_000, found)
        )
        assertNull(bestRecording("Always", null, 100_000, found))
        assertNull(bestRecording("Always", null, 353_000, listOf(song("Always", "X", 353, score = 40))))
    }

    @Test
    fun writesTheSearch() {
        assertEquals(
            "recording:\"Say \\\"Hi\\\"\" AND artist:\"AC/DC\"",
            recordingQuery("Say \"Hi\" (Live)", "AC/DC")
        )
        assertEquals(
            "recording:\"(Intro)\" AND artist:\"X\"", recordingQuery("(Intro)", "X")
        )
    }

    /** Names without a dash, where nobody can say where the artist ends. */
    @Test
    fun findsTheArtistInsideTheName() {
        val found = listOf(
            song("The Show Must Go On", "The Starlight Singers", 259),
            song("The Show Must Go On", "Queen", 243, score = 60)
        )
        val queen = FoundName("The Show Must Go On", "Queen", sure = true)
        assertEquals(queen, bestRecording("Queen The Show Must Go On", null, 243_000, found))
        assertEquals(queen, bestRecording("the show must go on - queen", null, 243_000, found))
        assertEquals(
            queen.copy(sure = false),
            bestRecording("Queen The Show Must Go On", null, 100_000, found)
        )
        assertEquals(
            FoundName("The Show Must Go On (Live)", "Queen", sure = false),
            bestRecording("Queen The Show Must Go On (Live)", null, 1, found)
        )
    }

    @Test
    fun aCutOffNameWithTheArtistIsAGuess() {
        val found = listOf(song("You're Gonna Go Far, Kid", "The Offspring"))
        assertEquals(
            FoundName("You're Gonna Go Far, Kid", "The Offspring", sure = false),
            bestRecording("The Offspring You're Gonna Go", null, 1, found)
        )
        // Only the artist: that could be any of their songs.
        assertNull(bestRecording("The Offspring", null, 1, found))
    }

    @Test
    fun writesPlainApostrophes() {
        val json = """{"recordings":[{"title":"You\u2019re Gonna Go","score":100,
            "artist-credit":[{"name":"The Offspring"}]}]}"""
        assertEquals("You're Gonna Go", readRecordings(json).single().title)
    }
}
