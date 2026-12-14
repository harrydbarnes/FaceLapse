package com.facelapse.app.data.repository

import com.facelapse.app.data.local.dao.PhotoDao
import com.facelapse.app.data.local.dao.ProjectDao
import com.facelapse.app.data.local.entity.ProjectEntity
import com.facelapse.app.domain.mapper.toDomain
import com.facelapse.app.domain.mapper.toEntity
import com.facelapse.app.domain.model.Photo
import com.facelapse.app.domain.model.Project
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import androidx.room.withTransaction
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProjectRepository @Inject constructor(
    private val projectDao: ProjectDao,
    private val photoDao: PhotoDao,
    private val database: com.facelapse.app.data.local.FaceLapseDatabase,
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context
) {
    fun getAllProjects(): Flow<List<Project>> = projectDao.getAllProjects()
        .map { list -> list.map { it.toDomain() } }

    suspend fun getProject(id: String): Project? = projectDao.getProjectById(id)?.toDomain()

    fun getProjectFlow(id: String): Flow<Project?> = projectDao.getProjectFlow(id)
        .map { it?.toDomain() }

    suspend fun createProject(name: String, fps: Float, exportAsGif: Boolean, overlay: Boolean): String {
        val id = java.util.UUID.randomUUID().toString()
        val createdAt = java.time.LocalDateTime.now()
        projectDao.insertProject(Project(
            id = id,
            name = name,
            fps = fps,
            exportAsGif = exportAsGif,
            createdAt = createdAt,
            isDateOverlayEnabled = overlay,
            faceScale = Project.DEFAULT_FACE_SCALE,
            aspectRatio = Project.DEFAULT_ASPECT_RATIO
        ).toEntity())
        return id
    }

    suspend fun updateProject(project: Project) {
        projectDao.updateProject(project.toEntity())
    }

    suspend fun renameProject(id: String, name: String) {
        projectDao.renameProject(id, name)
    }

    suspend fun deleteProject(project: Project) {
        projectDao.deleteProject(project.toEntity())
        context.getSharedPreferences("growth", android.content.Context.MODE_PRIVATE).edit().remove(project.id)
            .remove("pace-${project.id}").remove("piano-${project.id}").apply()
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { sourceDirectory(project.id).deleteRecursively() }
    }

    suspend fun updateAllProjectsSettings(fps: Float, exportAsGif: Boolean, isDateOverlayEnabled: Boolean) {
        projectDao.updateAllProjectsSettings(fps, exportAsGif, isDateOverlayEnabled)
    }

    fun getPhotosForProject(projectId: String): Flow<List<Photo>> = photoDao.getPhotosForProject(projectId)
        .map { list -> list.map { it.toDomain() } }

    suspend fun addPhotos(photos: List<Photo>) {
        photoDao.insertPhotos(photos.map { it.toEntity() })
    }

    fun sourceDirectory(projectId: String): File = File(context.filesDir, "photos/${java.util.UUID.fromString(projectId)}")

    suspend fun insertImported(photo: Photo) = database.withTransaction {
        val rows = photoDao.getPhotosForProjectList(photo.projectId)
        val timestamp = photo.toEntity().timestamp
        val chronological = rows.zipWithNext().all { (a, b) -> a.timestamp <= b.timestamp }
        val next = if (chronological) rows.firstOrNull { it.timestamp > timestamp } else null
        val order = next?.sortOrder ?: ((rows.lastOrNull()?.sortOrder ?: -1) + 1)
        if (next != null) photoDao.shiftFrom(photo.projectId, order)
        photoDao.insertPhoto(photo.copy(sortOrder = order).toEntity())
    }

    suspend fun reorder(projectId: String, ids: List<String>) = database.withTransaction {
        val rows = photoDao.getPhotosForProjectList(projectId).associateBy { it.id }
        if (rows.keys != ids.toSet() || rows.size != ids.size) return@withTransaction
        ids.forEachIndexed { index, id ->
            val row = rows.getValue(id)
            if (row.sortOrder != index) photoDao.updatePhoto(row.copy(sortOrder = index))
        }
    }

    suspend fun movePhoto(photo: Photo, moveUp: Boolean) = database.withTransaction {
        val rows = photoDao.getPhotosForProjectList(photo.projectId)
        val i = rows.indexOfFirst { it.id == photo.id }
        if (i >= 0) {
            val other = rows.getOrNull(i + if (moveUp) -1 else 1)
            if (other != null) {
                photoDao.updatePhoto(rows[i].copy(sortOrder = other.sortOrder))
                photoDao.updatePhoto(other.copy(sortOrder = rows[i].sortOrder))
            }
        }
    }

    suspend fun updatePhoto(photo: Photo) {
        photoDao.updatePhoto(photo.toEntity())
    }

    suspend fun deletePhoto(photo: Photo) {
        photoDao.deletePhoto(photo.toEntity())
        File(sourceDirectory(photo.projectId), photo.id).delete()
    }

    suspend fun deletePhotos(ids: List<String>) {
        photoDao.deletePhotos(ids)
    }

    suspend fun getPhotosList(projectId: String): List<Photo> = photoDao.getPhotosForProjectList(projectId)
        .map { it.toDomain() }
}
