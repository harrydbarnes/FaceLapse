package com.facelapse.app.ui.project

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.facelapse.app.domain.Pace
import com.facelapse.app.domain.Piano
import com.facelapse.app.domain.model.Photo
import com.facelapse.app.domain.model.Project
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private enum class Style(val title: String, val pace: Pace, val music: Piano?, val speed: Float, val date: Boolean, val zoom: Float) {
    GROW("Growing Up", Pace.GENTLE, Piano.FIRST, 5f, true, .42f),
    YEARS("Through the Years", Pace.BALLAD, Piano.DUSK, 4f, true, .36f),
    DAILY("Every Day", Pace.STEADY, null, 8f, true, .45f),
    LITTLE("Little Moments", Pace.GENTLE, Piano.STEPS, 3f, false, .35f),
    FLIES("Time Flies", Pace.RUSH, Piano.STEPS, 10f, false, .42f),
    PROGRESS("Progress", Pace.STEADY, null, 5f, false, .5f)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Studio(vm: ProjectViewModel, project: Project, photos: List<Photo>, holds: List<Long>,
           autoplay: Boolean, consumePlay: () -> Unit, grid: () -> Unit, growth: () -> Unit,
           edit: (Photo) -> Unit, audit: () -> Unit, music: () -> Unit, format: () -> Unit,
           audioUri: android.net.Uri?, clearAudio: () -> Unit, add: () -> Unit, group: Photo?, groupCount: Int) {
    if (photos.isEmpty()) {
        Button(vm::resetCut) { Text("Restore all photos") }
        return
    }
    var cursor by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    val index = cursor.coerceIn(photos.indices)
    val photo = photos[index]
    val cut by vm.cut.collectAsStateWithLifecycle()
    var playing by remember { mutableStateOf(false) }
    var original by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf("") }
    val haptic = LocalHapticFeedback.current
    val strip = rememberLazyListState()
    val dragging by strip.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(autoplay) { if (autoplay) { playing = true; consumePlay() } }
    LaunchedEffect(dragging) {
        if (dragging) {
            playing = false
            snapshotFlow { strip.firstVisibleItemIndex to strip.firstVisibleItemScrollOffset }.collect { (first, offset) ->
                val step = strip.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: return@collect
                val next = (first + if (offset > step / 2) 1 else 0).coerceIn(photos.indices)
                if (next != cursor) {
                    cursor = next
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }
        }
    }
    LaunchedEffect(index, dragging) { if (!dragging) strip.scrollToItem(index) }
    var frame by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var loaded by remember { mutableStateOf<String?>(null) }
    var framing by remember(photo.id) { mutableStateOf(vm.framing(photo)) }
    LaunchedEffect(photo, project, framing) {
        loaded = null
        frame = vm.previewFrame(photo, project)
        loaded = photo.id
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val piano by vm.piano.collectAsStateWithLifecycle()
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) playing = false
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(playing, holds, photos, piano, audioUri) {
        if (playing) {
            val score = piano
            var temp: java.io.File? = null
            var player: android.media.MediaPlayer? = null
            try {
                if (!project.exportAsGif && (score != null || audioUri != null)) {
                    try {
                        val audio = android.media.MediaPlayer()
                        player = audio
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            if (score != null) {
                                val file = java.io.File.createTempFile("preview-", ".wav", context.cacheDir)
                                temp = file
                                com.facelapse.app.domain.writeScore(file, holds, score)
                                audio.setDataSource(file.path)
                            } else audio.setDataSource(context, requireNotNull(audioUri))
                            audio.prepare()
                        }
                        audio.seekTo(holds.take(index).sum().toInt())
                        audio.start()
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        player?.release()
                        player = null
                        vm.message.value = "Audio unavailable. Playing silently."
                    }
                }
                val start = android.os.SystemClock.elapsedRealtime()
                var elapsed = 0L
                while (true) {
                    elapsed += holds[cursor.coerceIn(holds.indices)]
                    delay((start + elapsed - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(1))
                    cursor = (cursor + 1) % photos.size
                    if (cursor == 0) {
                        player?.seekTo(0)
                        player?.start()
                    }
                }
            } finally {
                player?.release()
                temp?.delete()
            }
        }
    }
    val tools = listOf("Photos" to Icons.Rounded.PhotoLibrary, "Align" to Icons.Rounded.Face,
        "Style" to Icons.Rounded.AutoAwesome, "Music" to Icons.Rounded.MusicNote, "Format" to Icons.Rounded.AspectRatio)
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        group?.let { TextButton({ playing = false; edit(it) }) { Text("Choose faces · $groupCount group photos") } }
        Box(Modifier.weight(1f).fillMaxWidth().clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainer), contentAlignment = Alignment.Center) {
            if (original) AsyncImage(photo.originalUri, "Original photo", Modifier.fillMaxSize())
            else if (loaded == photo.id && frame == null) Text("Photo unavailable")
            else Crossfade(frame, animationSpec = tween(if (playing && cut.isNotEmpty() && !project.exportAsGif && project.fps <= 10f) 66 else 0),
                label = "Film") { image ->
                image?.let {
                    Image(it.asImageBitmap(), "Frame ${index + 1} of ${photos.size}", Modifier.fillMaxSize())
                }
            }
            if (!playing) FilledTonalIconButton({ original = !original }, Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                Icon(if (original) Icons.Rounded.AutoFixHigh else Icons.Rounded.Compare, if (original) "Show aligned" else "Show original")
            }
            if (!playing && (!photo.isProcessed || original)) {
                FilledTonalButton({ original = false; edit(photo) }, Modifier.align(Alignment.BottomCenter).padding(8.dp)) {
                    Text(if (original) "Original · choose face" else "Centred crop · review")
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            FilledIconButton({ original = false; playing = !playing }) {
                Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pause" else "Play")
            }
            Text(photo.timestamp.format(DateTimeFormatter.ofPattern("d MMM yyyy")), Modifier.weight(1f).padding(start = 8.dp),
                style = MaterialTheme.typography.titleMedium)
            Text("${index + 1}/${photos.size} · ${"%.1f".format(holds.sum() / 1000.0)} s", style = MaterialTheme.typography.labelMedium)
        }
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            LazyRow(state = strip, contentPadding = PaddingValues(horizontal = (maxWidth / 2 - 27.dp).coerceAtLeast(0.dp)),
                flingBehavior = androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior(strip)) {
                itemsIndexed(photos, key = { _, item -> item.id }) { i, item ->
                    var shift by remember { mutableFloatStateOf(0f) }
                    AsyncImage(item.originalUri, "Go to frame ${i + 1}", Modifier.size(54.dp, 66.dp)
                        .graphicsLayer { translationX = shift }.padding(2.dp).clip(RoundedCornerShape(10.dp))
                        .pointerInput(item.id, photos) {
                            detectDragGesturesAfterLongPress(onDragCancel = { shift = 0f }, onDragEnd = {
                                val to = (i + (shift / 54.dp.toPx()).roundToInt()).coerceIn(photos.indices)
                                if (i != to) vm.reorder(photos, i, to)
                                shift = 0f
                                cursor = to
                            }) { change, delta -> playing = false; change.consume(); shift += delta.x }
                        }.clickable { playing = false; cursor = i }, contentScale = ContentScale.Crop)
                }
            }
            Box(Modifier.size(54.dp, 66.dp).border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp)))
        }
        Surface(Modifier.padding(vertical = 8.dp), shape = MaterialTheme.shapes.large, tonalElevation = 4.dp) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly) {
                tools.forEach { (name, icon) ->
                    Column(Modifier.widthIn(min = 62.dp).clickable {
                        playing = false
                        original = false
                        if (name == "Music") music() else sheet = name
                    }.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(icon, null)
                        Text(name, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
    if (sheet.isNotEmpty()) ModalBottomSheet(onDismissRequest = { sheet = "" }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(sheet, style = MaterialTheme.typography.headlineMedium)
            when (sheet) {
                "Photos" -> {
                    Button({ sheet = ""; add() }) { Text("Add photos") }
                    OutlinedButton({ sheet = ""; grid() }) { Text("Review photo grid") }
                    OutlinedButton({ sheet = ""; growth() }) { Text("Growth edit") }
                    if (cut.isNotEmpty()) TextButton({ vm.resetCut(); sheet = "" }) { Text("Restore all photos") }
                    Text("Hold a thumbnail and drag to move it.")
                }
                "Align" -> {
                    Button({ sheet = ""; edit(photo) }) { Text("Choose a face") }
                    OutlinedButton({ sheet = ""; audit() }) { Text("Review all faces") }
                    TextButton({ sheet = ""; vm.processFaces() }) { Text("Run alignment again") }
                    Text("Pinch to zoom and drag to reframe this photo.")
                    var transform by remember(photo.id) { mutableStateOf(framing) }
                    val (w, h) = Project.getDimensionsForAspectRatio(project.aspectRatio)
                    val base by produceState<android.graphics.Bitmap?>(null, photo, project) {
                        value = vm.previewFrame(photo, project, true)
                    }
                    Box(Modifier.widthIn(max = 300.dp).heightIn(max = 300.dp).aspectRatio(w.toFloat() / h)
                        .clip(RoundedCornerShape(14.dp)).pointerInput(photo.id) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                transform = transform.change(zoom, pan.x / size.width, pan.y / size.height)
                            }
                        }) {
                        base?.let { Image(it.asImageBitmap(), "Adjust crop", Modifier.fillMaxSize().graphicsLayer {
                            scaleX = transform.zoom; scaleY = transform.zoom
                            translationX = transform.x * size.width; translationY = transform.y * size.height
                        }) }
                    }
                    Row {
                        Button({ vm.saveFraming(photo, transform); framing = transform; sheet = "" }) { Text("Apply crop") }
                        TextButton({ transform = com.facelapse.app.domain.Framing() }) { Text("Reset") }
                    }
                }
                "Style" -> {
                    Text("Choose a starting point for timing, framing, dates and music.")
                    Style.entries.forEach { style ->
                        Surface(onClick = {
                            clearAudio()
                            vm.setMusic(style.pace, style.music)
                            vm.updateProjectSettings(style.speed, project.exportAsGif, style.date, style.zoom, project.aspectRatio)
                            cursor = 0
                            sheet = ""
                            playing = true
                        }, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
                            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                var sample by remember { mutableIntStateOf(0) }
                                LaunchedEffect(style, photos) {
                                    val times = style.pace.holds(5, style.speed)
                                    while (true) { delay(times[sample]); sample = (sample + 1) % 5 }
                                }
                                AsyncImage(photos[sample * photos.lastIndex / 4].originalUri, null,
                                    Modifier.size(56.dp).clip(MaterialTheme.shapes.medium), contentScale = ContentScale.Crop)
                                Column(Modifier.padding(start = 14.dp)) {
                                    Text(style.title, style = MaterialTheme.typography.titleMedium)
                                    Text("${style.pace.title} · ${if (project.exportAsGif) "Silent GIF" else style.music?.title ?: "Silent"}")
                                }
                            }
                        }
                    }
                }
                "Format" -> {
                    val quality by vm.shortSide.collectAsStateWithLifecycle()
                    if (!project.exportAsGif) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf(720, 1080).forEach { size -> FilterChip(quality == size, { vm.setQuality(size) }, { Text("${size}p") }) }
                    }
                    Button({ sheet = ""; format() }) { Text("Framing, speed and file type") }
                }
            }
        }
    }
}

@Composable
fun Processing(photos: List<Photo>, status: String, cancel: () -> Unit) {
    val numbers = Regex("(\\d+) of (\\d+)").find(status)?.groupValues
    val done = numbers?.get(1)?.toIntOrNull() ?: 0
    val total = numbers?.get(2)?.toIntOrNull() ?: 0
    Dialog(onDismissRequest = {}, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Box(Modifier.height(240.dp), contentAlignment = Alignment.Center) {
                    photos.take(done.takeIf { it in 1..photos.size } ?: photos.size).takeLast(3).forEachIndexed { i, photo ->
                        AsyncImage(photo.originalUri, null, Modifier.rotate((i - 2) * 8f).size(164.dp, 214.dp)
                            .clip(MaterialTheme.shapes.large), contentScale = ContentScale.Crop)
                    }
                }
                Text(status, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(vertical = 24.dp))
                if (total > 0) LinearWavyProgressIndicator(progress = { done.toFloat() / total })
                else LinearWavyProgressIndicator()
                TextButton(cancel, Modifier.padding(top = 24.dp)) { Text("Cancel") }
            }
        }
    }
}
