package com.example.pulse_music_player.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.pulse_music_player.data.db.Track
import com.example.pulse_music_player.ui.icons.PulseIcons
import com.example.pulse_music_player.ui.library.formatDuration
import com.example.pulse_music_player.ui.nowplaying.CoverArt

/** What a song without an artist shows in every list. */
const val UNKNOWN_ARTIST = "Unknown artist"

/** "1 song", "12 songs". */
fun songCount(count: Int): String = if (count == 1) "1 song" else "$count songs"

/**
 * True on a phone held sideways. The bars above and below a list would take nearly the whole
 * height there, so they move to the side or share a row.
 */
@Composable
fun isShortScreen(): Boolean = LocalConfiguration.current.screenHeightDp < 480

/** The name of a screen, with a back arrow on screens inside a tab and its actions at the end. */
@Composable
fun ScreenTitle(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(start = if (onBack == null) 16.dp else 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) { Icon(PulseIcons.Back, contentDescription = "Back") }
        }
        Text(
            text = title,
            style = if (onBack == null) MaterialTheme.typography.headlineMedium
            else MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() }
        )
        actions()
    }
}

/** The Play and Shuffle buttons above a list, with a [note] such as "12 songs" beside them. */
@Composable
fun PlayBar(
    note: String,
    enabled: Boolean,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(start = 16.dp, end = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Button(
            onClick = onPlay,
            enabled = enabled,
            contentPadding = ButtonDefaults.ButtonWithIconContentPadding
        ) { IconLabel(PulseIcons.Play, "Play") }
        FilledTonalButton(
            onClick = onShuffle,
            enabled = enabled,
            contentPadding = ButtonDefaults.ButtonWithIconContentPadding
        ) { IconLabel(PulseIcons.Shuffle, "Shuffle") }
        Text(
            text = note,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        )
        trailing()
    }
}

/** An icon and a word, for the inside of a button. */
@Composable
fun IconLabel(icon: ImageVector, text: String) {
    Icon(
        icon,
        contentDescription = null,
        modifier = Modifier
            .padding(end = 8.dp)
            .size(18.dp)
    )
    Text(text, maxLines = 1)
}

/** One song, looking the same in every list. See the other [SongRow] for the parts. */
@Composable
fun SongRow(
    track: Track,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    current: Boolean = false,
    selected: Boolean? = null,
    enabled: Boolean = true,
    compact: Boolean = false,
    detail: String? = null,
    onLongClick: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {}
) = SongRow(
    title = track.title,
    artist = listOfNotNull(track.artist ?: UNKNOWN_ARTIST, detail).joinToString(" · "),
    coverId = track.mediaStoreId,
    durationMs = track.durationMs,
    onClick = onClick,
    modifier = modifier,
    current = current,
    selected = selected,
    enabled = enabled,
    compact = compact,
    onLongClick = onLongClick,
    trailing = trailing
)

/**
 * One song: its cover, the title large, the artist small below, its length and then
 * [trailing], usually the three-dot menu. The song that plays now is [current]. While songs
 * are being chosen, [selected] puts a tick box before the cover. A [compact] row has no cover.
 */
@Composable
fun SongRow(
    title: String,
    artist: String,
    coverId: Long?,
    durationMs: Long?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    current: Boolean = false,
    selected: Boolean? = null,
    enabled: Boolean = true,
    compact: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {}
) = ItemRow(
    title = title,
    detail = artist,
    onClick = onClick,
    modifier = modifier,
    current = current,
    selected = selected,
    enabled = enabled,
    compact = compact,
    onLongClick = onLongClick,
    leading = { if (!compact) CoverArt(coverId, Modifier.size(48.dp), maxPx = 160) }
) {
    if (durationMs != null) {
        Text(
            text = formatDuration(durationMs),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    trailing()
}

/**
 * A row of any list, such as a song, a folder or a playlist: [leading] picture, large [title],
 * small [detail], and [trailing] things to press. [onClick] works on the whole row.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ItemRow(
    title: String,
    detail: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    current: Boolean = false,
    selected: Boolean? = null,
    enabled: Boolean = true,
    compact: Boolean = false,
    detailLines: Int = 1,
    onLongClick: (() -> Unit)? = null,
    leading: @Composable () -> Unit = {},
    trailing: @Composable RowScope.() -> Unit = {}
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(if (current) colors.surfaceContainerHigh else Color.Transparent)
            .combinedClickable(
                enabled = enabled,
                onClick = onClick,
                onLongClickLabel = if (onLongClick == null) null else "Select",
                onLongClick = onLongClick
            )
            .heightIn(min = if (compact) 48.dp else 64.dp)
            // A menu button brings its own space at the end. While choosing there is none.
            .padding(start = 16.dp, end = if (selected == null) 4.dp else 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // The whole row is the click target, not only the box.
        if (selected != null) Checkbox(checked = selected, onCheckedChange = null, enabled = enabled)
        leading()
        Column(
            Modifier
                .weight(1f)
                .padding(vertical = if (compact) 4.dp else 8.dp)
        ) {
            Text(
                text = title,
                style = if (compact) type.bodyLarge else type.titleMedium,
                color = if (current) colors.primary else colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = detail,
                style = if (compact) type.bodySmall else type.bodyMedium,
                color = colors.onSurfaceVariant,
                maxLines = detailLines,
                overflow = TextOverflow.Ellipsis
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            content = trailing
        )
    }
}

/** An icon in a rounded square, the size of a cover, for rows that are no song. */
@Composable
fun IconTile(icon: ImageVector, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(48.dp)
            .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer
        )
    }
}

/** What a list shows when there is nothing in it, and what to do about that. */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    text: String? = null,
    action: @Composable () -> Unit = {}
) {
    Column(
        // Scrolls, because a large font does not fit on a phone held sideways.
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(56.dp)
        )
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        if (text != null) {
            Text(
                text,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        action()
    }
}
