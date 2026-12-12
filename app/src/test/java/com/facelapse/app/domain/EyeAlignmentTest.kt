package com.facelapse.app.domain

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class EyeAlignmentTest {
    @Test fun reversedLandmarksGiveSameTransform() {
        val eyes = eyesFromPoints(450f, 490f, 550f, 510f, 250f)!!
        assertEquals(eyes, eyesFromPoints(550f, 510f, 450f, 490f, 250f))
        assertNull(eyesFromPoints(10f, 10f, 11f, 10f, 250f))
        assertNull(eyesFromPoints(0f, 0f, 10f, 100f, 250f))
    }

    @Test fun allOutputCornersStayInsideImage() {
        for (tilt in listOf(-.6f, 0f, .6f)) for (x in listOf(0f, 500f, 1000f)) {
            val p = placement(Eyes(x, 20f, 190f, tilt), 1000, 800, 1080, 1920, .4f)
            for (u in listOf(-540, 540)) for (v in listOf(-960, 960)) {
                assertTrue(p.x + (u * cos(tilt) - v * sin(tilt)) / p.scale in 0f..1000f)
                assertTrue(p.y + (u * sin(tilt) + v * cos(tilt)) / p.scale in 0f..800f)
            }
        }
    }
}
