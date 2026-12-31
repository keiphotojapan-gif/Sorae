/*
 * AndroidLiquidGlass (Backdrop) 2.0.2, Kyant0, Apache-2.0.
 * Source snapshot: 28df770f7a7b4e5aec58b3a27e4e242c72739625 (uploaded AndroidLiquidGlass-kmp archive).
 * Package relocated for the existing Sorae integration.
 */
package com.music.sorae.ui.components.backdrop.highlight

import androidx.annotation.FloatRange
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Immutable
data class Highlight(
    val width: Dp = 0.5f.dp,
    val blurRadius: Dp = width / 2f,
    @param:FloatRange(from = 0.0, to = 1.0) val alpha: Float = 1f,
    val style: HighlightStyle = HighlightStyle.Default
) {

    companion object {

        @Stable
        val Default: Highlight = Highlight()

        @Stable
        val Ambient: Highlight = Highlight(style = HighlightStyle.Ambient)

        @Stable
        val Plain: Highlight = Highlight(style = HighlightStyle.Plain)
    }
}
