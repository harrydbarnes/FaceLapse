package com.facelapse.app.domain

import kotlin.math.*

data class Eyes(val x: Float, val y: Float, val span: Float, val tilt: Float)
data class Placement(val x: Float, val y: Float, val scale: Float, val degrees: Float)

fun eyesFromPoints(ax: Float, ay: Float, bx: Float, by: Float, width: Float): Eyes? {
    val span = hypot(ax - bx, ay - by)
    val angle = atan2(if (ax < bx) by - ay else ay - by, abs(ax - bx))
    if (span < 4f || span !in width * .2f..width * .7f || abs(angle) > .61f) return null
    return Eyes((ax + bx) / 2, (ay + by) / 2, span, angle)
}

// Project all four output corners back into source space. Clamp the crop
// centre there so even a tilted portrait fills every output pixel.
fun placement(eyes: Eyes, sw: Int, sh: Int, w: Int, h: Int, faceScale: Float): Placement {
    val c = cos(eyes.tilt)
    val s = sin(eyes.tilt)
    val rx = (w * c + h * abs(s)) / 2
    val ry = (w * abs(s) + h * c) / 2
    val scale = maxOf(2 * rx / sw, 2 * ry / sh, w * faceScale * .4f / eyes.span) * 1.002f
    val offset = h * .055f / scale
    return Placement(
        (eyes.x - s * offset).coerceIn(rx / scale, sw - rx / scale),
        (eyes.y + c * offset).coerceIn(ry / scale, sh - ry / scale),
        scale, -eyes.tilt * 180f / PI.toFloat()
    )
}
