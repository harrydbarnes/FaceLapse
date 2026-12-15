package com.facelapse.app.domain

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import com.facelapse.app.domain.model.Photo
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.time.format.DateTimeFormatter
import java.util.UUID
import javax.inject.Inject
import kotlin.coroutines.resume

class VideoGenerator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val imageLoader: ImageLoader
) {
    suspend fun renderFrame(photo: Photo, width: Int, height: Int, faceScale: Float,
                            date: Boolean, fontSize: Int, format: String, ignoreCrop: Boolean = false): Bitmap? = withContext(Dispatchers.Default) {
        val loaded = imageLoader.loadOptimizedBitmap(Uri.parse(photo.originalUri), maxOf(width, height)) ?: return@withContext null
        val source = loaded.bitmap
        try {
            val sample = loaded.sampleSize
            val scaleToFill = maxOf(width.toFloat() / source.width, height.toFloat() / source.height)
            val faceWidth = photo.faceWidth?.takeIf { photo.isProcessed && it > 0f }
            val scale = faceWidth?.let { maxOf(scaleToFill, width * faceScale * sample / it) } ?: scaleToFill
            val cx = if (faceWidth != null) ((photo.faceX ?: 0f) + faceWidth / 2) / sample else source.width / 2f
            val cy = if (faceWidth != null) ((photo.faceY ?: 0f) + (photo.faceHeight ?: faceWidth) / 2) / sample else source.height / 2f
            val left = (width / 2f - cx * scale).coerceIn(minOf(0f, width - source.width * scale), 0f)
            val top = (height / 2f - cy * scale).coerceIn(minOf(0f, height - source.height * scale), 0f)
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { frame ->
                val canvas = Canvas(frame)
                canvas.drawColor(Color.BLACK)
                val manual = if (ignoreCrop) Framing() else context.framing(photo.id)
                canvas.save()
                canvas.translate(width * manual.x, height * manual.y)
                canvas.scale(manual.zoom, manual.zoom, width / 2f, height / 2f)
                val filter = Paint(Paint.FILTER_BITMAP_FLAG)
                if (faceWidth != null && photo.eyeX != null && photo.eyeY != null &&
                    photo.eyeSpan != null && photo.eyeSpan > 0 && photo.eyeTilt != null) {
                    val eyes = Eyes(photo.eyeX / sample, photo.eyeY / sample, photo.eyeSpan / sample, photo.eyeTilt)
                    val crop = placement(eyes, source.width, source.height, width, height, faceScale)
                    canvas.save()
                    canvas.translate(width / 2f, height / 2f)
                    canvas.rotate(crop.degrees)
                    canvas.scale(crop.scale, crop.scale)
                    canvas.translate(-crop.x, -crop.y)
                    canvas.drawBitmap(source, null, RectF(0f, 0f, source.width.toFloat(), source.height.toFloat()), filter)
                    canvas.restore()
                } else {
                    canvas.drawBitmap(source, null, RectF(left, top, left + source.width * scale, top + source.height * scale), filter)
                }
                canvas.restore()
                if (date) {
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.WHITE
                        textAlign = Paint.Align.CENTER
                        textSize = fontSize * minOf(width, height) / 1080f
                        setShadowLayer(textSize / 10, 0f, 0f, Color.BLACK)
                    }
                    val label = photo.timestamp.format(DateTimeFormatter.ofPattern(format))
                    canvas.drawText(label, width / 2f, height * .95f - paint.descent(), paint)
                }
            }
        } finally {
            source.recycle()
        }
    }

    suspend fun generateGif(photos: List<Photo>, outputFile: File, isDateOverlayEnabled: Boolean,
        dateFontSize: Int, dateFormat: String, fps: Float, targetWidth: Int, targetHeight: Int,
        faceScale: Float, pace: Pace = Pace.STEADY, progress: (String) -> Unit): Boolean = withContext(Dispatchers.IO) {
        outputFile.outputStream().buffered().use { output ->
            val encoder = AnimatedGifEncoder()
            check(encoder.start(output))
            encoder.setRepeat(0)
            val holds = pace.holds(photos.size, fps, gif = true)
            var count = 0
            for ((index, photo) in photos.withIndex()) {
                currentCoroutineContext().ensureActive()
                progress("Rendering frame ${index + 1} of ${photos.size}")
                val frame = renderFrame(photo, targetWidth, targetHeight, faceScale, isDateOverlayEnabled, dateFontSize, dateFormat)
                    ?: error("Photo ${index + 1} is unavailable")
                try { encoder.setDelay(holds[index].toInt()); check(encoder.addFrame(frame)); count++ } finally { frame.recycle() }
            }
            encoder.finish() && count > 0
        }
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    suspend fun generateVideo(photos: List<Photo>, outputFile: File, isDateOverlayEnabled: Boolean,
        dateFontSize: Int, dateFormat: String, fps: Float, targetWidth: Int, targetHeight: Int,
        audioUri: Uri?, faceScale: Float, smooth: Boolean = false,
        pace: Pace = Pace.STEADY, piano: Piano? = null, progress: (String) -> Unit): Boolean = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "frames-${UUID.randomUUID()}")
        check(dir.mkdir())
        try {
            val holds = pace.holds(photos.size, fps)
            val frames = mutableListOf<EditedMediaItem>()
            fun append(bitmap: Bitmap, name: String, ms: Long) {
                val file = File(dir, name)
                file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 94, it)) }
                val media = MediaItem.Builder().setUri(Uri.fromFile(file))
                    .setMimeType(MimeTypes.IMAGE_JPEG).setImageDurationMs(ms).build()
                frames.add(EditedMediaItem.Builder(media).setDurationUs(ms * 1000).setFrameRate(30).build())
            }
            for ((index, photo) in photos.withIndex()) {
                currentCoroutineContext().ensureActive()
                progress("Rendering frame ${index + 1} of ${photos.size}")
                val frame = renderFrame(photo, targetWidth, targetHeight, faceScale, isDateOverlayEnabled, dateFontSize, dateFormat)
                    ?: error("Photo ${index + 1} is unavailable")
                try {
                    // Borrow one 30 fps frame from each incoming portrait, preserving total duration.
                    val durationMs = holds[index]
                    val blend = smooth && index > 0 && durationMs >= 100
                    if (blend) {
                        val previous = android.graphics.BitmapFactory.decodeFile(
                            File(dir, "${index - 1}.jpg").path,
                            android.graphics.BitmapFactory.Options().apply { inMutable = true })
                            ?: error("Cannot read transition frame")
                        try {
                            Canvas(previous).drawBitmap(frame, 0f, 0f, Paint().apply { alpha = 128 })
                            append(previous, "blend-$index.jpg", 33L)
                        } finally { previous.recycle() }
                    }
                    append(frame, "$index.jpg", if (blend) durationMs - 33L else durationMs)
                } finally { frame.recycle() }
            }
            if (frames.isEmpty()) return@withContext false
            val sequences = mutableListOf(EditedMediaItemSequence.withVideoFrom(frames))
            val soundtrack = if (piano == null) audioUri else {
                progress("Scoring ${piano.title}")
                val wav = File(dir, "score.wav")
                writeScore(wav, holds, piano)
                Uri.fromFile(wav)
            }
            soundtrack?.let {
                val audio = MediaItem.Builder().setUri(it).setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder().setEndPositionMs(holds.sum()).build()).build()
                sequences.add(EditedMediaItemSequence.withAudioFrom(listOf(EditedMediaItem.Builder(audio).setRemoveVideo(true).build())))
            }
            progress("Encoding MP4")
            val composition = Composition.Builder(sequences).build()
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine { continuation ->
                    val transformer = Transformer.Builder(context).setAudioMimeType(MimeTypes.AUDIO_AAC).setVideoMimeType(MimeTypes.VIDEO_H264)
                        .addListener(object : Transformer.Listener {
                            override fun onCompleted(composition: Composition, exportResult: ExportResult) { continuation.resume(true) }
                            override fun onError(composition: Composition, result: ExportResult, exception: ExportException) {
                                android.util.Log.e("FaceLapse", "MP4 export failed", exception)
                                continuation.resume(false)
                            }
                        }).build()
                    transformer.start(composition, outputFile.path)
                    continuation.invokeOnCancellation {
                        android.os.Handler(transformer.applicationLooper).post { transformer.cancel() }
                    }
                }
            }
        } finally { dir.deleteRecursively() }
    }
}
