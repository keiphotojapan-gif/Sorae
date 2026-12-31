package com.music.sorae.ui.components

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.SystemClock
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.unit.IntSize
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** No Filament classes are instantiated in this process. The projected scene
 * stays mounted before, during and after remote rendering. */
internal object CrystalRemoteRenderer {
    class Request(val source:ImageBitmap,val format:SpatialMediaFormat,val size:IntSize,
        val pose:Float,val selected:Boolean,val progress:Float,val priority:Int,val deliver:(Bitmap?)->Unit) {
        val token=UUID.randomUUID().toString()
        val cancelled=AtomicBoolean(false)
        var readyAt=0L
    }
    private val main=Handler(Looper.getMainLooper())
    private val io by lazy { Executors.newSingleThreadExecutor { r -> Thread(r,"SoraeCrystalIPC") } }
    private val queue=ArrayList<Request>()
    private var active:Request?=null
    private var context:Context?=null
    private var connection:ServiceConnection?=null
    private var remote:Messenger?=null
    private var disabled=false
    private var inputReady=false
    private var sent=false
    private var cleaning=false
    private val start=Runnable { next() }
    private val idle=Runnable { if(active==null&&queue.isEmpty())disconnect() }
    private val timeout=Runnable { disable() }
    private val reply=Messenger(Handler(Looper.getMainLooper()) { message ->
        if(message.what==CrystalIpc.RESULT)onResult(message.data)
        true
    })

