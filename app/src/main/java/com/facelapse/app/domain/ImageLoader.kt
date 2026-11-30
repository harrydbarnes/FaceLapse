package com.facelapse.app.domain

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class LoadedBitmap(val bitmap: Bitmap, val sampleSize: Int)
data class ExifData(val timestamp: LocalDateTime, val rotation: Int)

@Singleton
class ImageLoader @Inject constructor(@ApplicationContext private val context: Context) {
    private fun exif(uri: Uri) = try {
        context.contentResolver.openInputStream(uri)?.use { ExifInterface(it) }
    } catch (_: java.io.IOException) { null }

    private fun bounds(uri: Uri) = BitmapFactory.Options().apply {
        inJustDecodeBounds = true
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, this) }
    }

    suspend fun getExifData(uri: Uri, source: Uri = uri): ExifData? = withContext(Dispatchers.IO) {
        if (bounds(uri).outWidth <= 0) return@withContext null
        val tags = exif(uri)
        val stamp = tags?.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) ?: tags?.getAttribute(ExifInterface.TAG_DATETIME)
        val time = stamp?.let { runCatching { LocalDateTime.parse(it, DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss")) }.getOrNull() }
        val providerTime = if (time == null && source.scheme == "content") runCatching {
            val column = android.provider.MediaStore.Images.ImageColumns.DATE_TAKEN
            context.contentResolver.query(source, arrayOf(column), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getLong(cursor.getColumnIndexOrThrow(column)).takeIf { it > 0 } else null
            }?.let { LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(it), java.time.ZoneId.systemDefault()) }
        }.getOrNull() else null
        ExifData(time ?: providerTime ?: LocalDateTime.now(), tags?.rotationDegrees ?: 0)
    }

    suspend fun loadOptimizedBitmap(uri: Uri, maxSide: Int): LoadedBitmap? = withContext(Dispatchers.IO) {
        try {
            val options = bounds(uri)
            if (options.outWidth <= 0 || options.outHeight <= 0) return@withContext null
            var sample = 1
            while (maxOf(options.outWidth, options.outHeight) / sample > maxSide * 2) sample *= 2
            options.inJustDecodeBounds = false
            options.inSampleSize = sample
            val bitmap = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                ?: return@withContext null
            val tags = exif(uri)
            val transform = Matrix().apply {
                if (tags?.isFlipped == true) postScale(-1f, 1f)
                postRotate((tags?.rotationDegrees ?: 0).toFloat())
            }
            val upright = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, transform, true)
            if (upright !== bitmap) bitmap.recycle()
            LoadedBitmap(upright, sample)
        } catch (_: java.io.IOException) { null } catch (_: SecurityException) { null }
    }
}
