package com.music.sorae.ui.components

import android.util.Log
import android.widget.FrameLayout
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import coil3.Image as CoilImage
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer

@Composable
actual fun SpatialRecordArtwork(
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
    val limit = when (quality) {
        SpatialQuality.ULTRA -> 2048
        SpatialQuality.BALANCED -> 1024
        SpatialQuality.LIGHT -> 512
    }
    val request = remember(model, context, limit) {
        val builder = if (model is ImageRequest) model.newBuilder() else ImageRequest.Builder(context).data(model)
        builder.allowHardware(false).size(limit).build()
    }
    // Do not carry a previous album's native frame across a new request.
    key(request, title, artist, limit) {
    var decoded by remember(request) { mutableStateOf<CoilImage?>(null) }
    val glb by produceState<ByteBuffer?>(null, decoded, title, artist, limit) {
        value = null
        val image = decoded ?: return@produceState
        value = try {
            withContext(Dispatchers.Default) { buildRecordGlb(image.toBitmap(), title, artist, limit) }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { Log.w("SoraeSpatialRecord", "Could not prepare artwork", e); null }
    }
    var ready by remember(glb) { mutableStateOf(false) }
    Box(modifier) {
        AsyncImage(model = request, contentDescription = contentDescription,
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = if (ready) 0f else 1f }
                .clip(RoundedCornerShape(12)),
            contentScale = contentScale,
            onState = {
                onState?.invoke(it)
                if (it is AsyncImagePainter.State.Success) decoded = it.result.image
                else if (it is AsyncImagePainter.State.Error) decoded = null
            })
        glb?.let { buffer ->
            AndroidView(
                modifier = Modifier.fillMaxSize().drawBehind {
                    if (ready) {
                        val center = Offset(size.width * .5f, size.height * .91f)
                        drawOval(Brush.radialGradient(listOf(Color.Black.copy(alpha = .20f), Color.Transparent),
                            center = center, radius = size.width * .44f),
                            topLeft = Offset(size.width * .10f, size.height * .86f),
                            size = Size(size.width * .80f, size.height * .10f))
                    }
                },
                factory = { ctx ->
                    FrameLayout(ctx).apply {
                        try {
                            addView(FilamentRecordView(ctx) { ready = it },
                                FrameLayout.LayoutParams(-1, -1))
                        } catch (e: Exception) {
                            Log.w("SoraeSpatialRecord", "Filament initialization failed", e)
                            ready = false
                        } catch (e: LinkageError) {
                            Log.w("SoraeSpatialRecord", "Filament unavailable on this ABI", e)
                            ready = false
                        }
                    }
                },
                update = { host ->
                    (host.getChildAt(0) as? FilamentRecordView)?.apply {
                        setRecord(buffer, quality)
                        setPose(pose())
                    }
                },
                onRelease = { host -> (host.getChildAt(0) as? FilamentRecordView)?.release() },
            )
        }
    }
    }
}
