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
        paint.shader=SweepGradient(center,center,intArrayOf(0x61FFFFFF,0x12E2BEFF,0x00FFFFFF,0x1FA9F1F5,
            0x1F000000,0x00FFFFFF,0x61FFFFFF),null)
        c.drawRect(0f,0f,size,size,paint);paint.shader=null
        paint.style=Paint.Style.STROKE;paint.strokeWidth=(size*.0017f).coerceAtLeast(.55f)
        for(i in 1..CrystalOptics.GROOVES) {
            paint.color=if(i%7==0)0x28FFFFFF else 0x1C000000
            c.drawCircle(center,center,center*(.24f+.74f*i/CrystalOptics.GROOVES),paint)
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
    val w=CrystalOptics.LID_ATLAS;val h=w
    val bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
    try {
        val canvas=Canvas(bitmap);val paint=Paint(Paint.ANTI_ALIAS_FLAG)
        // Straight-alpha PNG for glTF; the atlas is generated only once per
        // format and leaves the central sheet nearly clear.
        canvas.drawColor(Color.argb((255*CrystalSpec.SHELL_ALPHA).toInt(),255,255,255))
        drawCrystalOptics(canvas,w.toFloat(),h.toFloat(),paint)
        // glTF transmission texture uses linear red; molded seam marks
        // attenuate transmission, while the broad lid stays nearly clear.
        val row=IntArray(w)
        for(y in 0 until h) {
            bitmap.getPixels(row,0,w,0,y,w,1)
            for(x in row.indices) {
                val value=(255-Color.alpha(row[x])*.28f).toInt().coerceIn(0,255)
                row[x]=Color.rgb(value,value,value)
            }
            bitmap.setPixels(row,0,w,0,y,w,1)
        }
        return png(bitmap)
    } finally { bitmap.recycle() }
}

/** Linear glTF G=roughness B=metallic map. A fixed 512px procedural
 * microtexture avoids per-cover allocation and preserves a clear coated face. */
private fun coatingTexture():ByteArray {
    val n=CrystalOptics.COATING_ATLAS
    val bitmap=Bitmap.createBitmap(n,n,Bitmap.Config.ARGB_8888)
    try {
        val row=IntArray(n)
        for(y in 0 until n) {
            for(x in row.indices) {
                val noise=CrystalOptics.grain(x,y)
                val value=((CrystalSpec.SHELL_ROUGHNESS+(noise-.5f)*.085f)*255f)
                    .toInt().coerceIn(12,70)
                row[x]=Color.rgb(255,value,0)
            }
            bitmap.setPixels(row,0,n,0,y,n,1)
        }
        return png(bitmap)
    } finally {bitmap.recycle()}
}

