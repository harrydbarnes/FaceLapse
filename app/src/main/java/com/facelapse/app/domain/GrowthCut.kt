package com.facelapse.app.domain

import com.facelapse.app.domain.model.Photo
import java.time.DayOfWeek
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs

enum class Interval(val label: String) { DAY("Day"), WEEK("Week"), MONTH("Month") }

data class Candidate(val photo: Photo, val edges: List<Int>, val quality: Double)

fun growthCut(frames: List<Candidate>, interval: Interval, reference: String?): List<String> {
    val guide = frames.firstOrNull { it.photo.id == reference }
    fun score(frame: Candidate): Double {
        if (guide == null) return frame.quality
        if (frame === guide) return Double.MAX_VALUE
        val distance = frame.edges.zip(guide.edges) { a, b -> abs(a - b) }.average()
        return frame.quality - distance / 45.0
    }
    return frames.filter { it.photo.isProcessed && it.photo.needsChoice != true }
        .sortedBy { it.photo.timestamp }
        .groupBy {
            val day = it.photo.timestamp.toLocalDate()
            when (interval) {
                Interval.DAY -> day
                Interval.WEEK -> day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                Interval.MONTH -> day.withDayOfMonth(1)
            }
        }.values.map { group -> group.maxBy { score(it) }.photo.id }
}

fun autoInterval(photos: List<Photo>): Interval {
    val days = photos.map { it.timestamp.toLocalDate() }.distinct()
    if (days.isEmpty()) return Interval.DAY
    val span = days.max().toEpochDay() - days.min().toEpochDay()
    return when {
        span >= 365 * 4 && days.size > 180 -> Interval.MONTH
        span >= 84 && days.size >= 24 -> Interval.WEEK
        else -> Interval.DAY
    }
}
