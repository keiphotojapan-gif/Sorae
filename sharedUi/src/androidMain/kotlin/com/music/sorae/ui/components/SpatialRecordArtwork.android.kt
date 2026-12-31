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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Path
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.sorae.ui.player.PlayerSettings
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

/**
 * A single, thread-confined Filament scene. Creation, uploads, readbacks,
 * synchronization and destruction never run on Compose's main thread.
 * Requests are conflated BEFORE decoding/preparing a disc. No global bitmap
 * cache retains covers after their screen disappears.
 */
private object CrystalNativePool {
    class Request(val source: ImageBitmap,val format: SpatialMediaFormat,
        val size: IntSize,val pose: Float,val selected: Boolean,val progress: Float,
        val priority: Int,val deliver: (Bitmap?)->Unit) {
        val cancelled=AtomicBoolean(false)
        var readyAt=0L
    }
    private val main=Handler(Looper.getMainLooper())
    private val unavailable=AtomicBoolean(false)
    private val worker by lazy {
        val thread=HandlerThread("SoraeCrystalGL").apply { start() }
        Handler(thread.looper)
    }
    // Worker-confined queue and renderer. Visible central/hero cards outrank
    // other static cards, but each stable card may obtain its own snapshot.
    // Nothing retains a bitmap after the corresponding composition leaves.
    private val queue=ArrayList<Request>()
    private var renderer: FilamentRecordRenderer?=null
    private var running: Request?=null
    private var startQueued=false
    private val retire=Runnable {
        if(running==null&&queue.isEmpty()) {
            val r=renderer;renderer=null
            runCatching { r?.release() }.onFailure {Log.w("SoraeCrystal","Native release",it)}
        }
    }
    private val timeout=Runnable {
        running?.let { request ->
            Log.w("SoraeCrystal","Native snapshot timed out")
            finish(request,null,disable=true)
        }
    }
    private val start=Runnable {
        startQueued=false
        renderNext()
    }

    fun request(request: Request): ()->Unit {
        if(unavailable.get()) { request.deliver(null);return {} }
        worker.post {
            if(request.cancelled.get())return@post
            if(unavailable.get()) {publish(request,null);return@post}
            request.readyAt=android.os.SystemClock.uptimeMillis()+550L
            queue.removeAll { it.cancelled.get() }
            queue.add(request)
            // Bounded pending work: no backlog of covers scrolled offscreen.
            if(queue.size>8) {
                val drop=queue.minWithOrNull(compareBy<Request>{it.priority}.thenByDescending{it.readyAt})
                if(drop!=null){queue.remove(drop);publish(drop,null)}
            }
            scheduleNext()
        }
        return {
            request.cancelled.set(true)
            worker.post {
                queue.remove(request)
                if(running===request) {
                    running=null
                    worker.removeCallbacks(timeout)
                    runCatching {renderer?.setActive(false)}
                    renderer?.discardCompletedPreparation()
                }
                scheduleNext()
            }
        }
    }
    private fun publish(request:Request,bitmap:Bitmap?) {
        main.post { if(!request.cancelled.get())request.deliver(bitmap) }
    }
    private fun scheduleNext() {
        worker.removeCallbacks(retire)
        queue.removeAll{it.cancelled.get()}
        if(running!=null)return
        if(startQueued){worker.removeCallbacks(start);startQueued=false}
        if(queue.isEmpty()||unavailable.get()) {
            worker.postDelayed(retire,if(unavailable.get())0L else 8000L)
            return
        }
        val now=android.os.SystemClock.uptimeMillis()
        val delay=(queue.minOf{it.readyAt}-now).coerceAtLeast(0L)
        startQueued=true
        worker.postDelayed(start,delay)
    }
    private fun finish(request:Request,bitmap:Bitmap?,disable:Boolean=false) {
        if(running!==request)return
        running=null
        worker.removeCallbacks(timeout)
        if(disable)unavailable.set(true)
        runCatching {renderer?.setActive(false)}
        renderer?.discardCompletedPreparation()
        publish(request,bitmap)
        if(disable) {
            queue.forEach {publish(it,null)}
            queue.clear()
        }
        scheduleNext()
    }
    private fun renderNext() {
        if(running!=null)return
        queue.removeAll{it.cancelled.get()}
        val now=android.os.SystemClock.uptimeMillis()
        val request=queue.filter{it.readyAt<=now}
            .maxWithOrNull(compareBy<Request>{it.priority}.thenByDescending{it.readyAt})
        if(request==null){scheduleNext();return}
        queue.remove(request)
        running=request
        try {
            if(unavailable.get()){finish(request,null);return}
            val source=request.source.asAndroidBitmap()
            val software=if(source.config==Bitmap.Config.HARDWARE)
                checkNotNull(source.copy(Bitmap.Config.ARGB_8888,false)) else source
            val prepared=try {
                buildRecordGlb(software,"","",CrystalSpec.MAX_TEXTURE,request.format)
            } finally {if(software!==source)software.recycle()}
            if(request.cancelled.get()) {finish(request,null);return}
            val old=renderer
            val r=old?.takeIf{it.usable()} ?: run {
                old?.release()
                FilamentRecordRenderer({},{}).also{renderer=it}
            }
            r.callbacks({frame -> finish(request,frame)},{finish(request,null,disable=true)})
            r.resize(request.size.width,request.size.height,SpatialQuality.ULTRA)
            if(running!==request)return
            r.setRecord(prepared)
            if(running!==request)return
            r.setMotionImmediate(request.pose,request.selected,request.progress)
            r.setActive(true)
            worker.postDelayed(timeout,8000L)
        } catch(e:Exception) {
            Log.w("SoraeCrystal","Native snapshot failed",e);finish(request,null,disable=true)
        } catch(e:LinkageError) {
            Log.w("SoraeCrystal","Native renderer unavailable",e);finish(request,null,disable=true)
        } catch(e:OutOfMemoryError) {
            Log.w("SoraeCrystal","Native snapshot memory exhausted",e);finish(request,null,disable=true)
        }
    }
}

