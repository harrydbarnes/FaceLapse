package com.facelapse.app.ui.project

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import android.os.Build
import android.net.Uri
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.request.ImageRequest
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.facelapse.app.R
import com.facelapse.app.domain.FaceDetectionResult
import com.facelapse.app.domain.model.Photo
import com.facelapse.app.domain.model.Project
import com.facelapse.app.domain.DetectedFace as Face
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.min
import java.text.DecimalFormat

@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
fun ProjectDetailScreen(
    viewModel: ProjectViewModel,
    onBackClick: () -> Unit,
    onNavigateToFaceAudit: (String) -> Unit = {},
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
) {
    val project by viewModel.project.collectAsStateWithLifecycle(initialValue = null)
    val all by viewModel.photos.collectAsStateWithLifecycle(initialValue = emptyList())
    val cut by viewModel.cut.collectAsStateWithLifecycle()
    val photos = remember(all, cut) { viewModel.sequence(all, cut) }
    var growth by remember { mutableStateOf(false) }
    if (growth) GrowthDialog(all, { growth = false }) { period, guide ->
        growth = false
        viewModel.curate(period, guide)
    }
    val isProcessing by viewModel.isProcessing.collectAsStateWithLifecycle()
    val isGenerating by viewModel.isGenerating.collectAsStateWithLifecycle()
    val selectedPhotoIds by viewModel.selectedPhotoIds.collectAsStateWithLifecycle()
    val exportResult by viewModel.exportResult.collectAsStateWithLifecycle()

    var reviewing by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(message) {
        message?.let { snackbar.showSnackbar(it); viewModel.message.value = null }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.addPhotos(uris)
    }

    var audioUri by remember { mutableStateOf<Uri?>(null) }
    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            audioUri = uri
        }
    }

    var showMenu by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showAudioPickerDialog by remember { mutableStateOf(false) }

    // State for Face Selection Dialog
    var selectedPhotoForEditing by remember { mutableStateOf<Photo?>(null) }

    // Logic for Floating Button: Show "Detect" if photos exist but none are processed


    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            if (selectedPhotoIds.isNotEmpty()) {
                TopAppBar(
                    title = { Text("${selectedPhotoIds.size} Selected") },
                    navigationIcon = {
                        IconButton(onClick = { viewModel.clearSelection() }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear Selection")
                        }
                    },
                    actions = {
                        IconButton(onClick = { viewModel.deleteSelected() }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete Selected")
                        }
                    }
                )
            } else {
                val currentProject = project
                val titleModifier = if (sharedTransitionScope != null && animatedVisibilityScope != null && currentProject != null) {
                    with(sharedTransitionScope) {
                         Modifier.sharedElement(
                             sharedContentState = rememberSharedContentState(key = "project-title-${currentProject.id}"),
                             animatedVisibilityScope = animatedVisibilityScope
                         )
                    }
                } else Modifier

                TopAppBar(
                    title = {
                        Text(
                            text = project?.name ?: "Project",
                            modifier = Modifier
                                .clickable { showRenameDialog = true }
                                .then(titleModifier)
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onBackClick) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        // Standard Top Bar Actions
                        ActionTooltip(tooltip = stringResource(R.string.action_align_faces)) {
                            IconButton(
                                onClick = { viewModel.processFaces() },
                                enabled = !isProcessing && photos.isNotEmpty()
                            ) {
                                Icon(
                                    Icons.Default.Face,
                                    contentDescription = stringResource(R.string.action_align_faces)
                                )
                            }
                        }
                        // Face Audit
                        ActionTooltip(tooltip = stringResource(R.string.action_view_detected_faces)) {
                            IconButton(
                                onClick = { project?.id?.let { onNavigateToFaceAudit(it) } },
                                enabled = !isProcessing && photos.isNotEmpty()
                            ) {
                                Icon(
                                    Icons.Default.AccountBox,
                                    contentDescription = stringResource(R.string.action_view_detected_faces)
                                )
                            }
                        }
                        ActionTooltip(tooltip = "Add Background Audio") {
                            IconButton(
                                onClick = { showAudioPickerDialog = true },
                                enabled = !isGenerating && !isProcessing && photos.isNotEmpty()
                            ) {
                                Icon(
                                    imageVector = if (audioUri != null) Icons.Default.CheckCircle else Icons.AutoMirrored.Filled.VolumeUp,
                                    contentDescription = "Add Background Audio",
                                    tint = if (audioUri != null) MaterialTheme.colorScheme.primary else LocalContentColor.current
                                )
                            }
                        }
                        ActionTooltip(tooltip = stringResource(R.string.action_project_settings)) {
                            IconButton(
                                onClick = { showSettingsDialog = true },
                                enabled = !isGenerating && !isProcessing && photos.isNotEmpty()
                            ) {
                                Icon(
                                    Icons.Default.Settings,
                                    contentDescription = stringResource(R.string.action_project_settings)
                                )
                            }
                        }
                        ActionTooltip(tooltip = stringResource(R.string.action_share_project)) {
                            IconButton(
                                onClick = { viewModel.exportVideo(context, audioUri) },
                                enabled = !isGenerating && !isProcessing && photos.isNotEmpty()
                            ) {
                                Icon(
                                    Icons.Default.Share,
                                    contentDescription = stringResource(R.string.action_share_project)
                                )
                            }
                        }
                    }
                )
            }
        },
        bottomBar = {
            if (all.isNotEmpty()) Surface(tonalElevation = 3.dp) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp)) {
                    val ready = !isGenerating && !isProcessing
                    val groups = remember(all) { all.filter { it.needsChoice == true } }
                    if (groups.isNotEmpty()) {
                        TextButton({ selectedPhotoForEditing = groups.first() }, enabled = ready) {
                            Text("Choose faces · ${groups.size} group photos")
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val seconds = photos.size / (project?.fps ?: 1f)
                        Text("${photos.size} of ${all.size} · ${"%.1f".format(seconds)} s",
                            Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                        if (cut.isNotEmpty()) TextButton({ viewModel.resetCut() }) { Text("Clear edit") }
                        TextButton({ growth = true }, enabled = ready) { Text("Growth edit") }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Button({ reviewing = true }, enabled = ready && photos.isNotEmpty()) { Text("Preview") }
                        TextButton({ showSettingsDialog = true }, enabled = ready && photos.isNotEmpty()) { Text("Options") }
                        IconButton({
                            photoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }, enabled = ready) { Icon(Icons.Default.Add, "Add photos") }
                    }
                }
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding)) {
            if (all.isEmpty()) {
                EmptyPhotosState(modifier = Modifier.fillMaxSize())
                Button({
                    photoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }, modifier = Modifier.align(Alignment.BottomCenter).padding(24.dp)) { Text("Choose photos") }
            } else {
                LazyVerticalStaggeredGrid(
                    columns = StaggeredGridCells.Adaptive(minSize = 120.dp),
                    contentPadding = PaddingValues(4.dp),
                    verticalItemSpacing = 4.dp,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    itemsIndexed(photos, key = { _, photo -> photo.id }) { index, photo ->
                        val isSelected = selectedPhotoIds.contains(photo.id)
                        PhotoItem(
                            photo = photo,
                            isFirst = cut.isNotEmpty() || index == 0,
                            isLast = cut.isNotEmpty() || index == photos.lastIndex,
                            isSelected = isSelected,
                            inSelectionMode = selectedPhotoIds.isNotEmpty(),
                            onMoveUp = { viewModel.movePhoto(photo, true) },
                            onMoveDown = { viewModel.movePhoto(photo, false) },
                            onDelete = { if (cut.isEmpty()) viewModel.deletePhoto(photo) else viewModel.omit(photo.id) },
                            editingCut = cut.isNotEmpty(),
                            onToggleSelection = { if (cut.isEmpty()) viewModel.toggleSelection(photo.id) },
                            onClick = { selectedPhotoForEditing = photo }
                        )
                    }
                }
            }

            if (isProcessing || isGenerating) {
                AlertDialog(onDismissRequest = {}, title = { Text(if (isGenerating) "Creating timelapse" else "Preparing photos") },
                    text = { Column { CircularProgressIndicator(); Text(progress ?: "Aligning faces") } },
                    confirmButton = { TextButton(onClick = viewModel::cancelWork) { Text("Cancel") } })
            }
        }
    }

    if (reviewing && photos.isNotEmpty()) project?.let { current ->
        var index by remember { mutableIntStateOf(0) }
        var playing by remember { mutableStateOf(false) }
        val photo = photos[index.coerceIn(0, photos.lastIndex)]
        var frame by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
        var readyId by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(photo, current) {
            readyId = null
            frame = viewModel.previewFrame(photo, current)
            readyId = photo.id
        }
        LaunchedEffect(playing, photo, readyId) {
            if (playing && readyId == photo.id) {
                kotlinx.coroutines.delay((1000f / current.fps).toLong())
                index = (index + 1) % photos.size
            }
        }
        AlertDialog(onDismissRequest = { reviewing = false }, title = { Text("Frame ${index + 1} of ${photos.size}") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    if (readyId == photo.id && frame == null) Text("Photo unavailable")
                    androidx.compose.animation.Crossfade(
                        targetState = frame,
                        animationSpec = androidx.compose.animation.core.tween(
                            if (playing && cut.isNotEmpty() && !current.exportAsGif && current.fps <= 10f) 66 else 0),
                        label = "Portrait transition"
                    ) { bitmap ->
                        bitmap?.let { Image(it.asImageBitmap(), "Aligned frame", modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp)) }
                    }
                    Text(photo.timestamp.format(java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy")))
                    if (photos.size > 1) Slider(value = index.coerceIn(0, photos.lastIndex).toFloat(),
                        onValueChange = { playing = false; index = it.toInt() }, valueRange = 0f..photos.lastIndex.toFloat())
                    if (!photo.isProcessed) Text("Review this frame. A centred crop is used until a face is selected.")
                    Row {
                        TextButton(onClick = { playing = false; index-- }, enabled = index > 0) { Text("Back") }
                        TextButton(onClick = { playing = !playing }) { Text(if (playing) "Pause" else "Play") }
                        TextButton(onClick = { playing = false; index++ }, enabled = index < photos.lastIndex) { Text("Next") }
                    }
                    TextButton(onClick = { reviewing = false; selectedPhotoForEditing = photo }) { Text("Correct face") }
                    val quality by viewModel.shortSide.collectAsStateWithLifecycle()
                    TextButton(onClick = { viewModel.setQuality(if (quality == 1080) 720 else 1080) }) { Text("MP4 quality: ${quality}p") }
                }
            },
            confirmButton = { Button(onClick = { reviewing = false; viewModel.exportVideo(context, audioUri) }) { Text("Export") } },
            dismissButton = { TextButton(onClick = { reviewing = false }) { Text("Close") } })
    }

    // FACE SELECTION DIALOG
    if (selectedPhotoForEditing != null) {
        FaceSelectionDialog(
            photo = selectedPhotoForEditing!!,
            viewModel = viewModel,
            onDismiss = { selectedPhotoForEditing = null }
        )
    }

    if (showSettingsDialog) {
        project?.let { p ->
            ProjectSettingsDialog(
                project = p,
                onDismiss = { showSettingsDialog = false },
                onSave = { fps, isGif, isOverlay, faceScale, aspectRatio ->
                    viewModel.updateProjectSettings(fps, isGif, isOverlay, faceScale, aspectRatio)
                },
                onExport = { fps, isGif, isOverlay, faceScale, aspectRatio ->
                    viewModel.saveAndExport(context, fps, isGif, isOverlay, faceScale, aspectRatio, audioUri)
                }
            )
        }
    }

    if (showRenameDialog) {
        project?.let { p ->
            RenameProjectDialog(
                currentName = p.name,
                onDismiss = { showRenameDialog = false },
                onConfirm = { newName ->
                    viewModel.renameProject(newName)
                }
            )
        }
    }

    if (showAudioPickerDialog) {
        AudioPickerDialog(
            onDismiss = { showAudioPickerDialog = false },
            onSelectBuiltIn = { name ->
                showAudioPickerDialog = false
                if (name == "none") {
                    audioUri = null
                } else {
                    val resId = when (name) {
                        "ambient" -> R.raw.ambient
                        "energetic" -> R.raw.energetic
                        "calm" -> R.raw.calm
                        else -> 0
                    }
                    if (resId != 0) {
                        audioUri = Uri.parse("android.resource://${context.packageName}/$resId")
                    }
                }
            },
            onSelectCustom = {
                showAudioPickerDialog = false
                audioPickerLauncher.launch("audio/*")
            }
        )
    }

    // Preview Dialog
    exportResult?.let { result ->
        PreviewDialog(
            result = result,
            onDismiss = { viewModel.clearExportResult() },
            onShare = {
                viewModel.shareFile(context, result.uri, result.mimeType)
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActionTooltip(
    tooltip: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = {
            PlainTooltip {
                Text(tooltip)
            }
        },
        state = rememberTooltipState(),
        modifier = modifier
    ) {
        content()
    }
}

@Composable
fun ProjectSettingsDialog(
    project: Project,
    onDismiss: () -> Unit,
    onSave: (Float, Boolean, Boolean, Float, String) -> Unit,
    onExport: (Float, Boolean, Boolean, Float, String) -> Unit
) {
    var fps: Float by remember { mutableStateOf(project.fps) }
    var exportAsGif: Boolean by remember { mutableStateOf(project.exportAsGif) }
    var isDateOverlayEnabled: Boolean by remember { mutableStateOf(project.isDateOverlayEnabled) }
    var faceScale: Float by remember { mutableStateOf(project.faceScale) }
    var aspectRatio: String by remember { mutableStateOf(project.aspectRatio) }
    val decimalFormat = remember { DecimalFormat("#.##") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Project Settings") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                // Animation Speed
                Column {
                    Text("Animation Speed: ${decimalFormat.format(fps)} FPS")
                    Slider(
                        value = fps,
                        onValueChange = { fps = it },
                        valueRange = 0.25f..10f,
                        steps = 38
                    )
                }

                // Face Zoom
                Column {
                    Text("Face Zoom: ${(faceScale * 100).toInt()}%")
                    Slider(
                        value = faceScale,
                        onValueChange = { faceScale = it },
                        valueRange = Project.MIN_FACE_SCALE..Project.MAX_FACE_SCALE
                    )
                }

                // Aspect Ratio
                Column {
                    Text("Aspect Ratio")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Project.SUPPORTED_ASPECT_RATIOS.forEach { ratio ->
                            FilterChip(
                                selected = (aspectRatio == ratio),
                                onClick = { aspectRatio = ratio },
                                label = { Text(ratio) }
                            )
                        }
                    }
                }

                // Export Format
                Column {
                    Text("Export Format")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .padding(end = 8.dp, top = 4.dp, bottom = 4.dp)
                                .clip(MaterialTheme.shapes.small)
                                .selectable(
                                    selected = !exportAsGif,
                                    onClick = { exportAsGif = false },
                                    role = Role.RadioButton
                                )
                        ) {
                            RadioButton(
                                selected = !exportAsGif,
                                onClick = null
                            )
                            Text("Video (MP4)")
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .padding(end = 8.dp, top = 4.dp, bottom = 4.dp)
                                .clip(MaterialTheme.shapes.small)
                                .selectable(
                                    selected = exportAsGif,
                                    onClick = { exportAsGif = true },
                                    role = Role.RadioButton
                                )
                        ) {
                            RadioButton(
                                selected = exportAsGif,
                                onClick = null
                            )
                            Text("GIF")
                        }
                    }
                }

                // Date Overlay
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.small)
                        .toggleable(
                            value = isDateOverlayEnabled,
                            onValueChange = { isDateOverlayEnabled = it },
                            role = Role.Switch
                        )
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Date Overlay", modifier = Modifier.padding(start = 8.dp))
                    Switch(
                        checked = isDateOverlayEnabled,
                        onCheckedChange = null,
                        modifier = Modifier.padding(end = 8.dp)
                    )
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onDismiss) {
                    Text("Cancel")
                }
                Button(onClick = {
                    onSave(fps, exportAsGif, isDateOverlayEnabled, faceScale, aspectRatio)
                    onDismiss()
                }) {
                    Text("Save")
                }
                Button(onClick = {
                    onExport(fps, exportAsGif, isDateOverlayEnabled, faceScale, aspectRatio)
                    onDismiss()
                }) {
                    Text("Share")
                }
            }
        },
        dismissButton = null
    )
}

