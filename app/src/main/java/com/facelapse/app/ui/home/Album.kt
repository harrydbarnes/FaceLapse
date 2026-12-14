package com.facelapse.app.ui.home

import android.content.Context
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.facelapse.app.domain.Pace
import com.facelapse.app.domain.model.Project
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay

@Composable
fun Welcome(choose: () -> Unit, skip: () -> Unit) {
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(28.dp),
        verticalArrangement = Arrangement.Center) {
        Box(Modifier.fillMaxWidth().height(210.dp), contentAlignment = Alignment.Center) {
            val colours = MaterialTheme.colorScheme
            listOf(colours.secondaryContainer, colours.primaryContainer, colours.primary).forEachIndexed { i, colour ->
                Box(Modifier.offset(x = ((i - 1) * 46).dp).rotate((i - 1) * 13f)
                    .size(124.dp, 156.dp).background(colour, MaterialTheme.shapes.large),
                    contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Face, null, Modifier.size((60 + i * 10).dp), tint = colours.contentColorFor(colour))
                }
            }
        }
        Text("Watch them grow", style = MaterialTheme.typography.displaySmall)
        Spacer(Modifier.height(16.dp))
        Text("Choose photos of one person. FaceLapse lines up their face and turns the moments into a film.")
        Spacer(Modifier.height(12.dp))
        Text("You can also share from Google Photos. Copies and face detection stay on this device.",
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(28.dp))
        Button(choose, Modifier.fillMaxWidth().heightIn(min = 58.dp)) { Text("Choose photos") }
        TextButton(skip, Modifier.fillMaxWidth()) { Text("Skip") }
    }
}

@Composable
fun Album(project: Project, vm: HomeViewModel, open: () -> Unit, play: () -> Unit, remove: () -> Unit) {
    val all by remember(project.id) { vm.photos(project.id) }.collectAsStateWithLifecycle(emptyList())
    val prefs = LocalContext.current.getSharedPreferences("growth", Context.MODE_PRIVATE)
    val cut = prefs.getString(project.id, null)
    val photos = remember(all, cut) {
        val byId = all.associateBy { it.id }
        cut?.split(',')?.mapNotNull { byId[it] }?.ifEmpty { all } ?: all
    }
    val pacing = Pace.entries.firstOrNull { it.name == prefs.getString("pace-${project.id}", null) } ?: Pace.STEADY
    val duration = remember(photos.size, pacing, project.fps, project.exportAsGif) {
        pacing.holds(photos.size, project.fps, project.exportAsGif).sum() / 1000.0
    }
    Card(onClick = open, shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        if (photos.isNotEmpty()) {
            var latest by remember { mutableStateOf(false) }
            LaunchedEffect(photos.size) {
                while (photos.size > 1) { delay(4800); latest = !latest }
            }
            Box(Modifier.fillMaxWidth().aspectRatio(1.65f)) {
                Crossfade(if (latest) photos.last() else photos.first(), animationSpec = tween(850), label = "Then and now") {
                    AsyncImage(it.originalUri, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
                FilledIconButton(play, Modifier.align(Alignment.BottomEnd).padding(14.dp).size(56.dp)) {
                    Icon(Icons.Rounded.PlayArrow, "Play ${project.name}")
                }
                Row(Modifier.align(Alignment.BottomStart).padding(16.dp), horizontalArrangement = Arrangement.spacedBy((-10).dp)) {
                    photos.distinctBy { it.id }.let { frames ->
                        listOf(0, frames.size / 2, frames.lastIndex).distinct().forEach { index ->
                            val shape = RoundedCornerShape(14.dp)
                            AsyncImage(frames[index].originalUri, null, Modifier.size(44.dp).clip(shape)
                                .border(2.dp, MaterialTheme.colorScheme.surface, shape), contentScale = ContentScale.Crop)
                        }
                    }
                }
            }
        }
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(project.name, style = MaterialTheme.typography.headlineSmall)
                if (photos.isNotEmpty()) {
                    val date = DateTimeFormatter.ofPattern("MMM yyyy")
                    Text(listOf(photos.minOf { it.timestamp }, photos.maxOf { it.timestamp }).map { it.format(date) }
                        .distinct().joinToString(" – "), style = MaterialTheme.typography.bodyMedium)
                    Text("${photos.size} photos · ${"%.1f".format(duration)} s", color = MaterialTheme.colorScheme.primary)
                } else Text("Add your first photo")
            }
            IconButton(remove) { Icon(Icons.Rounded.MoreHoriz, "Delete ${project.name}") }
        }
    }
}
