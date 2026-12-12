package com.facelapse.app.domain

import com.facelapse.app.domain.model.Photo
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class GrowthCutTest {
    private fun shot(id: String, date: String, colour: Int = 0, score: Double = 1.0, aligned: Boolean = true) =
        Candidate(Photo(id, "project", "", LocalDate.parse(date).atStartOfDay(), 0,
            aligned, 0f, 0f, 100f, 100f, 0), listOf(colour), score)

    @Test fun weeksCrossYearsAndStartOnMonday() {
        val input = listOf(shot("next", "2026-01-05"), shot("best", "2025-12-31", score = 2.0),
            shot("second", "2026-01-04"), shot("missing", "2025-12-01", aligned = false))
        assertEquals(listOf("best", "next"), growthCut(input, Interval.WEEK, null))
        assertEquals(listOf("best", "second"), growthCut(input, Interval.MONTH, null))
    }

    @Test fun favouriteAnchorsItsDayAndGuidesOtherDays() {
        val input = listOf(shot("guide", "2025-06-28"), shot("other", "2025-06-28", 150, 2.0),
            shot("similar", "2025-07-01", 10), shot("bright", "2025-07-01", 200, 2.0))
        assertEquals(listOf("other", "bright"), growthCut(input, Interval.DAY, null))
        assertEquals(listOf("guide", "similar"), growthCut(input, Interval.DAY, "guide"))
    }

    @Test fun automaticEditLeavesUnconfirmedGroupsOut() {
        val solo = shot("solo", "2026-01-01")
        val group = solo.copy(photo = solo.photo.copy(id = "group", needsChoice = true), quality = 10.0)
        assertEquals(listOf("solo"), growthCut(listOf(group, solo), Interval.DAY, null))
        val photos = (0L..30L).map { solo.photo.copy(timestamp = solo.photo.timestamp.plusWeeks(it)) }
        assertEquals(Interval.WEEK, autoInterval(photos))
        assertEquals(Interval.DAY, autoInterval(photos.take(3)))
    }
}
