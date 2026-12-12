package com.facelapse.app.domain.mapper

import com.facelapse.app.data.local.entity.PhotoEntity
import com.facelapse.app.data.local.entity.ProjectEntity
import com.facelapse.app.domain.model.Photo
import com.facelapse.app.domain.model.Project
import java.nio.ByteBuffer
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

fun ProjectEntity.toDomain(): Project {
    return Project(
        id = id,
        name = name,
        createdAt = LocalDateTime.ofInstant(Instant.ofEpochMilli(createdAt), ZoneId.systemDefault()),
        isDateOverlayEnabled = isDateOverlayEnabled,
        fps = fps,
        exportAsGif = exportAsGif,
        faceScale = faceScale,
        aspectRatio = aspectRatio,
        targetEmbedding = targetEmbedding?.let { byteArrayToFloatArray(it) }
    )
}

fun Project.toEntity(): ProjectEntity {
    return ProjectEntity(
        id = id,
        name = name,
        createdAt = createdAt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
        isDateOverlayEnabled = isDateOverlayEnabled,
        fps = fps,
        exportAsGif = exportAsGif,
        faceScale = faceScale,
        aspectRatio = aspectRatio,
        targetEmbedding = targetEmbedding?.let { floatArrayToByteArray(it) }
    )
}

private fun floatArrayToByteArray(floats: FloatArray): ByteArray {
    val buffer = ByteBuffer.allocate(4 * floats.size)
    buffer.asFloatBuffer().put(floats)
    return buffer.array()
}

private fun byteArrayToFloatArray(bytes: ByteArray): FloatArray {
    val buffer = ByteBuffer.wrap(bytes).asFloatBuffer()
    val floats = FloatArray(buffer.capacity())
    buffer.get(floats)
    return floats
}

fun PhotoEntity.toDomain(): Photo {
    return Photo(
        id = id,
        projectId = projectId,
        originalUri = originalUri,
        timestamp = LocalDateTime.ofInstant(Instant.ofEpochMilli(timestamp), ZoneId.systemDefault()),
        sortOrder = sortOrder,
        isProcessed = isProcessed,
        faceX = faceX,
        faceY = faceY,
        faceWidth = faceWidth,
        faceHeight = faceHeight,
        rotation = rotation,
        eyeX = eyeX,
        eyeY = eyeY,
        eyeSpan = eyeSpan,
        eyeTilt = eyeTilt,
        needsChoice = needsChoice
    )
}

fun Photo.toEntity(): PhotoEntity {
    return PhotoEntity(
        id = id,
        projectId = projectId,
        originalUri = originalUri,
        timestamp = timestamp.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
        sortOrder = sortOrder,
        isProcessed = isProcessed,
        faceX = faceX,
        faceY = faceY,
        faceWidth = faceWidth,
        faceHeight = faceHeight,
        rotation = rotation,
        eyeX = eyeX,
        eyeY = eyeY,
        eyeSpan = eyeSpan,
        eyeTilt = eyeTilt,
        needsChoice = needsChoice
    )
}
