package com.facelapse.app.domain

import android.content.Context

data class Framing(val zoom: Float = 1f, val x: Float = 0f, val y: Float = 0f) {
    fun change(factor: Float, dx: Float, dy: Float): Framing {
        val scale = (zoom * factor).coerceIn(1f, 4f)
        val limit = (scale - 1) / 2
        return Framing(scale, (x + dx).coerceIn(-limit, limit), (y + dy).coerceIn(-limit, limit))
    }
}

fun Context.framing(id: String): Framing {
    val prefs = getSharedPreferences("framing", Context.MODE_PRIVATE)
    return Framing(prefs.getFloat("$id-z", 1f), prefs.getFloat("$id-x", 0f), prefs.getFloat("$id-y", 0f))
}
