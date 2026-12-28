package com.example.pulse_music_player.engine.names

import org.junit.Assert.assertEquals
import org.junit.Test

class NameSuggestionsTest {
    private fun song(
        title: String, artist: String?, file: String,
        customTitle: String? = null, customArtist: String? = null
    ) = NamedSong(1, title, artist, customTitle, customArtist, file)

    private fun suggest(song: NamedSong) = suggestNames(listOf(song)).singleOrNull()

    @Test
    fun leavesFinishedSongsAlone() {
        assertEquals(null, suggest(song("Dream On", "Aerosmith", "Aerosmith - Dream On.mp3")))
        assertEquals(null, suggest(song("Dream On", "Aerosmith", "Aerosmith - Dream On (2).mp3")))
    }

    @Test
    fun aBadFileNameIsEnoughToSuggest() {
        assertEquals(
            NameSuggestion(1, "Dream On", "Aerosmith", true),
            suggest(song("Dream On", "Aerosmith", "track_123.mp3"))
        )
    }

    @Test
    fun neverChangesNamesTheUserChose() {
        assertEquals(
            NameSuggestion(1, "MY SONG", "me", true),
            suggest(song("x", "y", "x.mp3", "MY SONG", "me"))
        )
        assertEquals(null, suggest(song("x", "y", "me - MY SONG.mp3", "MY SONG", "me")))
    }

    @Test
    fun keepsTheHalfTheUserChose() {
        assertEquals(
            NameSuggestion(1, "My title", "Queen", true),
            suggest(song("Queen - Innuendo", null, "x.mp3", customTitle = "My title"))
        )
        assertEquals(
            NameSuggestion(1, "Innuendo", "My band", true),
            suggest(song("Innuendo (Official Video)", "Queen", "x.mp3", customArtist = "My band"))
        )
    }

    @Test
    fun aClearedArtistStaysCleared() {
        assertEquals(null, suggest(song("x", "y", "x.mp3", "My song", "")))
    }

    @Test
    fun otherCapitalsInTheFileNameAreFine() {
        assertEquals(null, suggest(song("Dream On", "Aerosmith", "aerosmith - dream on.mp3")))
        val file = WantedFile(1, "a", "aerosmith - dream on.mp3", "Aerosmith - Dream On.mp3")
        assertEquals(emptyMap<Long, String>(), planFileNames(listOf(file), mapOf("a" to listOf(file.current))))
    }

    @Test
    fun fileNamesDoNotMatterWhenTheyCannotChange() {
        val song = song("Dream On", "Aerosmith", "track_123.mp3")
        assertEquals(emptyList<NameSuggestion>(), suggestNames(listOf(song), filesCanChange = false))
    }

    @Test
    fun takesTheArtistFromTheFileName() {
        assertEquals("Queen", suggest(song("Innuendo", null, "Queen - Innuendo.mp3"))?.artist)
    }

    @Test
    fun filesInAFolderNeverGetTheSameName() {
        val plan = planFileNames(
            listOf(
                WantedFile(1, "a", "x.mp3", "Q - S.mp3"),
                WantedFile(2, "a", "y.mp3", "Q - S.mp3"),
                WantedFile(3, "b", "z.mp3", "Q - S.mp3"),
                WantedFile(4, "a", "Q - T (2).mp3", "Q - T.mp3")
            ),
            mapOf("a" to listOf("x.mp3", "y.mp3", "q - t.mp3", "Q - T (2).mp3"), "b" to listOf("z.mp3"))
        )
        assertEquals(mapOf(1L to "Q - S.mp3", 2L to "Q - S (2).mp3", 3L to "Q - S.mp3"), plan)
    }

    @Test
    fun readsAnswersFromAnAiChat() {
        val answer = """
            Here you go:
            1. Queen - Innuendo
            **2.** **AC/DC** - **T.N.T.**
            3) Кино – Группа крови
            4. unknown
            5. A - B
            5. C - D
            9. Too - High
        """.trimIndent()
        assertEquals(
            mapOf(1 to ("Queen" to "Innuendo"), 2 to ("AC/DC" to "T.N.T."), 3 to ("Кино" to "Группа крови")),
            readAnswer(answer, 5)
        )
    }
}
