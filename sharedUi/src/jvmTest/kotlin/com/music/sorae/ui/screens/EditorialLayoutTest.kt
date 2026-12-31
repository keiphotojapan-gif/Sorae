package com.music.sorae.ui.screens

import com.music.sorae.ui.components.recordMesh
import com.music.sorae.ui.components.recordDiscMesh
import com.music.sorae.ui.components.recordDiscOffset
import com.music.sorae.ui.components.recordPerimeter
import com.music.sorae.ui.components.recordContour
import com.music.sorae.ui.components.recordYaw
import com.music.sorae.ui.components.RecordSpec
import com.music.sorae.ui.components.RecordProjection
import com.music.sorae.ui.components.RecordVec

import androidx.compose.ui.graphics.Color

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

    @Test fun stableRowKeysKeepEveryCardIncludingDuplicates() {
        for (count in 0..50) {
            val items = List(count) { shelf((it % 7).toString()) }
            val keys = shelfCardKeys(items)
            assertEquals(items.size, keys.size)
            assertEquals(keys.size, keys.toSet().size)
            assertEquals(keys, shelfCardKeys(items))
        }
    }

    @Test fun albumSpotlightPreservesEveryPreviewItemAndNeverPromotesPlaylists() {
        val items = listOf(shelf("a"), shelf("b"), shelf("a"))
        val taste = EditorialTaste(ids = mapOf("a" to 100))
        val (album, others) = EditorialLayout.albumPreview("Albums", items, taste)
        assertEquals(items, listOfNotNull(album) + others)
        assertEquals(items.first(), album)
        val (playlist, playlistItems) = EditorialLayout.albumPreview("Playlists", items, taste)
        assertNull(playlist)
        assertEquals(items, playlistItems)
        assertEquals(null to items, EditorialLayout.albumPreview("Albums", items, EditorialTaste()))
        assertEquals(null to emptyList<ShelfItem>(), EditorialLayout.albumPreview("Albums", emptyList(), taste))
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

    @Test fun foregroundArtworkIsBoundedIndependentlyOfBackground() {
        assertEquals(1.dp, EditorialLayout.coverWidth(0.dp))
        assertTrue(EditorialLayout.coverWidth(360.dp) < 250.dp)
        assertEquals(264.dp, EditorialLayout.coverWidth(1000.dp))
        assertEquals(1.dp, EditorialLayout.featureWidth(0.dp))
        assertTrue(EditorialLayout.featureWidth(328.dp) < 120.dp)
        assertEquals(136.dp, EditorialLayout.featureWidth(1000.dp))
    }

    @Test fun promotedSearchUsesOneCoverSizeAndOnlyArtistBleedsUnderChrome() {
        assertEquals(1.dp, EditorialLayout.searchCoverWidth(0.dp))
        assertEquals(280.dp, EditorialLayout.searchCoverWidth(800.dp))
        assertTrue(EditorialLayout.searchCoverWidth(328.dp) <= 328.dp)
        assertEquals(0.dp, EditorialLayout.searchResultInset(124.dp, true))
        assertEquals(124.dp, EditorialLayout.searchResultInset(124.dp, false))
        assertEquals(424.dp, EditorialLayout.searchHeroHeight(300.dp, 124.dp, true))
        assertEquals(300.dp, EditorialLayout.searchHeroHeight(300.dp, 124.dp, false))
    }

    @Test fun uniformTilesFitAvailableWidthAndDoNotGrowOnTablets() {
        for (width in 240..1200 step 10) {
            val tile = EditorialLayout.tileWidth(width.dp)
            assertTrue(tile > 0.dp)
            assertTrue(tile <= 150.dp)
            assertTrue(tile * 2 + EditorialLayout.gap + 32.dp <= width.dp)
        }
        assertEquals(150.dp, EditorialLayout.tileWidth(800.dp))
    }

    @Test fun onlyAlbumsWithListeningEvidenceEarnAFeature() {
        assertTrue(EditorialLayout.isFeatureAlbum("Albums", 1))
        assertTrue(EditorialLayout.isFeatureAlbum(" albums ", 500))
        assertFalse(EditorialLayout.isFeatureAlbum("Albums", 0))
        assertFalse(EditorialLayout.isFeatureAlbum("Playlists", 1000))
        assertFalse(EditorialLayout.isFeatureAlbum("Liked Music", 1000))
        assertFalse(EditorialLayout.isFeatureAlbum("On device", 1000))
    }

    @Test fun immersiveHeightUsesMeasuredViewportAndInsets() {
        assertEquals(552.dp, EditorialLayout.featureHeight(800.dp, 60.dp, 140.dp))
        assertEquals(482.dp, EditorialLayout.featureHeight(800.dp, 60.dp, 210.dp))
        assertEquals(220.dp, EditorialLayout.featureHeight(240.dp, 60.dp, 140.dp))
        assertEquals(0.dp, EditorialLayout.featureHeight(0.dp, 60.dp, 140.dp))
    }

    @Test fun flowKeysSurviveReorderAndDuplicateEntries() {
        val first = flowStableKeys(listOf("a", "b", "a"))
        val second = flowStableKeys(listOf("b", "a", "a"))
        assertEquals(first.toSet(), second.toSet())
        assertEquals(first[1], second[0])
        assertEquals(3, first.toSet().size)
        for (width in listOf(320, 412, 800)) {
            val cover = EditorialLayout.shelfFlowWidth(width.dp, 4, false)
            assertEquals(width.toFloat(), (cover + EditorialLayout.flowInset(width.dp, cover) * 2).value, .01f)
        }
    }

    @Test fun flowPerspectiveIsContinuousAndSymmetric() {
        assertEquals(0f, EditorialLayout.flowEase(0f), .001f)
        assertEquals(1f, EditorialLayout.flowEase(1f), .001f)
        assertEquals(0f, EditorialLayout.flowRotation(0f), .001f)
        assertEquals(56f, EditorialLayout.flowRotation(-1f), .001f)
        assertEquals(-56f, EditorialLayout.flowRotation(1f), .001f)
        for (n in 0..100) {
            val t = n / 100f
            assertEquals(EditorialLayout.flowEase(t), EditorialLayout.flowEase(-t), .001f)
            assertEquals(EditorialLayout.flowRotation(t), -EditorialLayout.flowRotation(-t), .001f)
        }
        assertTrue(kotlin.math.abs(EditorialLayout.flowRotation(.001f)) < .001f)
    }

    @Test fun artworkFocusFadesWhenShelfLeavesViewport() {
        assertEquals(1f, editorialFocusStrength(200f, 200f, 0f, 600f), .001f)
        assertEquals(0f, editorialFocusStrength(0f, 200f, 0f, 600f), .001f)
        assertEquals(.5f, editorialFocusStrength(100f, 200f, 0f, 600f), .001f)
        assertEquals(0f, editorialFocusStrength(200f, 200f, 600f, 600f), .001f)
        assertTrue(editorialFocusStrength(200f, 200f, 100f, 600f) <
            editorialFocusStrength(200f, 200f, 0f, 600f))
    }

    @Test fun nativeRecordMeshHasCorrectDimensionsAndJoinedBevels() {
        val mesh = recordMesh()
        val vertices = mesh.flatMap { it.vertices }
        assertEquals(RecordSpec.DEPTH, vertices.maxOf { it.z } - vertices.minOf { it.z }, .00001f)
        assertEquals(1f, vertices.maxOf { it.x } - vertices.minOf { it.x }, .00001f)
        assertEquals(1f, vertices.maxOf { it.y } - vertices.minOf { it.y }, .00001f)
        mesh.forEach { p ->
            assertTrue(p.indices.size % 3 == 0)
            assertTrue(p.indices.all { it in p.vertices.indices })
            p.vertices.forEach { v ->
                assertTrue(v.u in 0f..1.00001f && v.v in -.00001f..1.00001f)
                assertEquals(1f, v.nx*v.nx + v.ny*v.ny + v.nz*v.nz, .0001f)
            }
        }
        val front = mesh.first().vertices.drop(1)
        val back = mesh.last().vertices.drop(1)
        val band = mesh[1].vertices
        for (i in front.indices) {
            assertEquals(front[i].x, band[i].x, .00001f)
            assertEquals(front[i].y, band[i].y, .00001f)
            assertEquals(front[i].z, band[i].z, .00001f)
            val j = band.size - front.size - 1 + i
            assertEquals(back[i].x, band[j].x, .00001f)
            assertEquals(back[i].y, band[j].y, .00001f)
            assertEquals(back[i].z, band[j].z, .00001f)
        }
    }

    @Test fun nativeRecordUvAndPoseAreContinuous() {
        val u = recordPerimeter(recordContour())
        assertEquals(0f, u.first(), .00001f)
        assertEquals(1f, u.last(), .00001f)
        assertTrue(u.asList().zipWithNext().all { (a, b) -> b > a })
        assertEquals(24f, recordYaw(0f), .0001f)
        assertEquals(RecordSpec.YAW + 20f, recordYaw(0f, 100f), .0001f)
        assertTrue(kotlin.math.abs(recordYaw(.001f) - recordYaw(-.001f)) < .03f)
    }

    @Test fun vinylExtractionUsesFortyFivePercentOfDiameter() {
        val disk = recordDiscMesh()
        assertTrue(disk.indices.all { it in disk.vertices.indices })
        assertTrue(disk.vertices.all { it.u in 0f..1f && it.v in 0f..1f })
        assertEquals(0f, recordDiscOffset(0f), .0001f)
        val exposed = recordDiscOffset(1f) + RecordSpec.DISC_RADIUS - .5f
        assertEquals(.45f, exposed / (2f * RecordSpec.DISC_RADIUS), .0001f)
        assertTrue(recordDiscOffset(.5f) < recordDiscOffset(1f))
        assertTrue(RecordSpec.DEPTH > 2f * RecordSpec.DISC_HALF_DEPTH)
    }

    @Test fun projectedRecordFaceAndBandShareOnePerspective() {
        for (yaw in listOf(12f,24f,36f)) for (progress in listOf(0f,.5f,1f)) {
            val p=RecordProjection.fit(360f,360f,yaw,RecordSpec.PITCH,progress)
            val o=RecordVec(-.48f,.48f,RecordSpec.DEPTH/2f)
            val u=RecordVec(.96f/360f,0f,0f)
            val v=RecordVec(0f,-.96f/360f,0f)
            val m=p.plane(o,u,v)
            for (x in listOf(0f,180f,360f)) for (y in listOf(0f,180f,360f)) {
                val d=m[3]*x+m[7]*y+m[15]
                val q=p.point(o+u*x+v*y)
                assertEquals(q.x,(m[0]*x+m[4]*y+m[12])/d,.001f)
                assertEquals(q.y,(m[1]*x+m[5]*y+m[13])/d,.001f)
            }
            for (point in com.music.sorae.ui.components.recordContour()) {
                val q=p.point(RecordVec(point.x,point.y,RecordSpec.DEPTH/2f))
                assertTrue(q.x in 0f..360f && q.y in 0f..360f)
            }
            val outer=p.point(RecordVec(recordDiscOffset(progress)+RecordSpec.DISC_RADIUS,0f,0f))
            assertTrue(outer.x in 0f..360f)
        }
    }

    @Test fun sharedStackUsesPerspectiveDepthAndDimming() {
        assertEquals(1f,SpatialStackLayout.scale(0f),.0001f)
        assertEquals(1f,SpatialStackLayout.brightness(0f),.0001f)
        assertTrue(SpatialStackLayout.scale(1f)<.8f)
        assertEquals(SpatialStackLayout.scale(-1f),SpatialStackLayout.scale(1f),.0001f)
        assertEquals(0f,SpatialStackLayout.opacity(2f),.0001f)
        assertTrue(SpatialStackLayout.depth(1f)>SpatialStackLayout.depth(.5f))
    }

    @Test fun dvdAndVinylHaveDistinctGeometry() {
        val dvd=com.music.sorae.ui.components.SpatialMediaFormat.DVD
        val vinyl=com.music.sorae.ui.components.SpatialMediaFormat.VINYL
        assertTrue(dvd.width<vinyl.width && dvd.depth<vinyl.depth)
        assertEquals(.45f,(dvd.discOffset(1f)+dvd.discRadius-dvd.width/2)/(2*dvd.discRadius),.0001f)
    }

    @Test fun coverFlowCentersEndItemsAndLeavesNeighborRoom() {
        for (width in listOf(320, 360, 412, 600, 1000)) {
            val cover = EditorialLayout.flowCoverSize(width.dp, 500.dp, 5)
            val inset = EditorialLayout.flowInset(width.dp, cover)
            assertTrue(cover > 0.dp && cover <= 420.dp)
            assertEquals(width.toFloat(), (cover + inset * 2).value, .01f)
            assertTrue(inset > 6.dp)
        }
        assertEquals(0f, EditorialLayout.flowProgress(100f, 100f, 50f), .001f)
        assertEquals(-1f, EditorialLayout.flowProgress(0f, 100f, 50f), .001f)
        assertEquals(1f, EditorialLayout.flowProgress(200f, 100f, 50f), .001f)
        assertEquals(.5f, EditorialLayout.flowProgress(125f, 100f, 50f), .001f)
    }

    @Test fun heroTintReturnsToNativeThemeAsHeaderLeavesViewport() {
        assertEquals(1f, EditorialLayout.tintProgress(-30, 400), .001f)
        assertEquals(1f, EditorialLayout.tintProgress(0, 400), .001f)
        assertEquals(.5f, EditorialLayout.tintProgress(200, 400), .001f)
        assertEquals(0f, EditorialLayout.tintProgress(400, 400), .001f)
        assertEquals(0f, EditorialLayout.tintProgress(900, 400), .001f)
    }

    @Test fun heroLeadSpaceKeepsCoverNearUpperCenter() {
        val height = 500.dp
        val cover = EditorialLayout.flowCoverSize(360.dp, height, 5)
        val space = EditorialLayout.flowLeadSpace(height, cover)
        assertTrue(space >= 0.dp && space <= 64.dp)
        assertTrue(36.dp + space + cover / 2 < height / 2)
    }

    @Test fun foregroundFallsBackWhenArtworkColorsAreUnreadable() {
        val gray = Color(0xFF999999)
        assertEquals(Color.Black, readableEditorialColor(gray, Color.White, Color.Black))
        assertEquals(Color.Black, readableEditorialColor(gray, Color(0xFF777777), Color.White))
        assertTrue(editorialContrast(Color.Black, Color.White) >= 4.5f)
    }

    @Test fun compactShelvesNeverAcquireFeatureSnap() {
        assertTrue(EditorialLayout.isSnapFeature(EditorialLayout.chapterKey("top-picks")))
        assertTrue(EditorialLayout.isSnapFeature(EditorialLayout.chapterKey("radio:personal")))
        assertTrue(EditorialLayout.isSnapFeature(EditorialLayout.chapterKey("discover:genre")))
        assertFalse(EditorialLayout.isSnapFeature(EditorialLayout.chapterKey("radio:stations")))
        assertFalse(EditorialLayout.isSnapFeature(EditorialLayout.chapterKey("library:Albums")))
        assertFalse(EditorialLayout.isSnapFeature(42))
    }

    @Test fun highVelocityFlingsDoNotTriggerSecondarySnap() {
        assertTrue(EditorialLayout.shouldSnap(0f, 420f))
        assertTrue(EditorialLayout.shouldSnap(-300f, 420f))
        assertFalse(EditorialLayout.shouldSnap(421f, 420f))
        assertFalse(EditorialLayout.shouldSnap(-1200f, 420f))
    }

    @Test fun snapOnlyNearChapterBoundaryNeverAcrossLists() {
        assertEquals(20, EditorialLayout.snapDistance(listOf(-80,20,190), 24))
        assertEquals(-14, EditorialLayout.snapDistance(listOf(-14,50), 24))
        assertNull(EditorialLayout.snapDistance(listOf(-25,26), 24))
        assertNull(EditorialLayout.snapDistance(listOf(-400,250), 24))
        assertNull(EditorialLayout.snapDistance(emptyList(), 24))
        assertNull(EditorialLayout.snapDistance(listOf(0,50), 24))
    }
}
