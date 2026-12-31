/*
 * AndroidLiquidGlass (Backdrop) 2.0.2, Kyant0, Apache-2.0.
 * Source snapshot: 28df770f7a7b4e5aec58b3a27e4e242c72739625 (uploaded AndroidLiquidGlass-kmp archive).
 * Package relocated for the existing Sorae integration.
 */
package com.music.sorae.ui.components.backdrop.effects

import androidx.annotation.FloatRange
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import com.music.sorae.ui.components.backdrop.BackdropEffectScope
import com.music.sorae.ui.components.backdrop.isRenderEffectSupported

fun BackdropEffectScope.blur(
    @FloatRange(from = 0.0) radius: Float,
    edgeTreatment: TileMode = TileMode.Clamp
) {
    if (!isRenderEffectSupported()) return
    if (radius <= 0f) return

    if (edgeTreatment != TileMode.Clamp || renderEffect != null) {
        if (radius > padding) {
            padding = radius
        }
    }

    renderEffect =
        BlurEffect(
            renderEffect,
            radius,
            radius,
            edgeTreatment
        )
}
