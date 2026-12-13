package com.facelapse.app.domain

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class FilmTimingTest {
    @Test fun rampAndCadence() {
        for (pace in Pace.values()) {
            val holds = pace.holds(75, 10f)
            assertEquals(100L, holds[37])
            assertTrue(holds.take(38).zipWithNext().all { it.first >= it.second })
            assertTrue(holds.drop(37).zipWithNext().all { it.first <= it.second })
            if (pace != Pace.STEADY) assertTrue(holds.last() > holds[37])
            val starts = holds.runningFold(0L, Long::plus).dropLast(1)
            for (piece in Piano.values()) {
                val beats = accents(holds, piece.pulse)
                assertEquals(starts.last(), beats.last())
                assertTrue(beats.all { it in starts })
            }
        }
    }

    @Test fun wavMatchesCutLength() = runBlocking {
        val file = File.createTempFile("film", ".wav")
        try {
            for (piece in Piano.values()) {
                val holds = Pace.BALLAD.holds(9, 8f)
                writeScore(file, holds, piece)
                assertEquals(44 + holds.sum() * 48, file.length())
                assertTrue(file.readBytes().drop(44).any { it.toInt() != 0 })
            }
        } finally { file.delete() }
        Unit
    }
}
