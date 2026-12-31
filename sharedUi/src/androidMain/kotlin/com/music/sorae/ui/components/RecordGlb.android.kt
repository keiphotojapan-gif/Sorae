package com.music.sorae.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.LinearGradient
import android.graphics.SweepGradient
import android.graphics.Shader
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

private fun array(vararg values: Any): JSONArray = JSONArray().apply { values.forEach { put(it) } }
private fun obj(vararg values: Pair<String, Any>): JSONObject =
    JSONObject().apply { values.forEach { (key, value) -> put(key, value) } }

internal data class RecordSignal(val contrast: Float, val chroma: Float, val coverage: Float)
internal data class PreparedRecord(val format: SpatialMediaFormat, val glb: ByteBuffer, val signal: RecordSignal, val pixels: ByteBuffer, val side: Int)

/** Sample the actual cover/frame, not a placeholder flag from the resource loader. */
internal fun recordSignal(bitmap: Bitmap, frame: Boolean = false): RecordSignal {
    var low = 1f
    var high = 0f
    var chroma = 0f
    var count = 0
    var total = 0
    for (y in 0..15) for (x in 0..15) {
        val u = if (frame) .23f + .44f * x / 15f else .12f + .76f * x / 15f
        val v = .18f + .64f * y / 15f
        val c = bitmap.getPixel((u * (bitmap.width - 1)).toInt(), (v * (bitmap.height - 1)).toInt())
        total++
        if (Color.alpha(c) < 180) continue
        val r = Color.red(c) / 255f
        val g = Color.green(c) / 255f
        val b = Color.blue(c) / 255f
        val l = .2126f*r + .7152f*g + .0722f*b
        low = minOf(low, l)
        high = maxOf(high, l)
        chroma += maxOf(r,g,b) - minOf(r,g,b)
        count++
    }
    return RecordSignal((high-low).coerceAtLeast(0f), chroma / count.coerceAtLeast(1), count.toFloat() / total)
}

internal fun RecordSignal.matchesArt(art: RecordSignal): Boolean =
    coverage > .25f && (art.contrast < .20f || contrast > .055f) &&
        (art.chroma < .10f || chroma > .024f)


/** Geometry and the fixed material textures are generated just once per format.
 * A new cover never generates a GLB, wraps an image or compresses artwork. */
private object CrystalModels {
    private val models = HashMap<SpatialMediaFormat, ByteBuffer>()
    @Synchronized fun get(format: SpatialMediaFormat): ByteBuffer =
        models.getOrPut(format) { crystalGlb(format) }.duplicate().apply { rewind() }
}

internal fun buildRecordGlb(source: Bitmap, title: String, artist: String,
    limit: Int, format: SpatialMediaFormat = SpatialMediaFormat.VINYL): PreparedRecord {
    val side = minOf(source.width,source.height,limit,CrystalSpec.MAX_TEXTURE).coerceAtLeast(1)
    // One square disc texture, actual artwork everywhere outside the clear hub.
    val disc = Bitmap.createBitmap(side,side,Bitmap.Config.ARGB_8888)
    try {
        val c = Canvas(disc)
        val size=side.toFloat();val center=size/2f
        val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        c.drawColor(Color.rgb(22,24,29))
        val src=minOf(source.width,source.height)
        val x=(source.width-src)/2;val y=(source.height-src)/2
        c.drawBitmap(source,Rect(x,y,x+src,y+src),RectF(0f,0f,size,size),paint)
        paint.shader=SweepGradient(center,center,intArrayOf(0x40FFFFFF,0x23E2BEFF,0x00FFFFFF,0x35A9F1F5,
            0x26000000,0x00FFFFFF,0x40FFFFFF),null)
        c.drawRect(0f,0f,size,size,paint);paint.shader=null
        paint.style=Paint.Style.STROKE;paint.strokeWidth=(size*.0017f).coerceAtLeast(.55f)
        for(i in 1..64) {
            paint.color=if(i%7==0)0x28FFFFFF else 0x1C000000
            c.drawCircle(center,center,center*(.22f+.76f*i/64f),paint)
        }
        paint.style=Paint.Style.FILL
        paint.color=0xDC0C1118.toInt();c.drawCircle(center,center,center*.215f,paint)
        paint.style=Paint.Style.STROKE;paint.strokeWidth=(size*.004f).coerceAtLeast(.8f)
        paint.color=0xB0FFFFFF.toInt();c.drawCircle(center,center,center*.23f,paint)
        paint.color=0xA0BBCAD6.toInt();c.drawCircle(center,center,center*.115f,paint)
        paint.color=0x9EFFFFFF.toInt();c.drawCircle(center,center,center*.984f,paint)
        val rgba=ByteBuffer.allocateDirect(side*side*4).order(ByteOrder.nativeOrder())
        disc.copyPixelsToBuffer(rgba);rgba.rewind()
        return PreparedRecord(format,CrystalModels.get(format),recordSignal(source),rgba,side)
    } finally { disc.recycle() }
}

