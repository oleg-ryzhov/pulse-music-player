package com.example.pulse_music_player.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.pulse_music_player.data.db.EnergySource
import com.example.pulse_music_player.data.db.Track
import com.example.pulse_music_player.data.graph.SongGraphs
import com.example.pulse_music_player.data.graph.toMeasures
import com.example.pulse_music_player.data.repo.MAX_BPM
import com.example.pulse_music_player.data.repo.MIN_BPM
import com.example.pulse_music_player.data.repo.MomentEdit
import com.example.pulse_music_player.data.repo.TagRepository
import com.example.pulse_music_player.data.repo.TrackEdit
import com.example.pulse_music_player.data.repo.parseBpm
import com.example.pulse_music_player.data.repo.parseTagInput
import com.example.pulse_music_player.engine.graph.averageEnergy
import com.example.pulse_music_player.engine.graph.energyGraph
import com.example.pulse_music_player.engine.graph.suggestMomentMs
import com.example.pulse_music_player.playback.PlayerController
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Bottom sheet to edit a track's energy, big moment, tags, genre and BPM. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TrackSheet(
    track: Track,
    tagRepository: TagRepository,
    songGraphs: SongGraphs,
    playerController: PlayerController,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val knownTags by tagRepository.allTags.collectAsState(initial = emptyList())

    // Null until the track's tags are loaded, so Save cannot wipe them by accident.
    var tags by remember(track.id) { mutableStateOf<List<String>?>(null) }
    var energy by remember(track.id) { mutableStateOf(track.energy) }
    var energySource by remember(track.id) { mutableStateOf(track.energySource) }
    var bpmText by remember(track.id) { mutableStateOf(track.bpm?.toString() ?: "") }
    var genreText by remember(track.id) { mutableStateOf(track.genre ?: "") }
    var tagText by remember(track.id) { mutableStateOf("") }

    val graph by remember(track.id) { songGraphs.graph(track.id) }.collectAsState(initial = null)
    val measuredEnergy = remember(graph) {
        graph?.let { averageEnergy(energyGraph(it.toMeasures())) }
    }
    val suggestedMs = remember(graph) { graph?.let { suggestMomentMs(it.toMeasures()) } }
    // Null while the user changed nothing: the song's own values are shown, also when the
    // analysis finds a moment while the sheet is open, and saving leaves them alone.
    var moment by remember(track.id) { mutableStateOf<MomentEdit?>(null) }
    var momentValid by remember(track.id) { mutableStateOf(true) }

    LaunchedEffect(track.id) {
        tags = tagRepository.tagsFor(track.id).map { it.name }
    }

    fun addTags() {
        val added = parseTagInput(tagText)
        if (added.isNotEmpty()) tags = ((tags ?: emptyList()) + added).distinct().sorted()
        tagText = ""
    }

    val bpm = parseBpm(bpmText)
    val canSave = tags != null && bpm.valid && momentValid

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = track.artist ?: "Unknown artist",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            // Energy
            val current = energy
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = when {
                        current == null && measuredEnergy != null ->
                            "Energy: not set (Pulse measured $measuredEnergy)"
                        current == null -> "Energy: not set (counts as 50)"
                        energySource == EnergySource.USER -> "Energy: $current (set by you)"
                        else -> "Energy: $current (from file)"
                    },
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = {
                        energy = null
                        energySource = EnergySource.FILE
                    },
                    enabled = current != null
                ) { Text("Clear") }
            }
            Slider(
                value = (current ?: measuredEnergy ?: 50).toFloat(),
                onValueChange = {
                    energy = it.roundToInt()
                    energySource = EnergySource.USER
                },
                valueRange = 0f..100f
            )

            val edit = moment
            SongGraphSection(
                track = track,
                graph = graph,
                energy = current.takeIf { energySource == EnergySource.USER },
                momentMs = if (edit != null) edit.ms else track.dropOffsetMs,
                momentByUser = edit?.byUser ?: track.momentByUser,
                suggestedMs = suggestedMs,
                onMoment = { moment = MomentEdit(it, byUser = true) },
                onUseSuggestion = { moment = MomentEdit(suggestedMs, byUser = false) },
                onPlayFrom = { playerController.playFrom(track, it) },
                onValid = { momentValid = it }
            )

            // Tags
            Text("Tags", style = MaterialTheme.typography.titleMedium)
            val chosen = tags ?: emptyList()
            if (tags == null) {
                Text("Loading...", style = MaterialTheme.typography.bodySmall)
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                chosen.forEach { name ->
                    FilterChip(
                        selected = true,
                        onClick = { tags = chosen - name },
                        label = { Text("$name  ✕") }
                    )
                }
                knownTags.filter { it.name !in chosen }.forEach { tag ->
                    FilterChip(
                        selected = false,
                        onClick = { tags = (chosen + tag.name).sorted() },
                        label = { Text(tag.name) }
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = tagText,
                    onValueChange = { tagText = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("New tag (commas separate several)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { addTags() })
                )
                TextButton(onClick = { addTags() }, enabled = tagText.isNotBlank()) {
                    Text("Add")
                }
            }

            // Genre and BPM
            OutlinedTextField(
                value = genreText,
                onValueChange = { genreText = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Genre") },
                singleLine = true
            )
            OutlinedTextField(
                value = bpmText,
                onValueChange = { bpmText = it.filter(Char::isDigit).take(3) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("BPM (optional)") },
                singleLine = true,
                isError = !bpm.valid,
                supportingText = if (bpm.valid) null else {
                    { Text("Enter a number from $MIN_BPM to $MAX_BPM, or leave empty.") }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
            ) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Button(
                    enabled = canSave,
                    onClick = {
                        // A tag still sitting in the field counts as added.
                        val finalTags = (tags ?: emptyList()) + parseTagInput(tagText)
                        scope.launch {
                            tagRepository.save(
                                trackId = track.id,
                                edit = TrackEdit(
                                    energy = energy,
                                    energySource = energySource,
                                    bpm = bpm.value,
                                    // "" means cleared by the user, so a rescan does not
                                    // bring the file's genre back. Null means never set.
                                    genre = genreText.trim().ifEmpty {
                                        if (track.genre == null) null else ""
                                    },
                                    moment = moment
                                ),
                                tagNames = finalTags
                            )
                            onDismiss()
                        }
                    }
                ) { Text("Save") }
            }
        }
    }
}
