package com.music.sorae.ui.replay

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import java.io.File
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal const val STORY_VIDEO_DURATION_MS=6000L
internal const val STORY_VIDEO_FPS=30
private const val VIDEO_WIDTH=720
private const val VIDEO_HEIGHT=1280

/** Visual-only loop. Never extracts or includes streaming music, provider video,
 * credentials or playback history. Uses the same scene as the PNG preview. */
@androidx.annotation.OptIn(UnstableApi::class)
internal suspend fun exportSpatialStoryVideo(context: Context,scene: SpatialStoryScene): File? {
    val folder=File(context.cacheDir,"shared").apply { mkdirs() }
    val files=withContext(Dispatchers.IO) {
        // Keep recently handed-off files readable by receiving apps.
        folder.listFiles()?.filter { it.name.startsWith("story-motion-") &&
            System.currentTimeMillis()-it.lastModified()>24*60*60*1000L }?.forEach { it.delete() }
        val input=File.createTempFile("story-motion-input-",".png",folder)
        val output=File.createTempFile("story-motion-",".mp4",folder)
        output.delete()
        input to output
    }
    val (input,output)=files
    var success=false
    try {
        withContext(Dispatchers.Default) {
            val bitmap=Bitmap.createBitmap(VIDEO_WIDTH,VIDEO_HEIGHT,Bitmap.Config.ARGB_8888)
            try {
                scene.render(bitmap)
                input.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) }
            } finally { bitmap.recycle() }
        }
        val overlay=object: BitmapOverlay() {
            private val frame=Bitmap.createBitmap(VIDEO_WIDTH,VIDEO_HEIGHT,Bitmap.Config.ARGB_8888)
            override fun getBitmap(presentationTimeUs: Long): Bitmap {
                scene.render(frame,(presentationTimeUs/(STORY_VIDEO_DURATION_MS*1000f)).coerceIn(0f,1f))
                return frame
            }
        }
        val item=EditedMediaItem.Builder(MediaItem.Builder()
            .setUri(Uri.fromFile(input)).setMimeType(MimeTypes.IMAGE_PNG)
            .setImageDurationMs(STORY_VIDEO_DURATION_MS).build())
            .setFrameRate(STORY_VIDEO_FPS).build()
        val composition=Composition.Builder(listOf(EditedMediaItemSequence.Builder(item).build()))
            .setEffects(Effects(emptyList(),listOf(OverlayEffect(listOf(overlay))))).build()
        success=withTimeoutOrNull(180_000L) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine<Boolean> { cont ->
                    val transformer=Transformer.Builder(context).setVideoMimeType(MimeTypes.VIDEO_H264)
                        .addListener(object: Transformer.Listener {
                            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                                if(cont.isActive)cont.resume(true)
                            }
                            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                                if(cont.isActive)cont.resume(false)
                            }
                        }).build()
                    cont.invokeOnCancellation {
                        Handler(Looper.getMainLooper()).post { transformer.cancel(); output.delete();input.delete() }
                    }
                    try { if(cont.isActive)transformer.start(composition,output.path) }
                    catch (_: Exception) { transformer.cancel();if(cont.isActive)cont.resume(false) }
                }
            }
        } == true && output.isFile && output.length()>0L
        return output.takeIf { success }
    } catch(e: CancellationException) { throw e }
    catch(_: Exception) { return null }
    finally { input.delete();if(!success)output.delete() }
}
