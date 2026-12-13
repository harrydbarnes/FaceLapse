package com.facelapse.app.domain

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private const val RATE = 24000
private data class Note(val start: Long, val key: Int, val gain: Float)

// Form phrases on the cut points. Long holds can carry extra accompaniment.
internal fun accents(holds: List<Long>, pulse: Int): List<Long> {
    if (holds.isEmpty()) return emptyList()
    val beats = mutableListOf(0L)
    var time = 0L
    for (i in 1 until holds.size) {
        time += holds[i - 1]
        if (i == holds.lastIndex || time - beats.last() >= pulse * .82) {
            if (i == holds.lastIndex && beats.size > 1 && time - beats.last() < pulse * .55) {
                beats.removeAt(beats.lastIndex)
            }
            beats.add(time)
        }
    }
    return beats
}

private fun compose(holds: List<Long>, piano: Piano): List<Note> {
    val melody = when (piano) {
        Piano.FIRST -> listOf(76, 79, 81, 79, 74, 76, 79, 74, 72, 76, 79, 81, 77, 76, 72, 74)
        Piano.STEPS -> listOf(72, 76, 79, 81, 79, 76, 74, 77, 81, 79, 74, 71)
        Piano.DUSK -> listOf(69, 72, 76, 79, 77, 72, 69, 67, 64, 67, 72, 76, 74, 71, 67, 62)
    }
    val roots = when (piano) {
        Piano.FIRST -> listOf(48, 43, 45, 41)
        Piano.STEPS -> listOf(48, 45, 38, 43)
        Piano.DUSK -> listOf(45, 41, 48, 43)
    }
    val metre = if (piano == Piano.STEPS) 3 else 4
    val beats = accents(holds, piano.pulse)
    val notes = mutableListOf<Note>()
    beats.forEachIndexed { i, t ->
        val last = i == beats.lastIndex
        val root = if (last) 48 else roots[(i / metre) % roots.size]
        val volume = (.72 + .28 * sin(PI * t / maxOf(1L, beats.last()))).toFloat()
        if (last || i % metre == 0) {
            notes.add(Note(t, root, volume * .77f))
            notes.add(Note(t + 32, root + 7, volume * .42f))
        }
        notes.add(Note(t, if (last) 72 else melody[i % melody.size], volume))
        if (last) {
            notes.add(Note(t + 17, 64, .48f))
            notes.add(Note(t + 39, 67, .36f))
        } else {
            val gap = beats[i + 1] - t
            val steps = (gap / piano.pulse).toInt().coerceAtLeast(1)
            for (j in 0 until steps) {
                notes.add(Note(t + (2 * j + 1) * gap / (2 * steps), root + if (j % 2 == 0) 12 else 19, volume * .31f))
            }
        }
    }
    return notes.sortedBy { it.start }
}

// Cache a short struck-string sound per pitch. Higher partials decay faster.
// Recurrence avoids evaluating trigonometric functions for every sample.
private fun voice(key: Int): FloatArray {
    val hz = 440.0 * 2.0.pow((key - 69) / 12.0)
    val samples = FloatArray(RATE * 3)
    val weights = doubleArrayOf(1.0, .48, .21, .11, .065, .04, .022)
    for ((index, weight) in weights.withIndex()) {
        val n = index + 1
        val omega = 2 * PI * hz * n * sqrt(1 + .00014 * n * n) / RATE
        val decay = exp(-(1.4 + .54 * index + hz / 1200) / RATE)
        val a = 2 * cos(omega) * decay
        val b = decay * decay
        var prev = 0.0
        var value = sin(omega) * weight
        for (i in samples.indices) {
            samples[i] += value.toFloat()
            val next = a * value - b * prev
            prev = value
            value = next
        }
    }
    for (i in samples.indices) samples[i] *= minOf(1f, i / 110f, (samples.size - i) / 1200f)
    return samples
}

suspend fun writeScore(file: File, holds: List<Long>, piano: Piano) {
    val total = holds.sum() * (RATE / 1000)
    require(total in 1L..((Int.MAX_VALUE - 44) / 2).toLong())
    val bytes = (total * 2).toInt()
    val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray()).putInt(36 + bytes).put("WAVEfmt ".toByteArray())
        putInt(16).putShort(1).putShort(1).putInt(RATE).putInt(RATE * 2)
        putShort(2).putShort(16).put("data".toByteArray()).putInt(bytes)
    }
    val notes = compose(holds, piano)
    val bank = mutableMapOf<Int, FloatArray>()
    val mixed = FloatArray(4096)
    val pcm = ByteBuffer.allocate(mixed.size * 2).order(ByteOrder.LITTLE_ENDIAN)
    val echo = FloatArray(RATE * 137 / 1000)
    var first = 0
    file.outputStream().buffered().use { out ->
        out.write(header.array())
        var offset = 0L
        while (offset < total) {
            currentCoroutineContext().ensureActive()
            mixed.fill(0f)
            val size = minOf(mixed.size.toLong(), total - offset).toInt()
            while (first < notes.size && notes[first].start * 24 + RATE * 3 <= offset) first++
            for (j in first until notes.size) {
                val note = notes[j]
                val start = (note.start * 24 - offset).toInt()
                if (start >= size) break
                val sound = bank.getOrPut(note.key) { voice(note.key) }
                for (i in maxOf(0, start) until minOf(size, start + sound.size)) {
                    mixed[i] += sound[i - start] * note.gain
                }
            }
            pcm.clear()
            for (i in 0 until size) {
                val slot = ((offset + i) % echo.size).toInt()
                val x = mixed[i] + echo[slot] * .16f
                echo[slot] = x
                val fade = minOf(1f, (total - offset - i).toFloat() / minOf(total / 3, RATE.toLong()))
                pcm.putShort((x * 12500f * fade / (1 + .27f * abs(x))).toInt().coerceIn(-32767, 32767).toShort())
            }
            out.write(pcm.array(), 0, size * 2)
            offset += size
        }
    }
}
