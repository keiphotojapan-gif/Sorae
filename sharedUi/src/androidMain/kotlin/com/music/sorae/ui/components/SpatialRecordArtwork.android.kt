package com.music.sorae.ui.components

import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.Image as CoilImage
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext

@Composable
internal fun ExperimentalFilamentRecordArtwork(
    model: Any?, contentDescription: String?, modifier: Modifier,
    title: String, artist: String, enabled: Boolean, contentScale: ContentScale,
    onState: ((AsyncImagePainter.State) -> Unit)?,
) {
    if (!enabled || model == null) {
        AsyncImage(model = model, contentDescription = contentDescription, modifier = modifier,
            contentScale = contentScale, onState = { onState?.invoke(it) })
        return
    }
    val context = LocalContext.current
    val quality = LocalSpatialQuality.current
    val pose = LocalRecordPose.current
    val selected = LocalRecordSelected.current
    val limit = when (quality) {
        SpatialQuality.ULTRA -> 2048
        SpatialQuality.BALANCED -> 1024
        SpatialQuality.LIGHT -> 512
    }
    val request = remember(model,context,limit) {
        val builder = if (model is ImageRequest) model.newBuilder() else ImageRequest.Builder(context)
            .data(if (model is ImageBitmap) model.asAndroidBitmap() else model)
        builder.allowHardware(false).size(limit).build()
    }
    key(request,title,artist,limit) {
        var decoded by remember { mutableStateOf<CoilImage?>(null) }
        val data by produceState<PreparedRecord?>(null,decoded,title,artist,limit) {
            value = null
            val source = decoded ?: return@produceState
            value = try {
                withContext(Dispatchers.Default) { buildRecordGlb(source.toBitmap(),title,artist,limit) }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { Log.w("SoraeSpatialRecord","Could not prepare artwork",e); null }
        }
        var size by remember { mutableStateOf(IntSize.Zero) }
        var image by remember { mutableStateOf<ImageBitmap?>(null) }
        var renderer by remember { mutableStateOf<FilamentRecordRenderer?>(null) }
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        // The source painter remains mounted for loading, retries and AutoMix callbacks.
        // Display exactly one of the original art and a completed native frame.
        Box(modifier.onSizeChanged { size = it }) {
            AsyncImage(model = request,contentDescription = if (image == null) contentDescription else null,
                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12))
                    .then(if (image != null) Modifier.suppressRecordSource() else Modifier),
                contentScale = contentScale,
                onState = {
                    onState?.invoke(it)
                    if (it is AsyncImagePainter.State.Success) decoded = it.result.image
                    else if (it is AsyncImagePainter.State.Error) decoded = null
                })
            image?.let { native ->
                Image(native,contentDescription = contentDescription,contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize().drawBehind {
                        val center = Offset(size.width*.5f,size.height*.91f)
                        drawOval(Brush.radialGradient(listOf(Color.Black.copy(alpha=.20f),Color.Transparent),
                            center=center,radius=size.width*.44f),
                            topLeft=Offset(size.width*.10f,size.height*.86f),
                            size=Size(size.width*.80f,size.height*.10f))
                    })
            }
        }
        val prepared = data
        if (prepared != null && size.width > 0 && size.height > 0) {
            DisposableEffect(prepared,lifecycle) {
                image = null
                val instance = try {
                    FilamentRecordRenderer({ bitmap -> image = bitmap.asImageBitmap() },{ image = null })
                } catch (e: Exception) {
                    Log.w("SoraeSpatialRecord","Offscreen initialization failed",e); null
                } catch (e: LinkageError) {
                    Log.w("SoraeSpatialRecord","Native ABI unavailable",e); null
                }
                renderer = instance
                val observer = LifecycleEventObserver { _,_ ->
                    instance?.setActive(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
                }
                instance?.setActive(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
                lifecycle.addObserver(observer)
                instance?.resize(size.width,size.height,quality)
                instance?.setRecord(prepared)
                onDispose {
                    lifecycle.removeObserver(observer)
                    instance?.release()
                    renderer = null
                    image = null
                }
            }
            LaunchedEffect(renderer,size,quality) { renderer?.resize(size.width,size.height,quality) }
            LaunchedEffect(renderer,pose,selected) {
                snapshotFlow { pose() to selected() }.collect { (p,chosen) -> renderer?.setMotion(p,chosen) }
            }
        }
    }
}

/** Suppress only the painter draw; do not cancel its request or change its measurement. */
private fun Modifier.suppressRecordSource(): Modifier =
    this.then(Modifier.drawWithContent {})
