package com.facelapse.app.ui.project

import android.media.MediaPlayer
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.facelapse.app.domain.*
import java.io.File
import kotlinx.coroutines.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoundtrackDialog(
    count: Int, fps: Float, gif: Boolean, pace: Pace, piano: Piano?, hasAudio: Boolean,
    onChange: (Pace, Piano?) -> Unit, onDismiss: () -> Unit,
    onSelectBuiltIn: (String) -> Unit, onSelectCustom: () -> Unit
) {
    val holds = remember(count, fps, pace, gif) { pace.holds(count, fps, gif) }
    val context = LocalContext.current
    var listen by remember(holds, piano) { mutableStateOf(false) }
    var error by remember(holds, piano) { mutableStateOf(false) }
    if (listen && piano != null) {
        LaunchedEffect(holds, piano) {
            val player = MediaPlayer()
            var temp: File? = null
            try {
                val path = withContext(Dispatchers.IO) {
                    val file = File.createTempFile("listen", ".wav", context.cacheDir)
                    temp = file
                    writeScore(file, holds, piano)
                    file.path
                }
                val done = CompletableDeferred<Unit>()
                player.setOnCompletionListener { done.complete(Unit) }
                player.setOnErrorListener { _, _, _ -> error = true; done.complete(Unit); true }
                player.setOnPreparedListener { it.start() }
                player.setDataSource(path)
                player.prepareAsync()
                done.await()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = true
            } finally {
                player.release()
                temp?.delete()
                listen = false
            }
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
            Column(Modifier.fillMaxWidth().padding(20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Pace and music", style = MaterialTheme.typography.headlineMedium)
                Text("$count photos · ${"%.1f".format(holds.sum() / 1000.0)} seconds")
                val colour = MaterialTheme.colorScheme.primary
                Canvas(Modifier.fillMaxWidth().height(42.dp)) {
                    if (holds.isNotEmpty()) {
                        val minimum = holds.min()
                        repeat(48) { i ->
                            val x = (i + .5f) * size.width / 48
                            val ratio = minimum.toFloat() / holds[i * holds.size / 48]
                            drawLine(colour, Offset(x, size.height), Offset(x, size.height * (1 - ratio)), size.width / 80)
                        }
                    }
                }
                Text("Taller bars mean faster changes. Set peak speed in Options.", style = MaterialTheme.typography.bodySmall)
                Pace.values().toList().chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { choice ->
                            FilterChip(pace == choice, { onChange(choice, piano) }, { Text(choice.title) })
                        }
                    }
                }
                HorizontalDivider()
                if (gif) Text("GIFs are silent. Choose MP4 in Options to add music.")
                else {
                    Text("Piano · synced to your photos", style = MaterialTheme.typography.titleMedium)
                    Piano.values().forEach { piece ->
                        Surface(onClick = { onChange(pace, piece) }, shape = MaterialTheme.shapes.medium,
                            color = if (piano == piece) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant) {
                            Column(Modifier.fillMaxWidth().padding(10.dp)) {
                                Text(piece.title, style = MaterialTheme.typography.titleSmall)
                                Text(piece.description, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    if (piano != null) {
                        OutlinedButton({ error = false; listen = !listen }, enabled = count > 0) {
                            Text(if (listen) "Stop" else "Listen to ${piano.title}")
                        }
                        if (error) Text("Could not play the score.", color = MaterialTheme.colorScheme.error)
                    }
                    Text("Other audio · original timing", style = MaterialTheme.typography.titleSmall)
                    listOf("ambient", "energetic", "calm").forEach { name ->
                        TextButton({ onSelectBuiltIn(name) }) { Text(name.replaceFirstChar { it.uppercase() }) }
                    }
                    TextButton(onSelectCustom) { Text("Choose audio file") }
                    if (hasAudio || piano != null) TextButton({ onSelectBuiltIn("none") }) { Text("Remove music") }
                }
                Button(onDismiss) { Text("Done") }
            }
        }
}
