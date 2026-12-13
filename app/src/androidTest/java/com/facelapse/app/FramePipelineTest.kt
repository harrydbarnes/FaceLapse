package com.facelapse.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.facelapse.app.domain.FaceDetectorHelper
import com.facelapse.app.domain.ImageLoader
import com.facelapse.app.domain.VideoGenerator
import com.facelapse.app.domain.model.Photo
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDateTime

@RunWith(AndroidJUnit4::class)
class FramePipelineTest {
    @Test fun portraitGroupAndEmptyFrameRenderToPlayableMp4() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val dir = kotlin.io.path.createTempDirectory(context.cacheDir.toPath(), "frame-test").toFile()
        try {
            val source = instrumentation.context.assets.open("astronaut.jpg").use { BitmapFactory.decodeStream(it) }
            fun save(bitmap: Bitmap, name: String): File = File(dir, name).apply {
                outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 94, it)) }
            }
            val group = Bitmap.createBitmap(source.width * 2, source.height, Bitmap.Config.ARGB_8888)
            Canvas(group).apply { drawBitmap(source, 0f, 0f, null); drawBitmap(source, source.width.toFloat(), 0f, null) }
            val files = listOf(save(source, "portrait.jpg"), save(group, "group.jpg"), save(group.apply { eraseColor(Color.BLUE) }, "blank.jpg"))
            ExifInterface(files.last()).apply { setAttribute(ExifInterface.TAG_ORIENTATION, "6"); saveAttributes() }
            val loader = ImageLoader(context)
            val detector = FaceDetectorHelper(context, loader)
            val faces = files.map { detector.detectFaces(Uri.fromFile(it)) }
            assertEquals(1, faces[0].faces.size)
            assertNotNull(faces[0].faces.single().eyes)
            assertEquals(2, faces[1].faces.size)
            assertTrue(faces[2].faces.isEmpty())
            assertTrue(faces[2].height > faces[2].width)
            val photos = files.mapIndexed { i, file ->
                val detected = faces[i].faces.maxByOrNull { it.boundingBox.left }
                val box = detected?.boundingBox
                val eyes = detected?.eyes
                Photo("p$i", "test", Uri.fromFile(file).toString(), LocalDateTime.of(2025, 1, 1, 12, 0).plusDays(i.toLong()),
                    i, box != null, box?.left?.toFloat(), box?.top?.toFloat(), box?.width()?.toFloat(), box?.height()?.toFloat(), 0, eyes?.x, eyes?.y, eyes?.span, eyes?.tilt)
            }
            val video = File(dir, "result.mp4")
            val generator = VideoGenerator(context, loader)
            assertTrue(generator.generateVideo(photos, video, true, 40, "EEE dd.MM.yyyy", 2f, 320, 320, null, .4f, smooth = true, piano = com.facelapse.app.domain.Piano.FIRST) {})
            val reader = MediaMetadataRetriever()
            try {
                reader.setDataSource(video.path)
                assertEquals("yes", reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO))
                assertEquals("320", reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH))
                val duration = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
                assertTrue("duration=$duration", duration in 1450..1550)
                assertNotNull(reader.getFrameAtTime(1_100_000, MediaMetadataRetriever.OPTION_CLOSEST))
            } finally { reader.release() }
        } finally { dir.deleteRecursively() }
        Unit
    }
}
