package com.example.pulse_music_player.data.backup

import com.example.pulse_music_player.data.db.EnergySource
import com.example.pulse_music_player.data.db.PivotStyle
import com.example.pulse_music_player.data.db.Track
import com.example.pulse_music_player.data.repo.EnergyPoint
import com.example.pulse_music_player.data.repo.MAX_PLAYLIST_NAME
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RestorePlanTest {
    private val found = mapOf(0 to 10L, 1 to 11L, 2 to 12L)

    private fun playlist(name: String, vararg songs: Int) = BackupPlaylist(name, 5, songs.toList())

    /** The playlists as they are after [steps] have been carried out. */
    private fun after(current: List<CurrentPlaylist>, steps: List<PlaylistStep>) =
        current + steps.filterIsInstance<PlaylistStep.Add>().mapIndexed { index, step ->
            CurrentPlaylist(100L + index, step.name, step.trackIds, step.createdAt)
        }

    @Test
    fun samePlaylistIsKept() {
        val current = listOf(CurrentPlaylist(1, "Party", listOf(10, 11), 5))
        val steps = planPlaylists(listOf(playlist("Party", 0, 1)), current, found)
        assertEquals(listOf(PlaylistStep.Keep(1)), steps)
    }

    @Test
    fun sameNameWithOtherSongsIsRestoredBesideItAndOnlyOnce() {
        val current = listOf(CurrentPlaylist(1, "Party", listOf(12), 4))
        val file = listOf(playlist("Party", 0, 1))
        val steps = planPlaylists(file, current, found)
        assertEquals(listOf(PlaylistStep.Add("Party (restored)", 5, listOf(10, 11))), steps)

        val again = planPlaylists(file, after(current, steps), found)
        assertEquals(listOf(PlaylistStep.Keep(100)), again)
    }

    @Test
    fun twoPlaylistsWithOneNameBothComeBack() {
        val file = listOf(playlist("Mix", 0), playlist("Mix", 1))
        val steps = planPlaylists(file, emptyList(), found)
        assertEquals(
            listOf(
                PlaylistStep.Add("Mix", 5, listOf(10)),
                PlaylistStep.Add("Mix (restored)", 5, listOf(11))
            ),
            steps
        )
        val again = planPlaylists(file, after(emptyList(), steps), found)
        assertEquals(listOf(PlaylistStep.Keep(100), PlaylistStep.Keep(101)), again)
    }

    @Test
    fun orderAndRepeatsArePreserved() {
        val steps = planPlaylists(listOf(playlist("A", 2, 0, 2, 1)), emptyList(), found)
        assertEquals(listOf(12L, 10L, 12L, 11L), (steps.single() as PlaylistStep.Add).trackIds)
    }

    @Test
    fun missingSongsAreLeftOut() {
        val steps = planPlaylists(listOf(playlist("A", 7, 1, 8)), emptyList(), found)
        assertEquals(listOf(11L), (steps.single() as PlaylistStep.Add).trackIds)
    }

    @Test
    fun playlistWithNoSongsOnThePhoneIsSkipped() {
        val steps = planPlaylists(listOf(playlist("A", 7, 8)), emptyList(), found)
        assertEquals(listOf(PlaylistStep.Skip), steps)
    }

    @Test
    fun emptyPlaylistIsAddedOnce() {
        val file = listOf(playlist("Empty"))
        val steps = planPlaylists(file, emptyList(), found)
        assertEquals(listOf(PlaylistStep.Add("Empty", 5, emptyList())), steps)
        assertEquals(
            listOf(PlaylistStep.Keep(100)),
            planPlaylists(file, after(emptyList(), steps), found)
        )
    }

    @Test
    fun longNamesStayWithinTheLimit() {
        val name = "x".repeat(MAX_PLAYLIST_NAME)
        val current = listOf(CurrentPlaylist(1, name, listOf(12), 4))
        val file = listOf(playlist(name, 0), playlist(name, 1))
        val steps = planPlaylists(file, current, found)
        val names = steps.map { (it as PlaylistStep.Add).name }
        assertTrue(names.all { it.length <= MAX_PLAYLIST_NAME })
        assertTrue(names[0].endsWith("(restored)"))
        assertTrue(names[1].endsWith("(restored 2)"))
        assertEquals(
            listOf(PlaylistStep.Keep(100), PlaylistStep.Keep(101)),
            planPlaylists(file, after(current, steps), found)
        )
    }

    private val track = Track(
        id = 1, mediaStoreId = 2, uri = "u", fileTitle = "t", genre = "Pop", durationMs = 100_000
    )
    private val saved = BackupTrack(
        "a.mp3", "Music/", 1, 100_000, 2, "t", null, null, "Disco", null, 70,
        EnergySource.USER, 120, 5_000, emptyList()
    )

    @Test
    fun mergeFillsGaps() {
        assertEquals(
            track.copy(
                energy = 70, energySource = EnergySource.USER, bpm = 120,
                dropOffsetMs = 5_000, genre = "Disco"
            ),
            mergeTrack(track, saved, fileGenre = "Pop")
        )
    }

    @Test
    fun mergeNeverReplacesUserValues() {
        val set = track.copy(
            energy = 10, energySource = EnergySource.USER, bpm = 90, dropOffsetMs = 1, genre = "Mine"
        )
        assertEquals(set, mergeTrack(set, saved.copy(energySource = EnergySource.FILE), "Pop"))
    }

    @Test
    fun mergeTakesSavedGenreOnlyOverTheFilesOwn() {
        assertEquals("Disco", mergeTrack(track, saved, "Pop").genre)
        assertEquals("Pop", mergeTrack(track, saved, "Rock").genre)
        assertEquals("Pop", mergeTrack(track, saved.copy(genre = null), "Pop").genre)
    }

    @Test
    fun mergeIgnoresValuesOutOfRange() {
        for (bad in listOf(saved.copy(bpm = 29, momentMs = -1), saved.copy(bpm = 301, momentMs = 100_001))) {
            val merged = mergeTrack(track, bad, "Pop")
            assertEquals(null, merged.bpm)
            assertEquals(null, merged.dropOffsetMs)
        }
    }

    @Test
    fun aPartlyRestoredPlaylistIsCompletedInsteadOfCopied() {
        val file = listOf(playlist("Party", 0, 1, 2, 0))
        val partial = planPlaylists(file, emptyList(), mapOf(1 to 11L))
        val steps = planPlaylists(file, after(emptyList(), partial), found)
        assertEquals(listOf(PlaylistStep.Extend(100, "Party", listOf(10, 11, 12, 10))), steps)
    }

    @Test
    fun aPlaylistThatGrewOrWasRenamedSinceTheExportIsKept() {
        val current = listOf(CurrentPlaylist(1, "New name", listOf(10, 12, 11), 5))
        assertEquals(
            listOf(PlaylistStep.Keep(1)),
            planPlaylists(listOf(playlist("Party", 0, 1)), current, found)
        )
    }

    @Test
    fun aReorderedPlaylistGetsACopy() {
        val current = listOf(CurrentPlaylist(1, "Party", listOf(11, 10), 5))
        assertEquals(
            listOf(PlaylistStep.Add("Party (restored)", 5, listOf(10, 11))),
            planPlaylists(listOf(playlist("Party", 0, 1)), current, found)
        )
    }

    private val curve = listOf(EnergyPoint(0, 40), EnergyPoint(60_000, 80))
    private val savedEvent = BackupEvent(
        "Party", 5, 60_000, 3, 0, curve, BackupPivot(30_000, 0, PivotStyle.HARD_DROP, 1, 500)
    )
    private val event = CurrentEvent(7, 60_000, 3, true, CurrentPivot(30_000, true))

    private fun step(current: CurrentEvent?, playlistFound: Boolean = true, songs: Map<Int, Long> = found) =
        planEvents(listOf(savedEvent), listOfNotNull(current), { playlistFound }, songs).single()

    @Test
    fun anEventIsRecognisedByTheMomentItWasMade() {
        assertEquals(EventStep.Add, step(null))
        assertEquals(EventStep.Keep, step(event))
        assertEquals(EventStep.Keep, step(event.copy(durationMs = 50_000, pivot = null)))
        assertEquals(EventStep.Add, step(event.copy(createdAt = 4)))
    }

    @Test
    fun aSimilarEventDoesNotTakeAnothersSongs() {
        // Two events alike but for the placed song. The user deleted the second one.
        val file = listOf(savedEvent, savedEvent.copy(createdAt = 4, placed = listOf(BackupPlacedSong(1, 5))))
        assertEquals(
            listOf(EventStep.Keep, EventStep.Add), planEvents(file, listOf(event), { true }, found)
        )
    }

    @Test
    fun placedSongsOutsideTheEventStayOut() {
        val file = savedEvent.copy(placed = listOf(BackupPlacedSong(0, 70_000)))
        assertEquals(EventStep.Keep, planEvents(listOf(file), listOf(event), { true }, found).single())
        assertEquals(emptyList<CurrentPlacedSong>(), file.placedSongs(found, 60_000))
    }

    @Test
    fun volumeComesBackOnlyWhenThereIsNoneAndWithinLimits() {
        val file = savedEvent.copy(
            volume = listOf(
                BackupVolumePoint(0, 200f), BackupVolumePoint(1, Float.NaN),
                BackupVolumePoint(2, Float.POSITIVE_INFINITY), BackupVolumePoint(3, -1.5f),
                BackupVolumePoint(70_000, 1f)
            )
        )
        assertEquals(
            listOf(BackupVolumePoint(0, 12f), BackupVolumePoint(3, -1.5f)), file.volumeGraph(60_000)
        )
        fun step(event: CurrentEvent) = planEvents(listOf(file), listOf(event), { true }, found).single()
        assertEquals(EventStep.Complete(7, false, false, volume = true), step(event))
        assertEquals(EventStep.Keep, step(event.copy(hasVolume = true)))
    }

    @Test
    fun eventGetsItsMissingLinksBack() {
        val bare = event.copy(hasPlaylist = false, pivot = event.pivot!!.copy(hasDropTrack = false))
        assertEquals(EventStep.Complete(7, playlist = true, dropTrack = true), step(bare))
        assertEquals(EventStep.Complete(7, playlist = false, dropTrack = true), step(bare, playlistFound = false))
        assertEquals(EventStep.Keep, step(bare, playlistFound = false, songs = emptyMap()))
        // The user moved the Pivot since, so its song is left alone.
        val moved = event.copy(pivot = bare.pivot!!.copy(atOffsetMs = 1))
        assertEquals(EventStep.Keep, step(moved))
    }

    @Test
    fun mergeBringsCorrectedNamesBackButKeepsNewerOnes() {
        val named = saved.copy(customTitle = "Always", customArtist = "Bon Jovi")
        val merged = mergeTrack(track, named, "Pop")
        assertEquals("Always", merged.title)
        assertEquals("Bon Jovi", merged.artist)
        assertEquals("t", merged.fileTitle)
        assertEquals("Newer", mergeTrack(track.copy(customTitle = "Newer"), named, "Pop").title)
    }

    @Test
    fun aChosenMomentBeatsASuggestedOne() {
        val suggested = track.copy(dropOffsetMs = 1)
        val chosen = mergeTrack(suggested, saved.copy(momentByUser = true), "Pop")
        assertEquals(5_000L, chosen.dropOffsetMs)
        assertTrue(chosen.momentByUser)
        assertEquals(1L, mergeTrack(suggested, saved, "Pop").dropOffsetMs)
        val mine = suggested.copy(momentByUser = true)
        assertEquals(1L, mergeTrack(mine, saved.copy(momentByUser = true), "Pop").dropOffsetMs)

        // Removing the moment is a choice too, in the app and in the file.
        val removed = track.copy(dropOffsetMs = null, momentByUser = true)
        assertEquals(removed.dropOffsetMs, mergeTrack(removed, saved, "Pop").dropOffsetMs)
        val none = mergeTrack(suggested, saved.copy(momentMs = null, momentByUser = true), "Pop")
        assertEquals(null to true, none.dropOffsetMs to none.momentByUser)
        // A moment outside the song is a mistake, not a removal.
        val outside = saved.copy(momentMs = track.durationMs + 1, momentByUser = true)
        assertEquals(1L, mergeTrack(suggested, outside, "Pop").dropOffsetMs)
    }

    @Test
    fun missingPlacedSongsComeBackUnlessTheUserChangedThem() {
        val file = listOf(savedEvent.copy(placed = listOf(BackupPlacedSong(0, 100), BackupPlacedSong(1, 900))))
        fun step(vararg placed: CurrentPlacedSong) =
            planEvents(file, listOf(event.copy(placed = placed.toList())), { true }, found).single()
        val first = CurrentPlacedSong(10, 100)
        val second = CurrentPlacedSong(11, 900)
        assertEquals(EventStep.Complete(7, false, false, listOf(second)), step(first))
        assertEquals(EventStep.Keep, step(first, second))
        assertEquals(EventStep.Keep, step(first.copy(atOffsetMs = 200)))
    }

    @Test
    fun halfCharactersAreReplaced() {
        assertEquals("a\uFFFD", "a\uD83C".withoutHalfCharacters())
        assertEquals("\uFFFDb", "\uDF89b".withoutHalfCharacters())
        assertEquals("ы\uD83C\uDF89!", "ы\uD83C\uDF89!".withoutHalfCharacters())
    }
}
