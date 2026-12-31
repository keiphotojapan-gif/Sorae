package com.music.sorae.ui.components

import android.graphics.Bitmap
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * A single, thread-confined Filament scene. Creation, uploads, readbacks,
 * synchronization and destruction never run on Compose's main thread.
 * Requests are conflated BEFORE decoding/preparing a disc. No global bitmap
 * cache retains covers after their screen disappears.
 */
private object CrystalNativePool {
    class Request(val source: ImageBitmap,val format: SpatialMediaFormat,
        val size: IntSize,val pose: Float,val selected: Boolean,val deliver: (Bitmap?)->Unit)
    private val main=Handler(Looper.getMainLooper())
    private val latest=AtomicReference<Request?>(null)
    private val unavailable=AtomicBoolean(false)
    private val worker by lazy {
        val thread=HandlerThread("SoraeCrystalGL").apply { start() }
        Handler(thread.looper)
    }
    // Accessed only by the dedicated GL looper.
    private var renderer: FilamentRecordRenderer?=null
    private var running: Request?=null
    private val retire=Runnable {
        if(latest.get()==null) {
            val r=renderer;renderer=null;running=null
            runCatching { r?.release() }.onFailure {Log.w("SoraeCrystal","Native release",it)}
        }
    }
    private val stop=Runnable {
        if(latest.get()==null) {
            running=null
            runCatching {renderer?.setActive(false)}
            worker.removeCallbacks(retire)
            worker.postDelayed(retire,8000L)
        }
    }
    private val timeout=Runnable {
        running?.let { request ->
            Log.w("SoraeCrystal","Native snapshot timed out")
            finish(request,null,disable=true)
        }
    }
    private val start=Runnable { renderLatest() }

    fun request(request: Request): ()->Unit {
        if(unavailable.get()) { request.deliver(null);return {} }
        latest.set(request)
        worker.removeCallbacks(start)
        worker.removeCallbacks(stop)
        worker.removeCallbacks(retire)
        // The next item is not prepared until its layout has settled.
        worker.postDelayed(start,550L)
        return {
            if(latest.compareAndSet(request,null)) {
                worker.removeCallbacks(start)
                worker.post(stop)
            }
        }
    }

    private fun finish(request: Request,bitmap: Bitmap?,disable: Boolean=false) {
        if(running!==request)return
        running=null
        worker.removeCallbacks(timeout)
        if(disable)unavailable.set(true)
        // Callback comes after readback completion, not while its buffer is in use.
        runCatching { renderer?.setActive(false) }
        renderer?.discardCompletedPreparation()
        if(latest.compareAndSet(request,null)) {
            main.post { request.deliver(bitmap) }
        }
        worker.removeCallbacks(retire)
        if(latest.get()==null)worker.postDelayed(retire,if(disable)0L else 8000L)
    }

    private fun renderLatest() {
        val request=latest.get() ?: return
        if(running===request)return
        worker.removeCallbacks(timeout)
        running=request
        try {
            renderer?.setActive(false)
            if(unavailable.get()){finish(request,null);return}
            val source=request.source.asAndroidBitmap()
            val software=if(source.config==Bitmap.Config.HARDWARE)
                checkNotNull(source.copy(Bitmap.Config.ARGB_8888,false)) else source
            val prepared=try {
                buildRecordGlb(software,"","",CrystalSpec.MAX_TEXTURE,request.format)
            } finally {if(software!==source)software.recycle()}
            if(latest.get()!==request) {finish(request,null);return}
            val r=renderer?.takeIf {it.usable()} ?: FilamentRecordRenderer({},{}).also {renderer=it}
            r.callbacks({ frame -> finish(request,frame) },{finish(request,null,disable=true)})
            r.resize(request.size.width,request.size.height,SpatialQuality.ULTRA)
            if(running!==request)return
            r.setRecord(prepared)
            if(running!==request)return
            r.setMotionImmediate(request.pose,request.selected)
            r.setActive(true)
            worker.postDelayed(timeout,8000L)
        } catch(e: Exception) {
            Log.w("SoraeCrystal","Native snapshot failed",e);finish(request,null,disable=true)
        } catch(e: LinkageError) {
            Log.w("SoraeCrystal","Native renderer unavailable",e);finish(request,null,disable=true)
        } catch(e: OutOfMemoryError) {
            Log.w("SoraeCrystal","Native snapshot memory exhausted",e);finish(request,null,disable=true)
        }
    }
}

/**
 * Stability boundary: scrollable shelves, search results and detail pages
 * keep the same high-detail projected crystal. Only an explicitly requested,
 * stationary player hero can use a native snapshot. There is no selectable
 * lower quality and no plain-art fallback.
 */
@Composable
internal actual fun CrystalNativeLayer(
    texture: ImageBitmap?, format: SpatialMediaFormat, modifier: Modifier,
    hero: Boolean, content: @Composable (Modifier) -> Unit,
) {
    if(!hero) {content(modifier);return}
    val selected=LocalRecordSelected.current
    val pose=LocalRecordPose.current
    val isSelected by remember(selected){derivedStateOf {selected()}}
    val currentPose by remember(pose){derivedStateOf {pose()}}
    var visible by remember{mutableStateOf(false)}
    var measured by remember{mutableStateOf(IntSize.Zero)}
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    var foreground by remember(lifecycle){mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))}
    DisposableEffect(lifecycle) {
        val observer=LifecycleEventObserver { _,_ ->
            foreground=lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycle.addObserver(observer)
        onDispose{lifecycle.removeObserver(observer)}
    }
    val eligible=visible&&foreground&&measured.width>1&&measured.height>1&&texture!=null
    var image by remember(texture,format,measured,currentPose,isSelected,eligible) {
        mutableStateOf<Bitmap?>(null)
    }
    DisposableEffect(texture,format,measured,currentPose,isSelected,eligible) {
        val source=texture
        var mounted=true
        val cancel=if(eligible&&source!=null) CrystalNativePool.request(
            CrystalNativePool.Request(source,format,measured,currentPose,isSelected) {
                if(mounted)image=it
            }
        ) else ({})
        onDispose {mounted=false;cancel()}
    }
    val frame=image.takeIf{eligible}
    Box(modifier.onSizeChanged{measured=it}.onGloballyPositioned{
        val b=it.boundsInWindow();visible=b.width>1f&&b.height>1f
    }) {
        content(Modifier.fillMaxSize().drawWithContent{if(frame==null)drawContent()})
        if(frame!=null) {
            Image(frame.asImageBitmap(),contentDescription=null,contentScale=ContentScale.FillBounds,
                modifier=Modifier.fillMaxSize().drawBehind {
                    val p=RecordProjection.fit(size.width,size.height,recordYaw(currentPose),RecordSpec.PITCH,
                        if(isSelected)1f else 0f,format)
                    val floor=p.point(RecordVec(0f,-.5f,0f)).y.coerceIn(size.height*.55f,size.height*.92f)
                    val sw=p.scale*format.width
                    drawOval(Brush.radialGradient(listOf(Color.Black.copy(alpha=.35f),Color.Transparent),
                        center=Offset(p.centerX,floor),radius=(sw*.56f).coerceAtLeast(1f)),
                        topLeft=Offset(p.centerX-sw*.58f,floor-size.height*.05f),size=Size(sw*1.16f,size.height*.125f))
                })
        }
    }
}
