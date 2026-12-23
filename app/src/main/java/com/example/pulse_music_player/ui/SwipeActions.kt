package com.example.pulse_music_player.ui

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput

/** Swipe a row sideways past a third of its width to act on it. It slides back afterwards. */
fun Modifier.swipeActions(
    key: Any?,
    onRight: (() -> Unit)? = null,
    onLeft: (() -> Unit)? = null
): Modifier = composed {
    val right by rememberUpdatedState(onRight)
    val left by rememberUpdatedState(onLeft)
    var offset by remember(key) { mutableFloatStateOf(0f) }
    pointerInput(key) {
        detectHorizontalDragGestures(
            onDragEnd = {
                val needed = size.width * 0.3f
                if (offset > needed) right?.invoke() else if (offset < -needed) left?.invoke()
                offset = 0f
            },
            onDragCancel = { offset = 0f }
        ) { change, amount ->
            change.consume()
            offset = (offset + amount).coerceIn(
                if (left != null) -size.width.toFloat() else 0f,
                if (right != null) size.width.toFloat() else 0f
            )
        }
    }.graphicsLayer { translationX = offset }
}