@Composable
fun RenameProjectDialog(
    currentName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember { mutableStateOf(currentName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename Project") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Project Name") },
                singleLine = true
            )
        },
        confirmButton = {
            Button(onClick = {
                onConfirm(text)
                onDismiss()
            }) { Text("Rename") }
        },
        dismissButton = {
            Button(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun AudioPickerDialog(
    onDismiss: () -> Unit,
    onSelectBuiltIn: (String) -> Unit,
    onSelectCustom: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select Background Audio") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { onSelectBuiltIn("ambient") }) {
                    Text("Ambient")
                }
                TextButton(onClick = { onSelectBuiltIn("energetic") }) {
                    Text("Energetic")
                }
                TextButton(onClick = { onSelectBuiltIn("calm") }) {
                    Text("Calm")
                }
                HorizontalDivider()
                TextButton(onClick = onSelectCustom) {
                    Text("Custom File...")
                }
                TextButton(onClick = { onSelectBuiltIn("none") }) {
                    Text("None (Remove Audio)", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
fun PreviewDialog(
    result: ExportResult,
    onDismiss: () -> Unit,
    onShare: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(result.mimeType)) { destination ->
        if (destination != null) scope.launch {
            val saved = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    requireNotNull(context.contentResolver.openOutputStream(destination)).use { out ->
                        result.file.inputStream().use { it.copyTo(out) }
                    }
                }.isSuccess
            }
            android.widget.Toast.makeText(context, if (saved) "Saved" else "Could not save the file", android.widget.Toast.LENGTH_LONG).show()
        }
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxSize()
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(Color.Black),
                    contentAlignment = Alignment.Center
                ) {
                    if (result.mimeType.startsWith("video/")) {
                        val context = LocalContext.current
                        val exoPlayer = remember {
                            ExoPlayer.Builder(context).build().apply {
                                setMediaItem(MediaItem.fromUri(result.uri))
                                repeatMode = Player.REPEAT_MODE_ONE
                                playWhenReady = true
                                prepare()
                            }
                        }

                        DisposableEffect(Unit) {
                            onDispose {
                                exoPlayer.release()
                            }
                        }

                        AndroidView(
                            factory = {
                                PlayerView(context).apply {
                                    player = exoPlayer
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        // GIF
                         Image(
                            painter = rememberAsyncImagePainter(
                                ImageRequest.Builder(LocalContext.current)
                                    .data(result.uri)
                                    .decoderFactory(
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                                            ImageDecoderDecoder.Factory()
                                        } else {
                                            GifDecoder.Factory()
                                        }
                                    )
                                    .build()
                            ),
                            contentDescription = "Preview",
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                         colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondary
                        )
                    ) {
                        Text("Close")
                    }
                    Button(onClick = { save.launch("FaceLapse.${result.file.extension}") }) { Text("Save") }
                    Button(
                        onClick = onShare,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Share")
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyPhotosState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Filled.Face,
            contentDescription = stringResource(R.string.empty_photos_icon_description),
            modifier = Modifier.size(80.dp),
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.empty_photos_state_title),
            style = MaterialTheme.typography.titleLarge
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.empty_photos_state_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun FaceSelectionDialog(
    photo: Photo,
    viewModel: ProjectViewModel,
    onDismiss: () -> Unit
) {
    var detectionResult by remember { mutableStateOf<FaceDetectionResult?>(null) }
    var isLoading by remember { mutableStateOf(true) }

    // Track locally selected face for UI feedback before saving
    var selectedFace by remember { mutableStateOf<Face?>(null) }

    // Load faces when dialog opens
    LaunchedEffect(photo) {
        val result = viewModel.getFacesForPhoto(photo)
        detectionResult = result
        selectedFace = findMatchingFace(result.faces, photo)
        isLoading = false
    }

    val detectedFaces = detectionResult?.faces ?: emptyList()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Text(
                    "Select Face to Center",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(16.dp)
                )

                if (isLoading) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else {
                    FaceOverlay(
                        photo = photo,
                        faces = detectedFaces,
                        selectedFace = selectedFace,
                        onFaceClick = { selectedFace = it },
                        detectionWidth = detectionResult?.width ?: 0,
                        detectionHeight = detectionResult?.height ?: 0,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    )

                    if (detectedFaces.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No face found. This frame uses a centred crop.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    } else {
                        if (detectedFaces.size > 1) {
                            Row(modifier = Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState())) {
                                detectedFaces.forEachIndexed { index, face ->
                                    FilterChip(selected = face == selectedFace, onClick = { selectedFace = face }, label = { Text("Face ${index + 1}") })
                                }
                            }
                        }
                        Text(
                            text = "Detected Faces: ${detectedFaces.size} (Tap face to select)",
                            modifier = Modifier.padding(8.dp),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }

                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onDismiss,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Cancel")
                            }
                            Button(
                                onClick = {
                                    selectedFace?.let { viewModel.updateFaceSelection(photo, it) }
                                    onDismiss()
                                },
                                modifier = Modifier.weight(1f),
                                enabled = selectedFace != null,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.secondary
                                )
                            ) {
                                Text("Confirm face")
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PhotoItem(
    photo: Photo,
    editingCut: Boolean = false,
    isFirst: Boolean,
    isLast: Boolean,
    isSelected: Boolean,
    inSelectionMode: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit,
    onToggleSelection: () -> Unit,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .combinedClickable(
                onClick = {
                    if (inSelectionMode) {
                        onToggleSelection()
                    } else {
                        onClick()
                    }
                },
                onLongClick = {
                    onToggleSelection()
                }
            )
            .border(
                width = if (isSelected) 4.dp else 0.dp,
                color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent
            )
    ) {
        Image(
            painter = rememberAsyncImagePainter(model = ImageRequest.Builder(LocalContext.current).data(photo.originalUri).size(420).build()),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        // Indicator for processed face
        if (photo.isProcessed) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(2.dp, Color.Green.copy(alpha = 0.5f))
            )
        }

        if (isSelected) {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = "Selected",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp)
                    .size(24.dp)
            )
        }

        if (!inSelectionMode) {
            // ... existing Move/Delete buttons ...
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                if (!isFirst) {
                    IconButton(onClick = onMoveUp, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Back", tint = Color.White)
                    }
                }
                if (!isLast) {
                    IconButton(onClick = onMoveDown, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Forward", tint = Color.White)
                    }
                }
            }
            Row(modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(4.dp)) {
                if (!photo.isProcessed) Icon(Icons.Default.Info, "Needs review: centred crop", tint = Color.White)
                if (photo.isProcessed) {
                    Icon(
                        Icons.Default.Face,
                        "Face Detected",
                        tint = Color.Green,
                        modifier = Modifier.size(16.dp)
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
                    if (editingCut) Text("Skip", color = Color.White) else Icon(Icons.Default.Delete, "Delete", tint = Color.Red)
                }
            }
        }
    }
}
