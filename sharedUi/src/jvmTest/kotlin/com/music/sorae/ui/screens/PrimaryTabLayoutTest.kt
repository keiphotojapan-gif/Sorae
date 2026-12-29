package com.music.sorae.ui.screens

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PrimaryTabLayoutTest {
    @Test fun moodColumnsFitSmallPhonesAndLargerWindows() {
        assertEquals(1, PrimaryTabLayout.moodColumns(280.dp))
        assertEquals(2, PrimaryTabLayout.moodColumns(320.dp))
        assertEquals(2, PrimaryTabLayout.moodColumns(360.dp))
        assertEquals(2, PrimaryTabLayout.moodColumns(448.dp))
        assertEquals(3, PrimaryTabLayout.moodColumns(600.dp))
        assertEquals(5, PrimaryTabLayout.moodColumns(840.dp))
        assertEquals(6, PrimaryTabLayout.moodColumns(1400.dp))
    }

    @Test fun stationColumnsGrowOneStepAtATime() {
        assertEquals(2, PrimaryTabLayout.stationColumns(280.dp))
        assertEquals(3, PrimaryTabLayout.stationColumns(328.dp))
        assertEquals(4, PrimaryTabLayout.stationColumns(480.dp))
        assertEquals(5, PrimaryTabLayout.stationColumns(600.dp))
        assertEquals(6, PrimaryTabLayout.stationColumns(800.dp))
    }

    @Test fun largerTextReducesColumnCountWithoutLosingCards() {
        assertEquals(1, PrimaryTabLayout.moodColumns(360.dp, 1.5f))
        assertEquals(2, PrimaryTabLayout.stationColumns(340.dp, 1.5f))
        assertTrue(PrimaryTabLayout.stationColumns(340.dp, 2f) >= 1)
        assertEquals(1, PrimaryTabLayout.columns(0.dp, 100.dp, 6))
    }

    @Test fun calculatedGridNeverOverflowsItsAvailableWidth() {
        for (width in 180..1000 step 10) {
            val available = width.dp
            val count = PrimaryTabLayout.stationColumns(available)
            val card = (available - PrimaryTabLayout.gridGap * (count - 1)) / count
            assertTrue(card > 0.dp)
            assertTrue(count in 1..6)
            if (count > 1) assertTrue(card >= PrimaryTabLayout.stationMinimumWidth)
        }
    }
}
