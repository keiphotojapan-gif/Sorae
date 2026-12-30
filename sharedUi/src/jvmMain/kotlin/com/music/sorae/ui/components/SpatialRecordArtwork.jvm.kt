package com.music.sorae.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter

@Composable
actual fun SpatialRecordArtwork(
    model: Any?, contentDescription: String?, modifier: Modifier,
    title: String, artist: String, enabled: Boolean, contentScale: ContentScale,
    onState: ((AsyncImagePainter.State) -> Unit)?,
) {
    AsyncImage(model = model, contentDescription = contentDescription,
        modifier = modifier, contentScale = contentScale,
        onState = { onState?.invoke(it) })
}
