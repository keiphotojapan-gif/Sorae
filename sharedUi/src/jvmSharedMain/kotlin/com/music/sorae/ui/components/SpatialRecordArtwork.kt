package com.music.sorae.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.music.sorae.ui.graphics.forPixelAccess
import com.music.sorae.ui.graphics.toImageBitmap
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImagePainter

/** One image request and one projected front on Android and desktop. */
@Composable
fun SpatialRecordArtwork(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    title: String = "",
    artist: String = "",
    enabled: Boolean = true,
    contentScale: ContentScale = ContentScale.Crop,
    onState: ((AsyncImagePainter.State) -> Unit)? = null,
    format: SpatialMediaFormat = SpatialMediaFormat.VINYL,
    frontOverlay: (@Composable BoxScope.() -> Unit)? = null,
    nativeHero: Boolean = false,
    nativeAllowed: Boolean = frontOverlay == null,
    playing: Boolean = false,
    artistCard: Boolean = false,
) {
    if (!enabled) {
        AsyncImage(model=model,contentDescription=contentDescription,modifier=modifier,
            contentScale=contentScale,onState={ onState?.invoke(it) })
        return
    }
    if (artistCard) {
        ArtistBusinessCard(model, title, artist, modifier, onState=onState, frontOverlay=frontOverlay)
        return
    }
    val context=LocalPlatformContext.current
    // Keep the caller's data, headers, cache keys and retry policy. Do not
    // force a 2048px decode for every visible thumbnail; Coil resolves size
    // from the actual layout. Disable image crossfade inside the solid sleeve.
    val request=remember(model,context,nativeAllowed) {
        val builder=if (model is ImageRequest) model.newBuilder() else ImageRequest.Builder(context).data(model)
        // Static or motion-fallback artwork is decoded once for the native scene.
        (if(nativeAllowed)builder.forPixelAccess() else builder).crossfade(false).build()
    }
    var texture by remember(request) { mutableStateOf<ImageBitmap?>(null) }
    val onImageState: (AsyncImagePainter.State) -> Unit = {
        if (nativeAllowed && it is AsyncImagePainter.State.Success) {
            texture=runCatching { it.result.image.toImageBitmap() }.getOrNull()
        } else if (it is AsyncImagePainter.State.Error) texture=null
        onState?.invoke(it)
    }
    CrystalNativeLayer(texture.takeIf { nativeAllowed && !playing },format,modifier,nativeHero) { layer ->
        if (frontOverlay == null) {
            AsyncImage(model=request,contentDescription=contentDescription,
                modifier=layer.recordSurface(texture=texture,format=format,revealOnVisible=!nativeHero,playing=playing),
                contentScale=contentScale,onState=onImageState)
        } else {
            // Keep the live player mounted; only the rendered material changes
            // when the video covers the disc. No video or playback restart.
            Box(layer.recordSurface(texture=texture,format=format,revealOnVisible=!nativeHero)) {
                AsyncImage(model=request,contentDescription=contentDescription,
                    modifier=Modifier.fillMaxSize(),contentScale=contentScale,onState=onImageState)
                frontOverlay()
            }
        }
    }
}

/** Motion artwork stays on the same projected disc to preserve live playback. */
@Composable
internal expect fun CrystalNativeLayer(
    texture: ImageBitmap?, format: SpatialMediaFormat, modifier: Modifier,
    hero: Boolean, content: @Composable (Modifier) -> Unit,
)
