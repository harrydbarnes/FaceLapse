package com.facelapse.app.domain

import android.graphics.Rect

data class DetectedFace(val boundingBox: Rect)
data class FaceDetectionResult(val faces: List<DetectedFace>, val width: Int, val height: Int)
