package com.facelapse.app.domain.model

import java.time.LocalDateTime

data class Photo(
    val id: String,
    val projectId: String,
    val originalUri: String,
    val timestamp: LocalDateTime,
    val sortOrder: Int,
    val isProcessed: Boolean,
    val faceX: Float?,
    val faceY: Float?,
    val faceWidth: Float?,
    val faceHeight: Float?,
    val rotation: Int,
    val eyeX: Float? = null,
    val eyeY: Float? = null,
    val eyeSpan: Float? = null,
    val eyeTilt: Float? = null,
    val needsChoice: Boolean? = null
)
