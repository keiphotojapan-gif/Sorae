package com.music.sorae.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.sorae.ui.components.PAGE_GUTTER

/** Layout-only metrics shared by the primary music tabs. No color or material tokens. */
internal object PrimaryTabLayout {
    val titleTop = 4.dp
    val titleBottom = 16.dp
    val titleGap = 6.dp
    val sectionBottom = 20.dp
    val shelfGap = 12.dp
    val controlGap = 8.dp
    val minimumTouchHeight = 48.dp
    val gridGap = 12.dp
    val moodMinimumWidth = 138.dp
    val stationMinimumWidth = 100.dp

    /** Input is the usable row width after its outer gutters. */
    fun columns(available: Dp, minimumWidth: Dp, maxColumns: Int): Int {
        require(maxColumns >= 1 && minimumWidth > 0.dp)
        if (!available.value.isFinite()) return maxColumns
        return ((available.coerceAtLeast(0.dp) + gridGap) / (minimumWidth + gridGap))
            .toInt().coerceIn(1, maxColumns)
    }

    /**
     * Keep artwork and text readable when the user increases system font size.
     * Larger labels get fewer cards across rather than being squeezed into
     * the standard-size grid. Standard font scales keep the regular layout.
     */
    fun moodColumns(pageWidth: Dp, fontScale: Float = 1f): Int =
        columns(pageWidth - PAGE_GUTTER * 2, moodMinimumWidth * fontScale.coerceAtLeast(1f), 6)

    fun stationColumns(rowWidth: Dp, fontScale: Float = 1f): Int =
        columns(rowWidth, stationMinimumWidth * fontScale.coerceAtLeast(1f), 6)
}

@Composable
internal fun primaryTabTitleStyle(): TextStyle =
    MaterialTheme.typography.displayLarge.copy(fontSize = 32.sp, lineHeight = 38.sp)

@Composable
internal fun PrimaryTabHeading(title: String, modifier: Modifier = Modifier) {
    Text(
        text = title,
        style = primaryTabTitleStyle(),
        color = MaterialTheme.colorScheme.onBackground,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.fillMaxWidth()
            .padding(start = PAGE_GUTTER, end = PAGE_GUTTER,
                top = PrimaryTabLayout.titleTop, bottom = PrimaryTabLayout.titleBottom)
            .semantics { heading() },
    )
}
