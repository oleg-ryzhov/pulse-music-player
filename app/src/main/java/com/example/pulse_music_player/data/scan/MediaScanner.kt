package com.example.pulse_music_player.data.scan

import android.content.ContentResolver
import android.content.ContentUris
import android.os.Build
import android.provider.MediaStore
import com.example.pulse_music_player.data.db.Track

/** How a music file is stored on the phone, and the genre written in it. */
data class FileDetails(
    val fileName: String?,
    /** Such as "Music/Rock/". */
    val folder: String?,
    val sizeBytes: Long?,
    val genre: String?,
    /** Android's id of the storage the file is on. Null before Android 10. */
    val storage: String? = null
)

/** Reads music files from MediaStore. The caller must hold the audio permission. */
class MediaScanner(private val resolver: ContentResolver) {

    fun scan(): List<Track> {
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        // The genre column exists from API 30. Older phones get no genre.
        val hasGenre = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.YEAR)
            add(MediaStore.Audio.Media.DURATION)
            if (hasGenre) add(MediaStore.Audio.Media.GENRE)
        }.toTypedArray()

        // IS_MUSIC leaves out ringtones, alarms and notification sounds.
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"

        // A null cursor means the query failed. Throw, so nothing gets deleted.
        val cursor = resolver.query(collection, projection, selection, null, null)
            ?: error("The phone's media library did not respond")

        return cursor.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val yearCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR)
            val durationCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val genreCol =
                if (hasGenre) c.getColumnIndexOrThrow(MediaStore.Audio.Media.GENRE) else -1

            val tracks = ArrayList<Track>(c.count)
            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                tracks += Track(
                    mediaStoreId = id,
                    uri = ContentUris.withAppendedId(collection, id).toString(),
                    fileTitle = clean(c.getString(titleCol))
                        ?: clean(c.getString(nameCol))
                        ?: "Unknown title",
                    fileArtist = clean(c.getString(artistCol)),
                    album = clean(c.getString(albumCol)),
                    genre = if (genreCol >= 0) clean(c.getString(genreCol)) else null,
                    year = c.getInt(yearCol).takeIf { it > 0 },
                    durationMs = c.getLong(durationCol)
                )
            }
            tracks
        }
    }

    /** MediaStore id to file details, for every audio file the phone knows. */
    fun fileDetails(): Map<Long, FileDetails> {
        // Before API 29 there is no folder column, only the full path.
        val hasFolder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        @Suppress("DEPRECATION")
        val pathColumn =
            if (hasFolder) MediaStore.Audio.Media.RELATIVE_PATH else MediaStore.Audio.Media.DATA
        val hasGenre = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            add(pathColumn)
            add(MediaStore.Audio.Media.SIZE)
            if (hasGenre) add(MediaStore.Audio.Media.GENRE)
            if (hasFolder) add(MediaStore.Audio.Media.VOLUME_NAME)
        }.toTypedArray()
        val cursor = resolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, projection, null, null, null
        ) ?: error("The phone's media library did not respond")

        return cursor.use { c ->
            val storageCol = c.getColumnIndex(MediaStore.MediaColumns.VOLUME_NAME)
            buildMap {
                while (c.moveToNext()) {
                    val path = c.getString(2)
                    put(
                        c.getLong(0),
                        FileDetails(
                            fileName = c.getString(1),
                            folder = if (hasFolder) path else path?.substringBeforeLast('/'),
                            sizeBytes = c.getLong(3).takeIf { it > 0 },
                            genre = if (hasGenre) clean(c.getString(4)) else null,
                            storage = if (storageCol >= 0) c.getString(storageCol) else null
                        )
                    )
                }
            }
        }
    }

    /** MediaStore writes "<unknown>" for missing tags. Treat it and blanks as null. */
    private fun clean(value: String?): String? =
        value?.trim()
            ?.takeIf { it.isNotEmpty() && it != "<unknown>" }
            ?.let(::repairCyrillic)
}