/** Filament is the settled static artwork path; keep the existing projected
 * crystal while the card scrolls, reveals its disc, plays live artwork or
 * waits for the one native worker. No quality switch or flat placeholder. */
@Composable
internal actual fun CrystalNativeLayer(
    texture: ImageBitmap?, format: SpatialMediaFormat, modifier: Modifier,
    hero: Boolean, content: @Composable (Modifier) -> Unit,
) {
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
    val reduceMotion by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    val progress=if(reduceMotion)0f else if(isSelected)1f else if(hero)0f else CrystalOptics.VISIBLE_EXTRACTION
    val eligible=visible&&foreground&&measured.width>1&&measured.height>1&&texture!=null
    var image by remember(texture,format,measured,currentPose,isSelected,progress,eligible) {
        mutableStateOf<Bitmap?>(null)
    }
    DisposableEffect(texture,format,measured,currentPose,isSelected,progress,eligible) {
        val source=texture
        var mounted=true
        val cancel=if(eligible&&source!=null) CrystalNativePool.request(
            CrystalNativePool.Request(source,format,measured,currentPose,isSelected,progress,if(hero)2 else if(isSelected)1 else 0) {
                if(mounted)image=it
            }
        ) else ({})
        onDispose {mounted=false;cancel()}
    }
    val frame=image.takeIf{eligible}
    Box(modifier.onSizeChanged{measured=it}.onGloballyPositioned{
        val b=it.boundsInWindow();visible=CrystalOptics.visible(visible,CrystalOptics.fraction(b.width,b.height,it.size.width,it.size.height))
    }) {
        content(Modifier.fillMaxSize().drawWithContent{if(frame==null)drawContent()})
        if(frame!=null) {
            Image(frame.asImageBitmap(),contentDescription=null,contentScale=ContentScale.FillBounds,
                modifier=Modifier.fillMaxSize().drawWithCache {
                    val p=RecordProjection.fit(size.width,size.height,recordYaw(currentPose),RecordSpec.PITCH,progress,format)
                    val paths=crystalShadowLayers(p,format,progress).map { patch ->
                        Path().apply {
                            val first=patch.points.first()
                            moveTo(first.x,first.y)
                            patch.points.drop(1).forEach { lineTo(it.x,it.y) }
                            close()
                        } to patch.alpha
                    }
                    onDrawBehind { paths.forEach { (outline,alpha) -> drawPath(outline,Color.Black.copy(alpha=alpha)) } }
                })
        }
    }
}
