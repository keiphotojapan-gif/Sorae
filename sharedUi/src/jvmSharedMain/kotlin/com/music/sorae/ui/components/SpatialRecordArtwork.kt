package com.music.sorae.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImagePainter

/** Only static artwork is handed to the native renderer. Video, Canvas and
 * AutoMix layers keep their existing compositors. All callers retain hit regions. */
@Composable
expect fun SpatialRecordArtwork(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    title: String = "",
    artist: String = "",
    enabled: Boolean = true,
    contentScale: ContentScale = ContentScale.Crop,
    onState: ((AsyncImagePainter.State) -> Unit)? = null,
)
