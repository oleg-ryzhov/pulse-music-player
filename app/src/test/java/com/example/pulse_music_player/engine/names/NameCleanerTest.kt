package com.example.pulse_music_player.engine.names

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NameCleanerTest {
    private val known = setOf("offspring", "arcticmonkeys", "linkinpark")

    private fun check(
        title: String, artist: String?, wantTitle: String, wantArtist: String?, sure: Boolean = true
    ) = assertEquals(CleanName(wantTitle, wantArtist, sure), cleanName(title, artist, known))

    /** The worst names in the user's library. What only a lookup can know is not expected here. */
    @Test
    fun cleansTheWorstNames() {
        check("Bon Jovi - Always (Official Music Video)", null, "Always", "Bon Jovi")
        check(
            "Aerosmith - I don't wanna miss a thing", "Niche Films",
            "I Don't Wanna Miss a Thing", "Aerosmith"
        )
        check(
            "Chop Suey!, Chop Suey!", "System of a Down, System of a Down",
            "Chop Suey!", "System of a Down"
        )
        check(
            "Come Out And Play (Keep 'Em Separated)", null,
            "Come Out And Play (Keep 'Em Separated)", null, sure = false
        )
        check("Do I Wanna Know  Arctic Monkeys", "Unknown Artist", "Do I Wanna Know", "Arctic Monkeys")
        check(
            "Dream - Adrenaline [ft. PmBata] (Official Music Video)", null,
            "Adrenaline (ft. PmBata)", "Dream"
        )
        check("NEONI - Darkside (Lyrics)", null, "Darkside", "NEONI")
        check("The_Offspring_Your'e_Gonna_go", null, "You're Gonna Go", "The Offspring", sure = false)
        check("VIHODA NET", null, "VIHODA NET", null, sure = false)
        check(
            "What I ve Done (Cover  RADIO TAPOK)  Linking Park", null,
            "What I've Done (RADIO TAPOK cover)", "RADIO TAPOK", sure = false
        )
    }

    @Test
    fun keepsGoodNames() {
        for ((title, artist) in listOf(
            "Good Riddance (Time of Your Life)" to "Green Day", "21 Guns" to "Green Day",
            "bad guy" to "Billie Eilish", "1979" to "The Smashing Pumpkins", "Группа крови" to "Кино",
            "Self-Titled" to "Someone", "99 Luftballons" to "Nena"
        )) {
            val name = cleanName(title, artist, known)!!
            assertEquals(title to artist, name.title to name.artist)
        }
    }

    @Test
    fun removesBotsNumbersAndLabels() {
        check("01. Queen - Bohemian Rhapsody [@vkmusic_bot].mp3", null, "Bohemian Rhapsody", "Queen")
        check("@music_bot_Queen_-_Innuendo", null, "Innuendo", "Queen")
        check("Queen - Bohemian Rhapsody (muzmo.ru)", null, "Bohemian Rhapsody", "Queen")
        check("Кино – Группа крови (Официальный клип)", null, "Группа крови", "Кино")
        check("Queen - Somebody To Love Official Video", null, "Somebody to Love", "Queen")
        check("Nirvana - Lithium (Live 1992)", null, "Lithium (Live 1992)", "Nirvana")
    }

    @Test
    fun findsTheArtistOnEitherSide() {
        check("Numb - Linkin Park", "Linkin Park", "Numb", "Linkin Park")
        check("Numb - Linkin Park", null, "Numb", "Linkin Park", sure = false)
        check("Artist - Part One - Part Two", null, "Part One - Part Two", "Artist", sure = false)
    }

    @Test
    fun aVersionAfterADashIsNotASong() {
        check("Bohemian Rhapsody - Remastered 2011", "Queen", "Bohemian Rhapsody - Remastered 2011", "Queen")
        check("Always - Live", "Bon Jovi", "Always - Live", "Bon Jovi", sure = false)
        check("Queen - Innuendo Remastered", "Queen", "Innuendo Remastered", "Queen")
        check("Queen - Innuendo Edit", "Queen & Friends", "Innuendo Edit", "Queen")
    }

    @Test
    fun aWebsiteIsNoArtist() {
        check("Innuendo", "muzmo.ru", "Innuendo", null, sure = false)
        check("Innuendo", "Queen (muzmo.ru)", "Innuendo", "Queen")
    }

    @Test
    fun keepsTitlesThatRepeatThemselves() {
        check("Monday, Monday", "The Mamas & The Papas", "Monday, Monday", "The Mamas & The Papas", sure = false)
    }

    @Test
    fun refusesCodes() {
        assertNull(cleanName("4839201746", null))
        assertNull(cleanName("4839201746", "Queen"))
        assertNull(cleanName("a81f03bc77", null))
        assertNull(cleanName("505", null))
        assertNull(cleanName("(Official Video)", null))
    }

    @Test
    fun collectsKnownArtists() {
        assertEquals(
            setOf("offspring", "queen"),
            knownArtists(
                listOf("Self Esteem" to "The Offspring", "Queen - Innuendo" to null, "x" to "Unknown Artist")
            )
        )
    }
}
