package com.example.pulse_music_player.ui.nowplaying

import android.content.ContentUris
import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.provider.MediaStore
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.pulse_music_player.ui.icons.PulseIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Lists ask for the same covers again and again while scrolling.
private val cache = object : LruCache<String, ImageBitmap>(16 * 1024 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
}
private val withoutArt = java.util.Collections.synchronizedSet(HashSet<Long>())

/** The picture embedded in the audio file, or a music note when there is none. */
@Composable
fun CoverArt(mediaStoreId: Long?, modifier: Modifier = Modifier, maxPx: Int = 1024) {
    val context = LocalContext.current.applicationContext
    val key = "$mediaStoreId:$maxPx"
    val art by produceState<ImageBitmap?>(initialValue = cache.get(key), key) {
        value = cache.get(key)
        if (value == null && mediaStoreId != null && mediaStoreId !in withoutArt) {
            val loaded = withContext(Dispatchers.IO) { loadArt(context, mediaStoreId, maxPx) }
            if (loaded == null) withoutArt.add(mediaStoreId) else cache.put(key, loaded)
            value = loaded
        }
    }
    val shape = RoundedCornerShape(8.dp)
    val image = art

    if (image != null) {
        Image(
            bitmap = image,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.clip(shape)
        )
    } else {
        Box(
            modifier = modifier
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = PulseIcons.Library,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxSize(0.5f)
            )
        }
    }
}

private fun loadArt(context: Context, mediaStoreId: Long, maxPx: Int): ImageBitmap? {
    val retriever = MediaMetadataRetriever()
    return try {
        val uri = ContentUris.withAppendedId(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, mediaStoreId
        )
        retriever.setDataSource(context, uri)
        retriever.embeddedPicture?.let { bytes ->
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxPx) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
        }
    } catch (e: Exception) {
        null // Missing or unreadable file: show the placeholder.
    } finally {
        retriever.release()
    }
}
