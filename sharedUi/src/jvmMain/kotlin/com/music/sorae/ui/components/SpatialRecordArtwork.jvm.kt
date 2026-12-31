package com.music.sorae.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap

@Composable
internal actual fun CrystalNativeLayer(
    texture: ImageBitmap?, format: SpatialMediaFormat, modifier: Modifier,
    hero: Boolean, content: @Composable (Modifier) -> Unit,
) { content(modifier) }
