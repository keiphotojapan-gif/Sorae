package com.music.sorae.ui.components

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.LruCache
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** One native scene for the whole UI. Lease only after a card settles. */
private object CrystalNativePool {
    var owner by mutableStateOf<Any?>(null)
        private set
    var unavailable by mutableStateOf(false)
        private set
    private var instance: FilamentRecordRenderer?=null
    private val handler=Handler(Looper.getMainLooper())
    private val retire=Runnable {
        if(owner==null) {
            val r=instance;instance=null
            runCatching { r?.release() }
        }
    }
    fun acquire(token: Any,frame: (Bitmap)->Unit,failure: ()->Unit): FilamentRecordRenderer? {
        if(unavailable||owner!=null)return null
        handler.removeCallbacks(retire)
        owner=token
        return try {
            val r=instance?.takeIf{it.usable()} ?: FilamentRecordRenderer({},{}).also{instance=it}
            r.callbacks({ if(owner===token)frame(it) },{
                if(owner===token) {
                    unavailable=true
                    failure()
                }
            })
            r
        } catch(e: Exception) {
            owner=null;unavailable=true;Log.w("SoraeCrystal","Native renderer unavailable",e);null
        } catch(e: LinkageError) {
            owner=null;unavailable=true;Log.w("SoraeCrystal","Native renderer unavailable",e);null
        }
    }
    fun release(token: Any) {
        if(owner!==token)return
        instance?.callbacks({}, {})
        instance?.setActive(false)
        owner=null
        handler.removeCallbacks(retire)
        handler.postDelayed(retire,if(unavailable)0L else 1800L)
    }
}

/** Identity of exact decoded source, format, viewport and settled pose.
 * Account for the retained source as well as the rendered frame. */
private data class NativeFrameKey(val source: ImageBitmap,val format: SpatialMediaFormat,
    val size: IntSize,val pose: Float,val selected: Boolean)
private val frames=object:LruCache<NativeFrameKey,Bitmap>(48*1024*1024) {
    override fun sizeOf(key: NativeFrameKey,value: Bitmap): Int =
        (key.source.width.toLong()*key.source.height*4L+value.allocationByteCount).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
}

@Composable
internal actual fun CrystalNativeLayer(
    texture: ImageBitmap?, format: SpatialMediaFormat, modifier: Modifier,
    hero: Boolean, content: @Composable (Modifier) -> Unit,
) {
    val token=remember { Any() }
    val selected=LocalRecordSelected.current
    val pose=LocalRecordPose.current
    val isSelected by remember(selected){derivedStateOf { selected() }}
    val currentPose by remember(pose,selected,hero){derivedStateOf { if(hero||selected())pose() else 0f }}
    var visible by remember{mutableStateOf(false)}
    var measured by remember{mutableStateOf(IntSize.Zero)}
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    var foreground by remember(lifecycle){mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))}
    DisposableEffect(lifecycle) {
        val observer=LifecycleEventObserver { _,_ ->
            foreground=lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        }
        lifecycle.addObserver(observer)
        onDispose{lifecycle.removeObserver(observer)}
    }
    val eligible=(isSelected||hero)&&visible&&foreground&&!CrystalNativePool.unavailable&&
        measured.width>1&&measured.height>1&&texture!=null
    val key=if(eligible&&texture!=null) NativeFrameKey(texture,format,measured,currentPose,isSelected) else null
    var image by remember(key){mutableStateOf(key?.let { frames.get(it) })}
    val available=CrystalNativePool.owner==null||CrystalNativePool.owner===token
    // Keep the projection mounted during scrolling, loading and extraction.
    // Read only one validated native frame after the camera settles.
    LaunchedEffect(key,available) {
        val request=key ?: return@LaunchedEffect
        if(image!=null||!available)return@LaunchedEffect
        delay(450L)
        if(CrystalNativePool.owner!=null&&CrystalNativePool.owner!==token)return@LaunchedEffect
        val prepared=try {
            withContext(Dispatchers.Default){
                val source=request.source.asAndroidBitmap()
                val software=if(source.config==Bitmap.Config.HARDWARE)
                    checkNotNull(source.copy(Bitmap.Config.ARGB_8888,false)) else source
                try {buildRecordGlb(software,"","",CrystalSpec.MAX_TEXTURE,request.format)}
                finally {if(software!==source)software.recycle()}
            }
        } catch(e: CancellationException){throw e}
        catch(e: Exception){Log.w("SoraeCrystal","Texture preparation failed",e);return@LaunchedEffect}
        var completed=false
        val renderer=CrystalNativePool.acquire(token,{ bitmap ->
            if(!completed) {
                frames.put(request,bitmap)
                image=bitmap
                completed=true
            }
        },{completed=true}) ?: return@LaunchedEffect
        try {
            renderer.resize(request.size.width,request.size.height,SpatialQuality.ULTRA)
            renderer.setRecord(prepared)
            renderer.setMotionImmediate(request.pose,request.selected)
            renderer.setActive(true)
            val start=System.nanoTime()
            while(!completed&&System.nanoTime()-start<8_000_000_000L)delay(32L)
        } finally {CrystalNativePool.release(token)}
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