    /** All public calls originate on Compose's main thread. */
    fun request(ctx:Context,request:Request):()->Unit {
        if(disabled){request.deliver(null);return {}}
        context=ctx.applicationContext
        request.readyAt=SystemClock.uptimeMillis()+650L
        queue.removeAll{it.cancelled.get()}
        queue.add(request)
        if(queue.size>6) {
            val drop=queue.minWithOrNull(compareBy<Request>{it.priority}.thenByDescending{it.readyAt})
            if(drop!=null){queue.remove(drop);if(!drop.cancelled.get())drop.deliver(null)}
        }
        schedule()
        return {
            request.cancelled.set(true)
            queue.remove(request)
            // Never destroy/recreate a native asset mid-flight. A cancelled
            // reply is ignored; only after its completion can the next run.
            schedule()
        }
    }
    private fun schedule() {
        main.removeCallbacks(start)
        main.removeCallbacks(idle)
        queue.removeAll{it.cancelled.get()}
        if(disabled||active!=null)return
        if(queue.isEmpty()){main.postDelayed(idle,8000L);return}
        main.postDelayed(start,(queue.minOf{it.readyAt}-SystemClock.uptimeMillis()).coerceAtLeast(0L))
    }
    private fun next() {
        if(disabled||active!=null)return
        val ctx=context ?: return
        val now=SystemClock.uptimeMillis()
        val request=queue.filter{!it.cancelled.get()&&it.readyAt<=now}
            .maxWithOrNull(compareBy<Request>{it.priority}.thenByDescending{it.readyAt})
        if(request==null){schedule();return}
        queue.remove(request);active=request;inputReady=false;sent=false
        main.removeCallbacks(timeout);main.postDelayed(timeout,CrystalIpc.TIMEOUT_MS)
        val sweep=!cleaning
        cleaning=true
        io.execute {
            val ok=try {
                val folder=CrystalIpc.folder(ctx).apply{mkdirs()}
                if(sweep)folder.listFiles()?.filter{System.currentTimeMillis()-it.lastModified()>3_600_000L}?.forEach{it.delete()}
                val source=request.source.asAndroidBitmap()
                val f=minOf(1f,CrystalIpc.LIMIT.toFloat()/maxOf(source.width,source.height))
                val scaled=if(f<1f)Bitmap.createScaledBitmap(source,(source.width*f).toInt().coerceAtLeast(1),
                    (source.height*f).toInt().coerceAtLeast(1),true)else source
                val software=if(scaled.config==Bitmap.Config.HARDWARE)
                    checkNotNull(scaled.copy(Bitmap.Config.ARGB_8888,false))else scaled
                try {
                    !request.cancelled.get() && CrystalIpc.input(ctx,request.token).outputStream().use{
                        software.compress(Bitmap.CompressFormat.PNG,100,it)
                    }
                } finally {
                    if(software!==scaled)software.recycle()
                    if(scaled!==source)scaled.recycle()
                }
            } catch(e:Exception){false} catch(e:OutOfMemoryError){false}
            main.post {
                if(active!==request){cleanup(ctx,request);return@post}
                if(!ok||request.cancelled.get()){complete(request,null);return@post}
                inputReady=true
                connect(ctx)
                sendIfReady()
            }
        }
    }
    private fun connect(ctx:Context) {
        if(connection!=null)return
        val c=object:ServiceConnection {
            override fun onServiceConnected(name:ComponentName,binder:IBinder) {
                if(connection!==this)return
                remote=Messenger(binder);sendIfReady()
            }
            override fun onServiceDisconnected(name:ComponentName) {
                if(connection===this)disable()
            }
            override fun onBindingDied(name:ComponentName) {
                if(connection===this)disable()
            }
            override fun onNullBinding(name:ComponentName) {
                if(connection===this)disable()
            }
        }
        connection=c
        try {
            if(!ctx.bindService(Intent(ctx,CrystalRenderService::class.java),c,Context.BIND_AUTO_CREATE))disable()
        } catch(e:Exception){disable()}
    }
    private fun sendIfReady() {
        val r=active ?: return
        val endpoint=remote ?: return
        if(!inputReady||sent||disabled)return
        if(r.cancelled.get()){complete(r,null);return}
        val factor=minOf(1f,CrystalIpc.LIMIT.toFloat()/maxOf(r.size.width,r.size.height).coerceAtLeast(1))
        sent=true
        try {
            endpoint.send(Message.obtain(null,CrystalIpc.RENDER).apply {
                replyTo=reply
                data=Bundle().apply {
                    putString("token",r.token);putString("format",r.format.name)
                    putInt("width",(r.size.width*factor).toInt().coerceAtLeast(1))
                    putInt("height",(r.size.height*factor).toInt().coerceAtLeast(1))
                    putFloat("pose",r.pose);putBoolean("selected",r.selected);putFloat("progress",r.progress)
                }
            })
        } catch(e:Exception){disable()}
    }
    private fun onResult(data:Bundle) {
        val r=active ?: return
        if(data.getString("token")!=r.token)return
        if(!data.getBoolean("ok")){disable();return}
        val ctx=context ?: return
        if(r.cancelled.get()){complete(r,null);return}
        io.execute {
            val bitmap=try {
                if(r.cancelled.get())null else BitmapFactory.decodeFile(CrystalIpc.output(ctx,r.token).path)
            } catch(e:Exception){null} catch(e:OutOfMemoryError){null}
            main.post {
                if(active!==r||disabled){bitmap?.recycle();cleanup(ctx,r);return@post}
                complete(r,bitmap)
            }
        }
    }
    private fun cleanup(ctx:Context,r:Request) {
        io.execute {
            CrystalIpc.input(ctx,r.token).delete()
            CrystalIpc.output(ctx,r.token).delete()
        }
    }
    private fun complete(r:Request,bitmap:Bitmap?) {
        if(active!==r){bitmap?.recycle();return}
        active=null;inputReady=false;sent=false
        main.removeCallbacks(timeout)
        context?.let{cleanup(it,r)}
        if(!r.cancelled.get())r.deliver(bitmap)else bitmap?.recycle()
        schedule()
    }
    private fun disconnect() {
        val old=connection;connection=null;remote=null
        if(old!=null)runCatching{context?.unbindService(old)}
    }
    /** No automatic rebind after a native crash in this UI session. */
    private fun disable() {
        if(disabled)return
        disabled=true
        main.removeCallbacks(timeout);main.removeCallbacks(start);main.removeCallbacks(idle)
        val current=active;active=null
        disconnect()
        if(current!=null){
            context?.let{cleanup(it,current)}
            if(!current.cancelled.get())current.deliver(null)
        }
        val remaining=queue.toList();queue.clear()
        remaining.filter{!it.cancelled.get()}.forEach{it.deliver(null)}
    }
}
