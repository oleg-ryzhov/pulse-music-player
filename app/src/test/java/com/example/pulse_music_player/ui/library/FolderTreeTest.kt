package com.example.pulse_music_player.ui.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderTreeTest {
    private fun file(folder: String, name: String) = FiledSong(folder, name, name)

    private val files = listOf(
        file("Internal storage/Music", "b.mp3"),
        file("Internal storage/Music/Rock/Live", "deep.mp3"),
        file("Internal storage/Music/Rock", "10 ten.mp3"),
        file("Internal storage/Music/Rock", "2 two.mp3"),
        file("Internal storage/Music/Rocky", "other.mp3"),
        file("Internal storage/Download", "a.mp3")
    )

    @Test
    fun startsInTheOnlyStorage() {
        assertEquals("Internal storage", topFolder(files))
        val top = folderContent(files, "Internal storage")
        assertEquals(listOf("Download", "Music"), top.folders.map { it.name })
        assertEquals(listOf(1, 5), top.folders.map { it.songs.size })
        assertTrue(top.songs.isEmpty())
    }

    @Test
    fun showsNestedFoldersBeforeSongs() {
        val music = folderContent(files, "Internal storage/Music")
        assertEquals(
            listOf("Internal storage/Music/Rock", "Internal storage/Music/Rocky"),
            music.folders.map { it.path }
        )
        assertEquals(listOf("b.mp3"), music.songs)
        val rock = folderContent(files, "Internal storage/Music/Rock")
        assertEquals(listOf("Live"), rock.folders.map { it.name })
        assertEquals(listOf("2 two.mp3", "10 ten.mp3"), rock.songs)
        assertEquals(listOf("deep.mp3", "2 two.mp3", "10 ten.mp3"), rock.all)
    }

    @Test
    fun listsTheStoragesWhenThereAreSeveral() {
        val two = files + file("SD card", "loose.mp3")
        assertEquals("", topFolder(two))
        assertEquals(
            listOf("Internal storage", "SD card"),
            folderContent(two, "").folders.map { it.name }
        )
        assertEquals(listOf("loose.mp3"), folderContent(two, "SD card").songs)
    }

    @Test
    fun goesUpWhenTheOpenFolderIsGone() {
        assertEquals("Internal storage/Music", existingFolder(files, "Internal storage/Music/Jazz/Old"))
        assertEquals("Internal storage", existingFolder(files, "Internal storage/Podcasts"))
        assertEquals("Internal storage", existingFolder(files, ""))
        assertEquals("", existingFolder(emptyList<FiledSong<String>>(), "SD card/Music"))
    }

    @Test
    fun namesTheStorages() {
        assertEquals(
            listOf("Internal storage/Music/Rock", "SD card/Music", "Internal storage"),
            folderPaths(
                listOf("external_primary" to "Music/Rock/", "1a2b-3c4d" to "Music/", "external_primary" to "/")
            )
        )
        // Android 8 and 9 give the full path and no storage.
        assertEquals(
            listOf("Internal storage/Music", "SD card/Songs", "Internal storage"),
            folderPaths(
                listOf(
                    null to "/storage/emulated/0/Music", null to "/storage/1A2B-3C4D/Songs",
                    null to "/storage/emulated/0"
                )
            )
        )
        assertEquals(
            listOf("SD card a/M", "SD card b/M"),
            folderPaths(listOf("a" to "M/", "b" to "M/"))
        )
    }

    @Test
    fun sortsLikeAFileManager() {
        val names = listOf("Track 10", "track 2", "Track 002b", "Track", "99999999999999999999999", "5")
        assertEquals(
            listOf("5", "99999999999999999999999", "Track", "track 2", "Track 002b", "Track 10"),
            names.sortedWith(NaturalOrder)
        )
    }
}