private fun png(bitmap: Bitmap): ByteArray = ByteArrayOutputStream().use { out ->
    check(bitmap.compress(Bitmap.CompressFormat.PNG,100,out));out.toByteArray()
}

/** Fixed transparent surface detail: molded perimeter, retaining clips and
 * hinge barrels. This is original procedural art; no remote texture assets. */
private fun lidTexture(format: SpatialMediaFormat): ByteArray {
    val w=512;val h=512
    val bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
    try {
        val c=Canvas(bitmap);val paint=Paint(Paint.ANTI_ALIAS_FLAG)
        val size=w.toFloat()
        c.drawColor(0x1FDCEEFF)
        paint.shader=LinearGradient(0f,0f,size,size,intArrayOf(0x45FFFFFF,0x00FFFFFF,0x18FFFFFF),null,Shader.TileMode.CLAMP)
        c.drawRect(0f,0f,size,size,paint);paint.shader=null
        paint.style=Paint.Style.STROKE;paint.color=0xD0E8F5FF.toInt();paint.strokeWidth=6f
        c.drawRoundRect(RectF(4f,4f,size-4f,size-4f),48f,48f,paint)
        paint.color=0x92D4E5F2.toInt();paint.strokeWidth=2f
        c.drawRoundRect(RectF(15f,15f,size-15f,size-15f),36f,36f,paint)
        paint.style=Paint.Style.FILL
        for(i in 0..2) {
            val y=size*(.13f+i*.32f)
            paint.shader=LinearGradient(0f,y,size*.055f,y,intArrayOf(0xB8C9DCE8.toInt(),0x25FFFFFF,0xE4E7F2FF.toInt()),null,Shader.TileMode.CLAMP)
            c.drawRoundRect(RectF(0f,y,size*.055f,y+size*.12f),6f,6f,paint)
        }
        paint.shader=null;paint.color=0x83DDECF8.toInt()
        for(y in listOf(.23f,.72f))c.drawRoundRect(RectF(size*.955f,size*y,size*.995f,size*(y+.055f)),5f,5f,paint)
        return png(bitmap)
    } finally {bitmap.recycle()}
}

