package com.facelapse.app.domain

import android.graphics.Color
import android.net.Uri
import com.facelapse.app.domain.model.Photo
import kotlin.math.abs

// Compare corresponding border regions, away from the central portrait.
suspend fun ImageLoader.analyse(photo: Photo): Candidate? {
    val loaded = loadOptimizedBitmap(Uri.parse(photo.originalUri), 384) ?: return null
    val bitmap = loaded.bitmap
    try {
        val edges = mutableListOf<Int>()
        for (row in 0..3) for (col in 0..3) {
            if (row in 1..2 && col in 1..2) continue
            var r = 0
            var g = 0
            var b = 0
            for (i in 0..3) for (j in 0..3) {
                val c = bitmap.getPixel((8 * col + 2 * i + 1) * bitmap.width / 32,
                    (8 * row + 2 * j + 1) * bitmap.height / 32)
                r += Color.red(c)
                g += Color.green(c)
                b += Color.blue(c)
            }
            edges.addAll(listOf(r / 16, g / 16, b / 16))
        }
        val w = photo.faceWidth ?: return null
        val h = photo.faceHeight ?: return null
        val x = photo.faceX ?: return null
        val y = photo.faceY ?: return null
        val sample = loaded.sampleSize
        fun light(i: Int, j: Int): Int {
            val px = ((x + w * i / 32) / sample).toInt().coerceIn(0, bitmap.width - 1)
            val py = ((y + h * j / 32) / sample).toInt().coerceIn(0, bitmap.height - 1)
            return Color.green(bitmap.getPixel(px, py))
        }
        var detail = 0
        for (i in 5..27) for (j in 5..27) {
            detail += abs(4 * light(i,j) - light(i-1,j) - light(i+1,j) - light(i,j-1) - light(i,j+1))
        }
        val offset = abs((x + w / 2) / sample / bitmap.width - .5) +
            abs((y + h / 2) / sample / bitmap.height - .5)
        val quality = (detail / 18000.0).coerceAtMost(1.0) + (w / 480.0).coerceAtMost(1.0) - offset
        return Candidate(photo, edges, quality)
    } finally {
        bitmap.recycle()
    }
}
