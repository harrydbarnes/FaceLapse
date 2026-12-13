package com.facelapse.app.domain

import kotlin.math.*

enum class Pace(val title: String, val lift: Double, val power: Int, val bookend: Int) {
    STEADY("Steady", 0.0, 1, 0),
    GENTLE("Gentle rise", 1.8, 2, 700),
    BALLAD("Ballad", 4.0, 3, 1400),
    RUSH("Time flies", 8.0, 5, 2000);

    // The speed slider sets the fastest part of the film.
    fun holds(count: Int, fps: Float, gif: Boolean = false): List<Long> {
        val base = 1000.0 / fps.coerceIn(.25f, 10f)
        return List(count) { i ->
            val edge = if (count < 2) 1.0 else abs(2.0 * i / (count - 1) - 1.0)
            val ms = base * (1 + lift * edge.pow(power))
            val hold = maxOf(ms, when (i) {
                count - 1 -> bookend * 1.3
                0 -> bookend.toDouble()
                else -> 0.0
            })
            if (gif) (hold / 10).roundToLong() * 10 else hold.roundToLong()
        }
    }
}

enum class Piano(val title: String, val description: String, val pulse: Int) {
    FIRST("First light", "Warm, spacious piano ballad", 540),
    STEPS("Little footsteps", "Bright, lilting waltz", 365),
    DUSK("Afterglow", "Quiet, reflective broken chords", 660)
}
