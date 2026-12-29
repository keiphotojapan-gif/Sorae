package com.music.sorae.ui.screens

import androidx.compose.ui.unit.dp
import com.music.sorae.data.model.MoodGenre
import com.music.sorae.data.model.ShelfItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorialLayoutTest {
    private fun shelf(id: String, title: String = id) =
        ShelfItem(title, "", null, null, id)

    @Test fun everyCardSurvivesPagingIncludingDuplicatesAndShortLastPage() {
        for (count in 0..50) {
            val input = List(count) { it % 7 }
            val pages = EditorialLayout.pages(input)
            assertEquals(input, pages.flatten())
            assertTrue(pages.all { it.size in 1..3 })
        }
    }

    @Test fun rankingUsesOnlyActualSignalsAndPreservesUnmatchedOrder() {
        val input = listOf(shelf("a"), shelf("b"), shelf("c"), shelf("d"))
        assertEquals(input, EditorialTaste().rankShelf(input))
        val taste = EditorialTaste(ids = mapOf("c" to 300))
        assertEquals(listOf("c","a","b","d"), taste.rankShelf(input).map { it.browseId })
        assertEquals(input.toSet(), taste.rankShelf(input).toSet())
    }

    @Test fun pinsAlwaysWinAndRetainTheirExplicitOrder() {
        val input = listOf(shelf("a"), shelf("b"), shelf("c"), shelf("d"))
        val taste = EditorialTaste(ids = mapOf("a" to 1000, "b" to 900))
        assertEquals(listOf("d","c","a","b"),
            taste.rankShelf(input, pinned = listOf("d","c")).map { it.browseId })
    }

    @Test fun moodsUseExactRecommendationParamsAndRealGenreNames() {
        val rock = MoodGenre("Rock", "rock", "r")
        val jazz = MoodGenre("Jazz", "jazz", "j")
        val relax = MoodGenre("Relax", "relax", "m")
        val pop = MoodGenre("J-Pop", "pop", "p")
        val input = listOf(rock, jazz, relax, pop)
        val taste = EditorialTaste(genres = mapOf("jazz" to 90, "jpop" to 80), moodParams = setOf("m"))
        assertEquals(listOf(relax,jazz,pop,rock), taste.rankGenres(input))
        assertEquals(input, EditorialTaste().rankGenres(input))
        assertEquals("jpop", EditorialTaste.normalize("J-Pop"))
        assertEquals("日本語", EditorialTaste.normalize("日 本 語"))
    }

    @Test fun layoutsRespectUsableWidthAndLargeText() {
        assertEquals(1.dp, EditorialLayout.coverWidth(0.dp))
        assertEquals(328.dp, EditorialLayout.coverWidth(360.dp))
        assertEquals(400.dp, EditorialLayout.coverWidth(1000.dp))
        assertEquals(560.dp, EditorialLayout.pageWidth(1000.dp))
        assertTrue(EditorialLayout.split(328.dp, 1f, 3))
        assertFalse(EditorialLayout.split(288.dp, 1f, 3))
        assertFalse(EditorialLayout.split(328.dp, 1.5f, 3))
        assertFalse(EditorialLayout.split(328.dp, 1f, 2))
    }

    @Test fun snapOnlyNearChapterBoundaryNeverAcrossLists() {
        assertEquals(20, EditorialLayout.snapDistance(listOf(-80,20,190), 64))
        assertEquals(-14, EditorialLayout.snapDistance(listOf(-14,50), 64))
        assertNull(EditorialLayout.snapDistance(listOf(-400,250), 64))
        assertNull(EditorialLayout.snapDistance(emptyList(), 64))
        assertNull(EditorialLayout.snapDistance(listOf(0,50), 64))
    }
}