private fun crystalGlb(format: SpatialMediaFormat): ByteBuffer {
    val mesh=recordMesh(10,format.depth)+recordDiscMesh(96,format)
    val binary=ByteArrayOutputStream()
    val views=JSONArray();val accessors=JSONArray()
    fun align(){while(binary.size()%4!=0)binary.write(0)}
    fun buffer(bytes:ByteArray,target:Int?=null):Int{
        align();val entry=obj("buffer" to 0,"byteOffset" to binary.size(),"byteLength" to bytes.size)
        if(target!=null)entry.put("target",target)
        val index=views.length();views.put(entry);binary.write(bytes);return index
    }
    fun floats(data:FloatArray,components:Int,type:String,bounds:Boolean=false):Int {
        val bytes=ByteBuffer.allocate(data.size*4).order(ByteOrder.LITTLE_ENDIAN)
        data.forEach {bytes.putFloat(it)}
        val a=obj("bufferView" to buffer(bytes.array(),34962),"componentType" to 5126,"count" to data.size/components,"type" to type)
        if(bounds){
            val low=FloatArray(components){Float.POSITIVE_INFINITY};val high=FloatArray(components){Float.NEGATIVE_INFINITY}
            data.forEachIndexed {i,f->low[i%components]=minOf(low[i%components],f);high[i%components]=maxOf(high[i%components],f)}
            a.put("min",JSONArray().apply{low.forEach{put(it.toDouble())}})
            a.put("max",JSONArray().apply{high.forEach{put(it.toDouble())}})
        }
        return accessors.length().also{accessors.put(a)}
    }
    val meshes=JSONArray();val nodes=JSONArray()
    mesh.forEachIndexed {index,primitive->
        val p=FloatArray(primitive.vertices.size*3);val n=FloatArray(p.size);val uv=FloatArray(primitive.vertices.size*2)
        primitive.vertices.forEachIndexed {i,v->
            p[i*3]=v.x*(if(index==3)1f else format.width);p[i*3+1]=v.y;p[i*3+2]=v.z
            // Inverse transpose for the DVD's nonuniform X scale.
            val nx=v.nx/(if(index==3)1f else format.width)
            val norm=kotlin.math.sqrt(nx*nx+v.ny*v.ny+v.nz*v.nz).coerceAtLeast(.0001f)
            n[i*3]=nx/norm;n[i*3+1]=v.ny/norm;n[i*3+2]=v.nz/norm
            uv[i*2]=v.u;uv[i*2+1]=v.v
        }
        val bytes=ByteBuffer.allocate(primitive.indices.size*2).order(ByteOrder.LITTLE_ENDIAN)
        primitive.indices.forEach{bytes.putShort(it.toShort())}
        val position=floats(p,3,"VEC3",true);val normal=floats(n,3,"VEC3");val texcoord=floats(uv,2,"VEC2")
        val ix=accessors.length()
        accessors.put(obj("bufferView" to buffer(bytes.array(),34963),"componentType" to 5123,"count" to primitive.indices.size,"type" to "SCALAR"))
        meshes.put(obj("primitives" to array(obj("attributes" to obj("POSITION" to position,"NORMAL" to normal,"TEXCOORD_0" to texcoord),"indices" to ix,"material" to index))))
        nodes.put(obj("mesh" to index,"name" to listOf("CrystalLid","CrystalRim","BlackTray","VinylDisc")[index]))
    }
    val images=JSONArray();val textures=JSONArray()
    fun image(bytes:ByteArray):Int{
        val i=images.length();images.put(obj("bufferView" to buffer(bytes),"mimeType" to "image/png"));textures.put(obj("sampler" to 0,"source" to i));return i
    }
    val lid=image(lidTexture(format))
    val white=Bitmap.createBitmap(2,2,Bitmap.Config.ARGB_8888).apply{eraseColor(Color.WHITE)}
    val disc=try{image(png(white))}finally{white.recycle()}
    fun material(factor:JSONArray,metal:Double,rough:Double,texture:Int?=null,blend:Boolean=false,doubleSided:Boolean=false):JSONObject{
        val pbr=obj("baseColorFactor" to factor,"metallicFactor" to metal,"roughnessFactor" to rough)
        if(texture!=null)pbr.put("baseColorTexture",obj("index" to texture))
        val m=obj("pbrMetallicRoughness" to pbr,"doubleSided" to doubleSided)
        if(blend)m.put("alphaMode","BLEND")
        return m
    }
    val materials=array(
        material(array(1.0,1.0,1.0,1.0),0.0,CrystalSpec.SHELL_ROUGHNESS.toDouble(),lid,true),
        material(array(.76,.86,.96,CrystalSpec.RIM_ALPHA.toDouble()),0.0,CrystalSpec.SHELL_ROUGHNESS.toDouble(),blend=true),
        material(array(.024,.029,.038,1.0),0.0,.30,doubleSided=true),
        material(array(1.0,1.0,1.0,1.0),CrystalSpec.DISC_METALLIC.toDouble(),CrystalSpec.DISC_ROUGHNESS.toDouble(),disc)
    )
    align();val bin=binary.toByteArray()
    val document=obj("asset" to obj("version" to "2.0"),"scene" to 0,
        "scenes" to array(obj("nodes" to array(0,1,2,3))),"nodes" to nodes,"meshes" to meshes,
        "buffers" to array(obj("byteLength" to bin.size)),"bufferViews" to views,"accessors" to accessors,
        "images" to images,"textures" to textures,"materials" to materials,
        "samplers" to array(obj("magFilter" to 9729,"minFilter" to 9987,"wrapS" to 33071,"wrapT" to 33071)))
    val json=document.toString().toByteArray(Charsets.UTF_8);val jsonSize=(json.size+3) and -4
    val result=ByteBuffer.allocateDirect(12+8+jsonSize+8+bin.size).order(ByteOrder.LITTLE_ENDIAN)
    result.putInt(0x46546c67).putInt(2).putInt(result.capacity())
    result.putInt(jsonSize).putInt(0x4e4f534a).put(json)
    repeat(jsonSize-json.size){result.put(0x20.toByte())}
    result.putInt(bin.size).putInt(0x004e4942).put(bin);result.flip();return result
}
