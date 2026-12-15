package com.facelapse.app.ui.project

import com.facelapse.app.domain.Pace
import com.facelapse.app.domain.Piano
import com.facelapse.app.domain.Interval
import com.facelapse.app.domain.analyse
import com.facelapse.app.domain.autoInterval
import com.facelapse.app.domain.growthCut
import kotlinx.coroutines.ensureActive
import com.facelapse.app.domain.framing
import com.facelapse.app.domain.Framing
import android.content.Context
import android.content.Intent
import android.graphics.PointF
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.facelapse.app.data.repository.ProjectRepository
import com.facelapse.app.data.repository.SettingsRepository
import com.facelapse.app.domain.FaceDetectionResult
import com.facelapse.app.domain.FaceDetectorHelper
import com.facelapse.app.domain.ImageLoader
import com.facelapse.app.domain.VideoGenerator
import com.facelapse.app.domain.model.Photo
import com.facelapse.app.domain.model.Project
import com.facelapse.app.domain.DetectedFace as Face
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlin.math.hypot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class ProjectViewModel @Inject constructor(
    private val repository: ProjectRepository,
    private val settingsRepository: SettingsRepository,
    private val faceDetectorHelper: FaceDetectorHelper,
    @dagger.hilt.android.qualifiers.ApplicationContext private val appContext: Context,
    private val videoGenerator: VideoGenerator,
    private val imageLoader: ImageLoader,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {

    companion object {
        private val SAFE_FILENAME_REGEX = Regex("[^a-zA-Z0-9.-]")
        private const val GIF_SAFE_SHORTEST_SIDE_PX = 480f
    }

    private val _projectId = MutableStateFlow<String?>(null)

    private val projectId: String?
        get() = _projectId.value

    fun setProjectId(id: String) {
        if (_projectId.value != id) {
            pace.value = Pace.values().firstOrNull { it.name == edits.getString("pace-$id", null) } ?: Pace.STEADY
            piano.value = Piano.values().firstOrNull { it.name == edits.getString("piano-$id", null) }
            activeCut.value = edits.getString(id, null)?.split(',').orEmpty()
            _projectId.value = id
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val project: StateFlow<Project?> = _projectId.flatMapLatest { id ->
        if (id == null) flowOf(null) else repository.getProjectFlow(id)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = null
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    val photos: Flow<List<Photo>> = _projectId.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repository.getPhotosForProject(id)
    }

    private val _selectedPhotoIds = MutableStateFlow<Set<String>>(emptySet())
    val selectedPhotoIds = _selectedPhotoIds.asStateFlow()

    private val _isProcessing = MutableStateFlow(false)
    val isProcessing = _isProcessing.asStateFlow()

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating = _isGenerating.asStateFlow()

    private val _exportResult = MutableStateFlow<ExportResult?>(null)
    val exportResult = _exportResult.asStateFlow()

    fun clearExportResult() {
        _exportResult.value = null
    }

    fun toggleSelection(photoId: String) {
        _selectedPhotoIds.update { currentIds ->
            if (photoId in currentIds) {
                currentIds - photoId
            } else {
                currentIds + photoId
            }
        }
    }

    fun clearSelection() {
        _selectedPhotoIds.value = emptySet()
    }

    fun deleteSelected() {
        viewModelScope.launch {
            val selected = _selectedPhotoIds.value
            projectId?.let { repository.getPhotosList(it) }?.filter { it.id in selected }?.forEach { repository.deletePhoto(it) }
            clearSelection()
        }
    }

    fun renameProject(name: String) {
        viewModelScope.launch {
            val id = projectId ?: return@launch
            repository.renameProject(id, name)
        }
    }

    val message = MutableStateFlow<String?>(null)
    val progress = MutableStateFlow<String?>(null)
    private var importJob: kotlinx.coroutines.Job? = null
    private var exportJob: kotlinx.coroutines.Job? = null

    fun cancelWork() {
        importJob?.cancel()
        exportJob?.cancel()
    }

    private val edits = appContext.getSharedPreferences("growth", Context.MODE_PRIVATE)
    val pace = MutableStateFlow(Pace.STEADY)
    val piano = MutableStateFlow<Piano?>(null)

    fun setMusic(timing: Pace, piece: Piano?) {
        val id = projectId ?: return
        edits.edit().putString("pace-$id", timing.name).putString("piano-$id", piece?.name).apply()
        pace.value = timing
        piano.value = piece
    }

    private val activeCut = MutableStateFlow<List<String>>(emptyList())
    val cut = activeCut.asStateFlow()

    private fun saveCut(ids: List<String>) {
        val pid = projectId ?: return
        edits.edit().putString(pid, ids.takeIf { it.isNotEmpty() }?.joinToString(",")).apply()
        activeCut.value = ids
    }

    fun omit(id: String) {
        if (cut.value.size <= 2) {
            message.value = "Keep at least two portraits."
            return
        }
        saveCut(cut.value.filterNot { it == id })
    }

    fun resetCut() { saveCut(emptyList()) }

    fun sequence(all: List<Photo>, ids: List<String>): List<Photo> {
        if (ids.isEmpty()) return all
        val byId = all.associateBy { it.id }
        return ids.mapNotNull { byId[it] }
    }

    fun curate(interval: Interval, reference: String?) {
        if (_isProcessing.value || _isGenerating.value) return
        importJob = viewModelScope.launch { buildEdit(interval, reference) }
    }

    private suspend fun buildEdit(interval: Interval?, reference: String?) {
        val pid = projectId ?: return
        _isProcessing.value = true
        try {
            val ids = withContext(Dispatchers.Default) {
                val photos = repository.getPhotosList(pid).filter { it.isProcessed && it.needsChoice != true }
                val candidates = photos.mapIndexedNotNull { index, photo ->
                    ensureActive()
                    progress.value = "Comparing portraits · ${index + 1} of ${photos.size}"
                    imageLoader.analyse(photo)
                }
                growthCut(candidates, interval ?: autoInterval(photos), reference)
            }
            if (ids.size < 2) {
                if (interval != null) message.value = "Need faces in two different periods. Try Day or review faces."
            } else {
                saveCut(ids)
                clearSelection()
                if (interval == null) message.value = "Your growth edit is ready. Preview ${ids.size} portraits or show all."
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            message.value = "Could not compare these photos. Check access and try again."
        } finally {
            progress.value = null
            _isProcessing.value = false
        }
    }

    fun addPhotos(uris: List<Uri>) {
        val pid = projectId ?: return
        if (importJob?.isActive == true) return
        importJob = viewModelScope.launch {
            var imported = 0
            _isProcessing.value = true
            try {
                withContext(Dispatchers.IO) {
                    val dir = repository.sourceDirectory(pid)
                    dir.mkdirs()
                    for ((index, uri) in uris.distinct().withIndex()) {
                        ensureActive()
                        progress.value = "Importing ${index + 1} of ${uris.size}"
                        val id = UUID.randomUUID().toString()
                        val file = File(dir, id)
                        try {
                            appContext.contentResolver.openInputStream(uri)?.use { input ->
                                file.outputStream().use { output -> input.copyTo(output) }
                            } ?: error("Photo unavailable")
                            val local = Uri.fromFile(file)
                            val metadata = imageLoader.getExifData(local, uri) ?: error("Unreadable photo")
                            repository.insertImported(Photo(id, pid, local.toString(), metadata.timestamp,
                                0, false, null, null, null, null, metadata.rotation))
                            imported++
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            file.delete()
                            if (dir.usableSpace < 5_000_000L) break
                        }
                    }
                }
                message.value = "Imported $imported of ${uris.size} photos." +
                    if (imported < uris.size) " Check the source and available storage, then retry missing photos." else ""
                if (imported > 0) {
                    progress.value = "Aligning faces"
                    processFacesInternal()
                    if (cut.value.isNotEmpty()) {
                        message.value = "New photos added. Your saved edit is unchanged. Use Growth edit to include them."
                    } else if (imported >= 12 && imported == uris.size && repository.getPhotosList(pid).size == imported) {
                        buildEdit(null, null)
                    }
                }
            } finally {
                _isProcessing.value = false
                progress.value = null
            }
        }
    }

    fun movePhoto(photo: Photo, moveUp: Boolean) {
        viewModelScope.launch { repository.movePhoto(photo, moveUp) }
    }

    suspend fun getFacesForPhoto(photo: Photo): FaceDetectionResult {
        return faceDetectorHelper.detectFaces(Uri.parse(photo.originalUri))
    }

    fun updateFaceSelection(photo: Photo, face: Face) {
        viewModelScope.launch {
            val updatedPhoto = photo.copy(
                isProcessed = true,
                eyeX = face.eyes?.x, eyeY = face.eyes?.y,
                eyeSpan = face.eyes?.span, eyeTilt = face.eyes?.tilt, needsChoice = false,
                faceX = face.boundingBox.left.toFloat(),
                faceY = face.boundingBox.top.toFloat(),
                faceWidth = face.boundingBox.width().toFloat(),
                faceHeight = face.boundingBox.height().toFloat()
            )
            repository.updatePhoto(updatedPhoto)
        }
    }

    fun processFaces() {
        if (_isProcessing.value) return
        importJob = viewModelScope.launch {
            processFacesInternal()
        }
    }

    private suspend fun processFacesInternal() {
        _isProcessing.value = true
        val id = projectId
        if (id == null) {
            _isProcessing.value = false
            return
        }

        withContext(Dispatchers.Default) {
            try {
                processFacesSpatial(repository.getPhotosList(id))
            } finally {
                _isProcessing.value = false
            }
        }
    }

    private suspend fun processFacesSpatial(photos: List<Photo>) {
        var aligned = 0
        var previousFaceCenter: PointF? = null

        for ((index, photo) in photos.withIndex()) {
            // Only the immediate predecessor of a new frame can seed its selection.
            if (photo.isProcessed && photo.needsChoice != null && photos.getOrNull(index + 1)?.isProcessed != false) continue
            progress.value = "Aligning photo ${++aligned} of ${photos.size}"
            val result = faceDetectorHelper.detectFaces(Uri.parse(photo.originalUri))
            val faces = result.faces
            val width = result.width
            val height = result.height

            if (width == 0 || height == 0) {
                repository.updatePhoto(photo.copy(isProcessed = false))
                continue
            }
            if (photo.isProcessed) {
                if (photo.needsChoice == null) {
                    val match = findMatchingFace(faces, photo)
                    repository.updatePhoto(photo.copy(eyeX = match?.eyes?.x, eyeY = match?.eyes?.y,
                        eyeSpan = match?.eyes?.span, eyeTilt = match?.eyes?.tilt, needsChoice = faces.size > 1))
                }
                val fx = photo.faceX
                val fy = photo.faceY
                val fw = photo.faceWidth
                val fh = photo.faceHeight

                previousFaceCenter = if (fx != null && fy != null && fw != null && fh != null) {
                    calculateNormalizedCenter(fx, fy, fw, fh, width, height)
                } else {
                    null
                }
            } else {
                val bestFace = if (previousFaceCenter == null) {
                    faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }
                } else {
                    val prevCenter = checkNotNull(previousFaceCenter)
                    faces.minByOrNull { face ->
                        val center = calculateNormalizedCenter(
                            face.boundingBox.left.toFloat(),
                            face.boundingBox.top.toFloat(),
                            face.boundingBox.width().toFloat(),
                            face.boundingBox.height().toFloat(),
                            width,
                            height
                        )
                        hypot(center.x - prevCenter.x, center.y - prevCenter.y)
                    }
                }

                if (bestFace != null) {
                    val updatedPhoto = photo.copy(
                        isProcessed = true,
                        eyeX = bestFace.eyes?.x, eyeY = bestFace.eyes?.y,
                        eyeSpan = bestFace.eyes?.span, eyeTilt = bestFace.eyes?.tilt,
                        needsChoice = faces.size > 1,
                        faceX = bestFace.boundingBox.left.toFloat(),
                        faceY = bestFace.boundingBox.top.toFloat(),
                        faceWidth = bestFace.boundingBox.width().toFloat(),
                        faceHeight = bestFace.boundingBox.height().toFloat()
                    )
                    repository.updatePhoto(updatedPhoto)

                    previousFaceCenter = calculateNormalizedCenter(
                        bestFace.boundingBox.left.toFloat(),
                        bestFace.boundingBox.top.toFloat(),
                        bestFace.boundingBox.width().toFloat(),
                        bestFace.boundingBox.height().toFloat(),
                        width,
                        height
                    )
                } else {
                    repository.updatePhoto(photo.copy(isProcessed = false))
                }
            }
        }
    }

    private fun calculateNormalizedCenter(
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        imageWidth: Int,
        imageHeight: Int
    ): PointF {
        val centerX = x + w / 2f
        val centerY = y + h / 2f
        return PointF(centerX / imageWidth, centerY / imageHeight)
    }

    val shortSide = savedStateHandle.getStateFlow("shortSide", 1080)
    fun setQuality(value: Int) { savedStateHandle["shortSide"] = value }

    fun framing(photo: Photo) = appContext.framing(photo.id)

    fun saveFraming(photo: Photo, transform: Framing) {
        val id = photo.id
        appContext.getSharedPreferences("framing", Context.MODE_PRIVATE).edit()
            .putFloat("$id-z", transform.zoom).putFloat("$id-x", transform.x).putFloat("$id-y", transform.y).apply()
    }

    fun reorder(photos: List<Photo>, from: Int, to: Int) {
        val ids = photos.map { it.id }.toMutableList()
        ids.add(to, ids.removeAt(from))
        if (cut.value.isNotEmpty()) saveCut(ids)
        else viewModelScope.launch { repository.reorder(photos.first().projectId, ids) }
    }

    suspend fun previewFrame(photo: Photo, project: Project, ignoreCrop: Boolean = false): android.graphics.Bitmap? {
        val (w, h) = Project.getDimensionsForAspectRatio(project.aspectRatio)
        val format = (if (settingsRepository.showDayOfWeek.first()) "EEE " else "") + settingsRepository.dateFormat.first()
        return videoGenerator.renderFrame(photo, w / 3, h / 3, project.faceScale,
            project.isDateOverlayEnabled && !ignoreCrop, settingsRepository.dateFontSize.first(), format, ignoreCrop)
    }

    fun updateProjectSettings(fps: Float, exportAsGif: Boolean, isDateOverlayEnabled: Boolean, faceScale: Float, aspectRatio: String) {
        viewModelScope.launch {
            updateProjectInternal(fps, exportAsGif, isDateOverlayEnabled, faceScale, aspectRatio)
        }
    }

    /**
     * Atomically saves settings and then triggers export to prevent race conditions where
     * the export uses stale settings.
     */
    fun saveAndExport(context: Context, fps: Float, exportAsGif: Boolean, isDateOverlayEnabled: Boolean, faceScale: Float, aspectRatio: String, audioUri: Uri? = null) {
        if (exportJob?.isActive == true) return
        exportJob = viewModelScope.launch {
            _isGenerating.value = true
            try {
                val updatedProject = updateProjectInternal(fps, exportAsGif, isDateOverlayEnabled, faceScale, aspectRatio)
                if (updatedProject != null) {
                    // exportVideoInternal will set _isGenerating to false in its own finally block.
                    exportVideoInternal(context, updatedProject, audioUri)
                } else {
                    _isGenerating.value = false
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
                message.value = "Export failed. Check storage and retry."
                // Ensure loading state is reset on any failure.
                _isGenerating.value = false
            }
        }
    }

    private suspend fun updateProjectInternal(fps: Float, exportAsGif: Boolean, isDateOverlayEnabled: Boolean, faceScale: Float, aspectRatio: String): Project? {
        val id = projectId ?: return null
        val currentProject = repository.getProject(id) ?: return null
        val updatedProject = currentProject.copy(
            fps = fps,
            exportAsGif = exportAsGif,
            isDateOverlayEnabled = isDateOverlayEnabled,
            faceScale = faceScale,
            aspectRatio = aspectRatio
        )
        repository.updateProject(updatedProject)
        return updatedProject
    }

    fun exportVideo(context: Context, audioUri: Uri? = null) {
        if (exportJob?.isActive == true) return
        exportJob = viewModelScope.launch {
            _isGenerating.value = true
            try {
                val projectVal = project.value
                if (projectVal != null) {
                    exportVideoInternal(context, projectVal, audioUri)
                } else {
                    _isGenerating.value = false
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
                message.value = "Export failed. Check storage and retry."
                _isGenerating.value = false
            }
        }
    }

    private suspend fun exportVideoInternal(context: Context, project: Project, audioUri: Uri?) {
        _isGenerating.value = true
        try {
            val id = projectId
            if (id == null) {
                _isGenerating.value = false
                return
            }
            val currentPhotos = sequence(repository.getPhotosList(id), cut.value)
            if (currentPhotos.isEmpty()) return

            val safeName = project.name.replace(SAFE_FILENAME_REGEX, "_")

            val isDateOverlayEnabled = project.isDateOverlayEnabled
            val dateFontSize = settingsRepository.dateFontSize.first()
            val dateFormat = (if (settingsRepository.showDayOfWeek.first()) "EEE " else "") + settingsRepository.dateFormat.first()

            val extension: String
            val mimeType: String
            val generator: suspend (File) -> Boolean

            val fullDims = Project.getDimensionsForAspectRatio(project.aspectRatio)
            val (targetWidth, targetHeight) = if (project.exportAsGif) {
                val scale = GIF_SAFE_SHORTEST_SIDE_PX / kotlin.math.min(fullDims.first, fullDims.second)
                (fullDims.first * scale).toInt() to (fullDims.second * scale).toInt()
            } else {
                val scale = shortSide.value / 1080f
                (fullDims.first * scale / 2).toInt() * 2 to (fullDims.second * scale / 2).toInt() * 2
            }

            if (project.exportAsGif) {
                extension = "gif"
                mimeType = "image/gif"
                generator = { file ->
                    videoGenerator.generateGif(
                        photos = currentPhotos,
                        outputFile = file,
                        isDateOverlayEnabled = isDateOverlayEnabled,
                        dateFontSize = dateFontSize,
                        dateFormat = dateFormat,
                        fps = project.fps,
                        pace = pace.value,
                        targetWidth = targetWidth,
                        targetHeight = targetHeight,
                        faceScale = project.faceScale, progress = { progress.value = it }
                    )
                }
            } else {
                extension = "mp4"
                mimeType = "video/mp4"
                generator = { file ->
                    videoGenerator.generateVideo(
                        photos = currentPhotos,
                        outputFile = file,
                        isDateOverlayEnabled = isDateOverlayEnabled,
                        dateFontSize = dateFontSize,
                        dateFormat = dateFormat,
                        fps = project.fps,
                        pace = pace.value,
                        targetWidth = targetWidth,
                        targetHeight = targetHeight,
                        audioUri = audioUri,
                        piano = piano.value,
                        smooth = cut.value.isNotEmpty(),
                        faceScale = project.faceScale, progress = { progress.value = it }
                    )
                }
            }

            val outputFile = File(File(context.cacheDir, "exports").apply { mkdirs() }, "facelapse_${safeName.take(60)}_${UUID.randomUUID()}.$extension")
            val success = try { generator(outputFile) } catch (e: Exception) { outputFile.delete(); throw e }

            if (success) {
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", outputFile)
                _exportResult.value = ExportResult(outputFile, uri, mimeType)
            } else {
                outputFile.delete()
                message.value = "Export failed. Review unavailable frames and available storage, then retry."
            }
        } finally {
            progress.value = null
            _isGenerating.value = false
        }
    }

    fun shareFile(context: Context, uri: Uri, mimeType: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Share Time-lapse")
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }

    fun deletePhoto(photo: Photo) {
        viewModelScope.launch {
            repository.deletePhoto(photo)
        }
    }
}
