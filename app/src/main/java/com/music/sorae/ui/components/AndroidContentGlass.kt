package com.music.sorae.ui.components

import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.sorae.data.settings.AppSettings
import com.music.sorae.ui.components.backdrop.backdrops.layerBackdrop
import com.music.sorae.ui.components.backdrop.backdrops.rememberLayerBackdrop

/** In-content glass must never sample the app layer that is recording it.
 * Artwork rims use the same directional highlight as navigation. A selected
 * card's small overlay samples its own independent artwork layer instead. */
object AndroidContentGlass : ContentGlassMaterial {
    @Composable override fun rim(shape: CornerBasedShape): Modifier =
        Modifier.liquidGlassRim(shape)

    @Composable override fun panel(shape: CornerBasedShape, fallback: Color): Modifier =
        Modifier.lightweightLiquidGlass(shape, fallback)

    @Composable override fun ArtworkFrame(
        modifier: Modifier, live: Boolean,
        artwork: @Composable BoxScope.() -> Unit, overlay: @Composable BoxScope.() -> Unit,
    ) {
        val enabled = LocalLiquidGlassEnabled.current && isGlassSupported()
        val reduceBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
        val capture = enabled && live && !reduceBlur
        val localBackdrop = rememberLayerBackdrop()
        // Do not switch composition branches around the artwork: canvas
        // playback and animated station phase survive changes of focus.
        Box(modifier) {
            Box(Modifier.matchParentSize().then(if (capture) Modifier.layerBackdrop(localBackdrop) else Modifier)) {
                artwork()
            }
            val glassFactory: @Composable (CornerBasedShape) -> Modifier = { shape ->
                // White artwork badges need the same dark translucent material
                // in both themes, even over a pale jacket.
                if (capture) Modifier.liquidGlass(shape, surfaceTint = Color.Black.copy(alpha = .48f))
                else if (enabled) Modifier.clip(shape).background(Color.Black.copy(alpha = .38f)).liquidGlassRim(shape)
                else Modifier
            }
            CompositionLocalProvider(LocalAppBackdrop provides localBackdrop, LocalArtworkOverlayGlass provides glassFactory) {
                overlay()
            }
        }
    }
}
