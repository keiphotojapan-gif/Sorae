package com.music.sorae.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/** A platform's glass material, used without coupling shared screens to Android shaders. */
interface ContentGlassMaterial {
    @Composable fun rim(shape: CornerBasedShape): Modifier
    @Composable fun panel(shape: CornerBasedShape, fallback: Color): Modifier
    @Composable fun ArtworkFrame(
        modifier: Modifier, live: Boolean,
        artwork: @Composable BoxScope.() -> Unit,
        overlay: @Composable BoxScope.() -> Unit,
    )
}

private object PlainContentGlass : ContentGlassMaterial {
    @Composable override fun rim(shape: CornerBasedShape): Modifier = Modifier
    @Composable override fun panel(shape: CornerBasedShape, fallback: Color): Modifier =
        Modifier.background(fallback, shape)
    @Composable override fun ArtworkFrame(
        modifier: Modifier, live: Boolean,
        artwork: @Composable BoxScope.() -> Unit, overlay: @Composable BoxScope.() -> Unit,
    ) {
        Box(modifier) { artwork(); overlay() }
    }
}

val LocalContentGlassMaterial = staticCompositionLocalOf<ContentGlassMaterial> { PlainContentGlass }
val LocalArtworkOverlayGlass = staticCompositionLocalOf<@Composable (CornerBasedShape) -> Modifier> { { Modifier } }

@Composable
fun Modifier.contentGlassRim(shape: CornerBasedShape): Modifier =
    then(LocalContentGlassMaterial.current.rim(shape))

@Composable
fun Modifier.contentGlassPanel(shape: CornerBasedShape, fallback: Color): Modifier =
    then(LocalContentGlassMaterial.current.panel(shape, fallback))

@Composable
fun Modifier.artworkOverlayGlass(shape: CornerBasedShape): Modifier =
    then(LocalArtworkOverlayGlass.current(shape))

@Composable
fun GlassArtworkFrame(
    modifier: Modifier,
    live: Boolean,
    artwork: @Composable BoxScope.() -> Unit,
    overlay: @Composable BoxScope.() -> Unit,
) = LocalContentGlassMaterial.current.ArtworkFrame(modifier, live, artwork, overlay)
