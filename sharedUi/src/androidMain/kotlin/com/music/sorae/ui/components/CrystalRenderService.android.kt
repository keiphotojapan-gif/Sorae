package com.music.sorae.ui.components

import android.app.Application
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import java.io.File

/** Application.onCreate must not start the music stack in the renderer process. */
fun isCrystalRenderProcess(): Boolean {
    val name = if (Build.VERSION.SDK_INT >= 28) Application.getProcessName()
        else runCatching { File("/proc/self/cmdline").readText().substringBefore('\u0000') }.getOrDefault("")
    return name.endsWith(":crystal")
}

internal object CrystalIpc {
    const val RENDER = 1
    const val RESULT = 2
    const val LIMIT = 2048
    const val TIMEOUT_MS = 25_000L
    private val tokenPattern = Regex("[a-f0-9-]{36}")
    fun valid(token: String) = tokenPattern.matches(token)
    fun folder(context: Context) = File(context.cacheDir, "crystal-ipc")
    fun input(context: Context,token: String) = File(folder(context), "$token.in.png")
    fun output(context: Context,token: String) = File(folder(context), "$token.out.png")
}

/**
 * Private service in :crystal, not the music/UI process. Every native call,
 * including GL initialization, upload, readback and destruction, is confined
 * to one looper. A fatal driver abort kills this service, not the player.
 * Binder messages contain only scalar parameters and a random cache token.
 */
class CrystalRenderService : Service() {
    private lateinit var thread: HandlerThread
    private lateinit var gl: Handler
    private lateinit var endpoint: Messenger
    private var renderer: FilamentRecordRenderer? = null
    private class Work(val token:String,val reply:Messenger)
    private var active: Work? = null
    private var stopping=false
    private val timeout=Runnable { active?.let { finish(it,null) } }

    override fun onCreate() {
        super.onCreate()
        thread=HandlerThread("SoraeCrystalGL").apply { start() }
        gl=Handler(thread.looper) { message ->
            if(message.what==CrystalIpc.RENDER)receive(message)
            true
        }
        endpoint=Messenger(gl)
    }
    override fun onBind(intent:Intent):IBinder=endpoint.binder

    private fun send(work:Work,ok:Boolean) {
        runCatching {
            work.reply.send(Message.obtain(null,CrystalIpc.RESULT).apply {
                data=Bundle().apply { putString("token",work.token);putBoolean("ok",ok) }
            })
        }
    }
    private fun receive(message:Message) {
        val reply=message.replyTo ?: return
        val args=message.data
        val token=args.getString("token") ?: return
        if(!CrystalIpc.valid(token))return
        val work=Work(token,reply)
        if(stopping||active!=null){send(work,false);return}
        active=work
        try {
            val w=args.getInt("width");val h=args.getInt("height")
            val pose=args.getFloat("pose");val progress=args.getFloat("progress")
            require(w in 1..CrystalIpc.LIMIT && h in 1..CrystalIpc.LIMIT)
            require(pose.isFinite()&&progress.isFinite())
            val format=SpatialMediaFormat.valueOf(checkNotNull(args.getString("format")))
            val file=CrystalIpc.input(this,token)
            val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
            BitmapFactory.decodeFile(file.path,bounds)
            require(bounds.outWidth in 1..CrystalIpc.LIMIT && bounds.outHeight in 1..CrystalIpc.LIMIT)
            val source=checkNotNull(BitmapFactory.decodeFile(file.path,BitmapFactory.Options().apply {
                inPreferredConfig=Bitmap.Config.ARGB_8888
            }))
            val prepared=try { buildRecordGlb(source,"","",CrystalSpec.MAX_TEXTURE,format) }
                finally { source.recycle() }
            val old=renderer
            val r=old?.takeIf{it.usable()} ?: run {
                old?.release()
                FilamentRecordRenderer({},{}).also{renderer=it}
            }
            r.callbacks({bitmap -> finish(work,bitmap)},{finish(work,null)})
            r.resize(w,h,SpatialQuality.ULTRA)
            if(active!==work)return
            r.setRecord(prepared)
            if(active!==work)return
            r.setMotionImmediate(pose,args.getBoolean("selected"),progress)
            r.setActive(true)
            if(active===work)gl.postDelayed(timeout,15_000L)
        } catch(e:Exception) { finish(work,null) }
        catch(e:LinkageError) { finish(work,null) }
        catch(e:OutOfMemoryError) { finish(work,null) }
    }
    private fun finish(work:Work,bitmap:Bitmap?) {
        if(active!==work){bitmap?.recycle();return}
        active=null
        gl.removeCallbacks(timeout)
        var ok=false
        try {
            renderer?.setActive(false)
            renderer?.discardCompletedPreparation()
            if(bitmap!=null) {
                val out=CrystalIpc.output(this,work.token)
                ok=out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
                if(!ok)out.delete()
            }
        } catch(e:Exception) { ok=false }
        catch(e:OutOfMemoryError) { ok=false }
        finally { bitmap?.recycle() }
        send(work,ok)
        // A failed native scene is not reused. Client will stop requesting it.
        if(!ok) {
            val old=renderer;renderer=null
            runCatching {old?.release()}
        }
    }
    override fun onDestroy() {
        gl.post {
            stopping=true
            gl.removeCallbacks(timeout)
            active?.let{send(it,false)}
            active=null
            val old=renderer;renderer=null
            runCatching { old?.release() }
            thread.quitSafely()
        }
        super.onDestroy()
    }
}
