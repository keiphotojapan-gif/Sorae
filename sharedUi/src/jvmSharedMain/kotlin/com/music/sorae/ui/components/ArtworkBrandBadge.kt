package com.music.sorae.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Identical Sorae mark and glass geometry on every branded sleeve.
 * Place in GlassArtworkFrame's overlay so refraction samples the artwork,
 * never the app's recording of the badge itself. */
@Composable
fun ArtworkBrandBadge(modifier: Modifier = Modifier, logoHeight: Dp = 15.dp) {
    val shape = remember { SquirclePillShape() }
    Box(modifier.artworkOverlayGlass(shape)
        .padding(horizontal = logoHeight * .53f, vertical = logoHeight * .40f),
        contentAlignment = Alignment.Center) {
        SoraeBrandLogo(
            modifier = Modifier.height(logoHeight).aspectRatio(730f / 484f),
        )
    }
}
