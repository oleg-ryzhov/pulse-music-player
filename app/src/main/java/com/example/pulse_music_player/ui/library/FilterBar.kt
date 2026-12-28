package com.example.pulse_music_player.ui.library

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.pulse_music_player.ui.icons.PulseIcons

/** One row of chips: the order of the songs, favorites, and the filters. */
@Composable
fun FilterBar(
    sort: LibrarySort,
    onSort: (LibrarySort) -> Unit,
    filter: TrackFilter,
    genres: List<String>,
    tags: List<String>,
    onChange: (TrackFilter) -> Unit
) {
    // A chosen value stays listed even if no track has it any more, so it can be unticked.
    val genreOptions = (genres + filter.genres).distinctBy(::genreKey)
    // Favorites have a chip of their own.
    val tagOptions = (tags + filter.tags).distinct() - FAVORITE_TAG
    val chosenTags = filter.tags - FAVORITE_TAG
    val onlyFavorites = FAVORITE_TAG in filter.tags
    val chosenGenres = filter.genres.mapTo(HashSet(), ::genreKey)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MenuChip(label = "Sort: ${sort.label}", selected = false) { close ->
            LibrarySort.entries.forEach { option ->
                CheckItem(option.label, option == sort) {
                    onSort(option)
                    close()
                }
            }
        }

        FilterChip(
            selected = onlyFavorites,
            onClick = {
                val next =
                    if (onlyFavorites) filter.tags - FAVORITE_TAG else filter.tags + FAVORITE_TAG
                onChange(filter.copy(tags = next, untagged = false))
            },
            label = { Text("Favorites") },
            leadingIcon = {
                Icon(
                    if (onlyFavorites) PulseIcons.Heart else PulseIcons.HeartOutline,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
        )

        MenuChip(
            label = chipLabel("Genre", filter.genres),
            selected = filter.genres.isNotEmpty()
        ) {
            if (genreOptions.isEmpty()) EmptyItem("No genres in the library")
            genreOptions.forEach { genre ->
                val checked = genreKey(genre) in chosenGenres
                CheckItem(genre, checked) {
                    val next = if (checked) {
                        filter.genres.filterNot { genreKey(it) == genreKey(genre) }.toSet()
                    } else {
                        filter.genres + genre
                    }
                    onChange(filter.copy(genres = next))
                }
            }
        }

        MenuChip(
            label = filter.energy?.label ?: "Energy",
            selected = filter.energy != null
        ) { close ->
            EnergyRange.entries.forEach { range ->
                val checked = filter.energy == range
                CheckItem(range.label, checked) {
                    onChange(filter.copy(energy = if (checked) null else range))
                    close()
                }
            }
        }

        MenuChip(
            label = chipLabel("Tag", chosenTags),
            selected = chosenTags.isNotEmpty()
        ) {
            if (tagOptions.isEmpty()) EmptyItem("No tags yet")
            tagOptions.forEach { tag ->
                val checked = tag in filter.tags
                CheckItem(tag, checked) {
                    val next = if (checked) filter.tags - tag else filter.tags + tag
                    // "Tagged with X" and "untagged" cannot both be true.
                    onChange(filter.copy(tags = next, untagged = false))
                }
            }
        }

        FilterChip(
            selected = filter.untagged,
            onClick = {
                onChange(filter.copy(untagged = !filter.untagged, tags = emptySet()))
            },
            label = { Text("Untagged") }
        )

        if (filter.active) {
            TextButton(onClick = { onChange(TrackFilter()) }) { Text("Clear") }
        }
    }
}

private fun chipLabel(name: String, chosen: Set<String>): String = when (chosen.size) {
    0 -> name
    1 -> "$name: ${chosen.first()}"
    else -> "$name: ${chosen.size}"
}

/** A chip that opens a menu. The content gets a function that closes it. */
@Composable
private fun MenuChip(
    label: String,
    selected: Boolean,
    content: @Composable (close: () -> Unit) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = selected,
            onClick = { open = true },
            label = { Text(label) },
            trailingIcon = {
                Icon(PulseIcons.DropDown, contentDescription = null, Modifier.size(18.dp))
            }
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            content { open = false }
        }
    }
}

@Composable
private fun CheckItem(text: String, checked: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text) },
        leadingIcon = {
            if (checked) Icon(PulseIcons.Check, contentDescription = "Chosen")
        },
        onClick = onClick
    )
}

@Composable
private fun EmptyItem(text: String) {
    DropdownMenuItem(text = { Text(text) }, enabled = false, onClick = {})
}
