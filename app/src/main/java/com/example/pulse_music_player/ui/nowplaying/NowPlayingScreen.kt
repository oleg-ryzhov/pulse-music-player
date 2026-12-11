package com.example.pulse_music_player.ui.nowplaying

import android.content.ContentUris
import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.pulse_music_player.playback.PlayerController
import com.example.pulse_music_player.playback.PlayerState
import com.example.pulse_music_player.ui.icons.PulseIcons
import com.example.pulse_music_player.ui.library.formatDuration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Full-screen player: cover art, seek bar, controls and the queue. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(player: PlayerController, state: PlayerState, onClose: () -> Unit) {
    var showQueue by remember { mutableStateOf(false) }
    BackHandler(onBack = onClose)

    // A Surface also stops taps from reaching the screen underneath.
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .safeDrawingPadding()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onClose) {
                    Icon(PulseIcons.Down, contentDescription = "Close")
                }
                IconButton(onClick = { showQueue = true }) {
                    Icon(PulseIcons.Playlists, contentDescription = "Queue")
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                CoverArt(state.mediaStoreId, Modifier.aspectRatio(1f))
            }

            Text(
                text = state.title ?: "Nothing playing",
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 16.dp)
            )
            Text(
                text = state.artist ?: "Unknown artist",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            state.error?.let {
                Text("Playback error: $it", color = MaterialTheme.colorScheme.error)
            }

            SeekBar(player, state)

            Row(
                modifier = Modifier.padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(32.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { player.previous() }, modifier = Modifier.size(56.dp)) {
                    Icon(PulseIcons.Previous, "Previous", Modifier.size(36.dp))
                }
                FilledIconButton(
                    onClick = { player.togglePlayPause() },
                    modifier = Modifier.size(72.dp)
                ) {
                    Icon(
                        imageVector = if (state.isPlaying) PulseIcons.Pause else PulseIcons.Play,
                        contentDescription = if (state.isPlaying) "Pause" else "Play",
                        modifier = Modifier.size(40.dp)
                    )
                }
                IconButton(onClick = { player.next() }, modifier = Modifier.size(56.dp)) {
                    Icon(PulseIcons.Next, "Next", Modifier.size(36.dp))
                }
            }
        }
    }

    if (showQueue) {
        ModalBottomSheet(onDismissRequest = { showQueue = false }) {
            val listState = rememberLazyListState(
                initialFirstVisibleItemIndex = state.queueIndex.coerceAtLeast(0)
            )
            LazyColumn(state = listState, modifier = Modifier.fillMaxWidth()) {
                items(count = state.queue.size) { index ->
                    val item = state.queue[index]
                    val color = if (index == state.queueIndex) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { player.skipTo(index) }
                            .padding(horizontal = 24.dp, vertical = 10.dp)
                    ) {
                        Text(item.title, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = item.artist ?: "Unknown artist",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SeekBar(player: PlayerController, state: PlayerState) {
    var position by remember(state.mediaStoreId) { mutableLongStateOf(player.positionMs()) }
    // Set while the finger is on the slider, so updates do not pull the thumb back.
    var dragged by remember(state.mediaStoreId) { mutableStateOf<Float?>(null) }
    val duration = state.durationMs.coerceAtLeast(0)

    LaunchedEffect(state.mediaStoreId, state.isPlaying) {
        while (true) {
            position = player.positionMs()
            delay(500)
        }
    }

    val shown = dragged?.toLong() ?: position.coerceIn(0, duration)

    Slider(
        value = shown.toFloat(),
        onValueChange = { dragged = it },
        onValueChangeFinished = {
            dragged?.let {
                player.seekTo(it.toLong())
                position = it.toLong()
            }
            dragged = null
        },
        valueRange = 0f..duration.coerceAtLeast(1).toFloat(),
        enabled = duration > 0
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(formatDuration(shown), style = MaterialTheme.typography.bodySmall)
        Text(formatDuration(duration), style = MaterialTheme.typography.bodySmall)
    }
}

/** The picture embedded in the audio file, or a music note when there is none. */
@Composable
fun CoverArt(mediaStoreId: Long?, modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    val art by produceState<ImageBitmap?>(initialValue = null, mediaStoreId) {
        value = null
        value = mediaStoreId?.let { withContext(Dispatchers.IO) { loadArt(context, it) } }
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

private fun loadArt(context: Context, mediaStoreId: Long): ImageBitmap? {
    val retriever = MediaMetadataRetriever()
    return try {
        val uri = ContentUris.withAppendedId(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, mediaStoreId
        )
        retriever.setDataSource(context, uri)
        retriever.embeddedPicture?.let { bytes ->
            // Shrink very large covers so they do not waste memory.
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1024) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
        }
    } catch (e: Exception) {
        null // Missing or unreadable file: show the placeholder.
    } finally {
        retriever.release()
    }
}