private fun crystalGlb(format: SpatialMediaFormat): ByteBuffer {
    fun placed(p:RecordPrimitive,z:Float):RecordPrimitive=RecordPrimitive(
        p.vertices.map{v->
            val nx=v.nx/format.width
            val len=kotlin.math.sqrt(nx*nx+v.ny*v.ny+v.nz*v.nz).coerceAtLeast(.0001f)
            v.copy(x=v.x*format.width,z=v.z+z,nx=nx/len,ny=v.ny/len,nz=v.nz/len)
        },p.indices)
    val lidCore=recordMesh(16,CrystalHinge.LID_THICKNESS)
    val baseCore=recordMesh(16,format.depth-CrystalHinge.LID_THICKNESS)
    val lz=CrystalHinge.lidZ(format)
    val bz=-CrystalHinge.LID_THICKNESS/2f
    val parts=listOf(
        CrystalPart("CrystalLid",0,placed(lidCore[0],lz)),
        CrystalPart("LidEdge",4,placed(lidCore[1],lz)),
        CrystalPart("LidBack",0,placed(lidCore[2],lz)),
        CrystalPart("CrystalRim",1,placed(baseCore[1],bz)),
        CrystalPart("BlackTray",2,placed(baseCore[2],bz)),
        CrystalPart("VinylDisc",3,recordDiscMesh(128,format))
    )+crystalDetailMeshes(format)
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
    parts.forEachIndexed {index,part->
        val primitive=part.primitive
        val widthScale=1f
        val p=FloatArray(primitive.vertices.size*3);val n=FloatArray(p.size);val uv=FloatArray(primitive.vertices.size*2)
        primitive.vertices.forEachIndexed {i,v->
            p[i*3]=v.x*widthScale;p[i*3+1]=v.y;p[i*3+2]=v.z
            // Inverse transpose for the DVD's nonuniform X scale.
            val nx=v.nx/widthScale
            val norm=kotlin.math.sqrt(nx*nx+v.ny*v.ny+v.nz*v.nz).coerceAtLeast(.0001f)
            n[i*3]=nx/norm;n[i*3+1]=v.ny/norm;n[i*3+2]=v.nz/norm
            uv[i*2]=v.u;uv[i*2+1]=v.v
        }
        val bytes=ByteBuffer.allocate(primitive.indices.size*2).order(ByteOrder.LITTLE_ENDIAN)
        primitive.indices.forEach{bytes.putShort(it.toShort())}
        val position=floats(p,3,"VEC3",true);val normal=floats(n,3,"VEC3");val texcoord=floats(uv,2,"VEC2")
        val ix=accessors.length()
        accessors.put(obj("bufferView" to buffer(bytes.array(),34963),"componentType" to 5123,"count" to primitive.indices.size,"type" to "SCALAR"))
        meshes.put(obj("primitives" to array(obj("attributes" to obj("POSITION" to position,"NORMAL" to normal,"TEXCOORD_0" to texcoord),"indices" to ix,"material" to part.material))))
        nodes.put(obj("mesh" to index,"name" to part.name))
    }
    val images=JSONArray();val textures=JSONArray()
    fun image(bytes:ByteArray):Int{
        val i=images.length();images.put(obj("bufferView" to buffer(bytes),"mimeType" to "image/png"));textures.put(obj("sampler" to 0,"source" to i));return i
    }
    val lid=image(lidTexture(format))
    val coating=image(coatingTexture())
    val white=Bitmap.createBitmap(2,2,Bitmap.Config.ARGB_8888).apply{eraseColor(Color.WHITE)}
    val disc=try{image(png(white))}finally{white.recycle()}
    fun material(factor:JSONArray,metal:Double,rough:Double,texture:Int?=null,blend:Boolean=false,doubleSided:Boolean=false):JSONObject{
        val pbr=obj("baseColorFactor" to factor,"metallicFactor" to metal,"roughnessFactor" to rough)
        if(texture!=null)pbr.put("baseColorTexture",obj("index" to texture))
        val m=obj("pbrMetallicRoughness" to pbr,"doubleSided" to doubleSided)
        if(blend)m.put("alphaMode","BLEND")
        return m
    }
    // Transmission is not alpha blending. The thin lid uses scene-space
    // refraction; the closed molded pieces additionally specify volume.
    // Ubershader cannot combine transmission/IOR and clearcoat in one
    // material, so clearcoat is used only for the opaque printed disc.
    fun glass(transmission:Double,thickness:Double=0.0,mask:Int?=null):JSONObject {
        val tr=obj("transmissionFactor" to transmission)
        if(mask!=null)tr.put("transmissionTexture",obj("index" to mask))
        val ext=obj("KHR_materials_transmission" to tr,"KHR_materials_ior" to obj("ior" to CrystalOptics.IOR))
        if(thickness>0.0)ext.put("KHR_materials_volume",obj("thicknessFactor" to thickness,
            "attenuationDistance" to 2.0,"attenuationColor" to array(.97,.99,1.0)))
        return material(array(.99,.995,1.0,1.0),0.0,1.0).apply {
            getJSONObject("pbrMetallicRoughness").put("metallicRoughnessTexture",obj("index" to coating))
            put("extensions",ext)
        }
    }
    val materials=array(
        glass(CrystalOptics.TRANSMISSION,.010,mask=lid),
        material(array(.96,.98,1.0,CrystalSpec.RIM_ALPHA.toDouble()),0.0,CrystalSpec.SHELL_ROUGHNESS.toDouble(),blend=true).apply {
            put("extensions",obj("KHR_materials_ior" to obj("ior" to 1.59)))
        },
        material(array(.024,.029,.038,1.0),0.0,.30,doubleSided=true),
        material(array(1.0,1.0,1.0,1.0),CrystalSpec.DISC_METALLIC.toDouble(),CrystalSpec.DISC_ROUGHNESS.toDouble(),disc).apply {
            put("extensions",obj("KHR_materials_clearcoat" to obj("clearcoatFactor" to .85,"clearcoatRoughnessFactor" to .09)))
        },
        glass(.88,.012),
        material(array(.014,.018,.024,1.0),0.0,.26)
    )
    align();val bin=binary.toByteArray()
    val document=obj("asset" to obj("version" to "2.0"),"scene" to 0,
        "extensionsUsed" to array("KHR_materials_ior","KHR_materials_transmission","KHR_materials_volume","KHR_materials_clearcoat"),"scenes" to array(obj("nodes" to JSONArray().apply{parts.indices.forEach{put(it)}})),"nodes" to nodes,"meshes" to meshes,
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
