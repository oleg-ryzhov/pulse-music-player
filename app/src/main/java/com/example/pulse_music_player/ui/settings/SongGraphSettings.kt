package com.example.pulse_music_player.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.pulse_music_player.data.graph.GraphProgress
import com.example.pulse_music_player.data.graph.SongGraphs

/** How far the measuring of the songs is, and a way to push it on. */
@Composable
internal fun SongGraphsSection(songGraphs: SongGraphs) {
    val progress by remember { songGraphs.progress }.collectAsState(initial = null)

    Section("Song energy graphs") {
        val current = progress
        if (current == null) {
            ListItem(headlineContent = { Text("Checking…") }, colors = rowColors())
        } else {
            ProgressRow(current, songGraphs::startNow)
        }
    }
}

/** Shows how many songs are measured. Tapping it starts or continues the work. */
@Composable
private fun ProgressRow(progress: GraphProgress, onStart: () -> Unit) {
    val (title, detail) = graphProgressText(progress)
    ListItem(
        modifier = if (canStartGraphs(progress)) {
            Modifier.clickable(onClick = onStart)
        } else {
            Modifier
        },
        headlineContent = { Text(title) },
        supportingContent = {
            Column {
                Text(detail)
                if (progress.working && progress.measured < progress.songs) {
                    LinearProgressIndicator(
                        progress = { progress.measured.toFloat() / progress.songs },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                    )
                }
            }
        },
        colors = rowColors()
    )
}
