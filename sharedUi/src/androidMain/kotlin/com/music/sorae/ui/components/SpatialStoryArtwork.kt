package com.music.sorae.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import kotlin.math.max

/**
 * Software-canvas export adapter for the same geometry used by recordSurface.
 * Keep all dimensions, pose, projection, bevel and extraction in sharedUi.
 * A software bitmap does not depend on a live Compose or Filament surface.
 * The band uses the palette-matched fallback material rather than GPU textures.
 */
class SpatialStoryArtwork(private val artwork: Bitmap?, private val format: SpatialMediaFormat, fallbackColor: Int) {
    private val mesh = recordMesh(5, format.depth)[1]
    private val front = recordContour(RecordSpec.BEVEL, 10)
    private val base = if (format == SpatialMediaFormat.DVD) 0xFF24272C.toInt() else
        artwork?.let { runCatching { it.getPixel(it.width / 12, it.height / 2) }.getOrNull() } ?: fallbackColor
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val faceShader = artwork?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }

    private fun plane(p: RecordProjection, origin: RecordVec, u: RecordVec, v: RecordVec): Matrix {
        val m = p.plane(origin, u, v)
        return Matrix().apply { setValues(floatArrayOf(m[0],m[4],m[12],m[1],m[5],m[13],m[3],m[7],m[15])) }
    }
    private fun color(c: Int, shade: Float): Int = Color.rgb(
        (Color.red(c)*shade).toInt().coerceIn(0,255),
        (Color.green(c)*shade).toInt().coerceIn(0,255),
        (Color.blue(c)*shade).toInt().coerceIn(0,255))
    private fun path(points: List<RecordScreenPoint>) = Path().apply {
        moveTo(points.first().x, points.first().y)
        points.drop(1).forEach { lineTo(it.x,it.y) }
        close()
    }

    /** phase is normalized by the caller; no UI state, clock or network access. */
    fun draw(canvas: Canvas, bounds: RectF, yaw: Float, extraction: Float) {
        if (bounds.width()<2f || bounds.height()<2f) return
        val w=bounds.width(); val h=bounds.height()
        val p=RecordProjection.fit(w,h,yaw,RecordSpec.PITCH,extraction,format)
        canvas.save()
        try {
            canvas.translate(bounds.left,bounds.top)
            val floor=p.point(RecordVec(0f,-.5f,0f)).y.coerceIn(h*.55f,h*.92f)
            val sw=p.scale*format.width
            paint.shader=RadialGradient(p.centerX,floor,max(1f,sw*.55f),intArrayOf(0x70000000,0x00000000),null,Shader.TileMode.CLAMP)
            canvas.drawOval(RectF(p.centerX-sw*.58f,floor-h*.05f,p.centerX+sw*.58f,floor+h*.075f),paint)
            paint.shader=null
            disc(canvas,p,extraction)
            // Same connected mesh and depth order as the Compose renderer.
            val positions=mesh.vertices.map { p.point(RecordVec(it.x*format.width,it.y,it.z)) }
            val depths=mesh.vertices.map { p.rotate(RecordVec(it.x*format.width,it.y,it.z)).z }
            val shades=mesh.vertices.map { surfaceLighting(p.rotate(RecordVec(it.nx,it.ny,it.nz)),format) }
            val faces=ArrayList<Pair<Int,Float>>()
            for(i in mesh.indices.indices step 3) {
                val a=mesh.indices[i];val b=mesh.indices[i+1];val c=mesh.indices[i+2]
                val x=positions[a];val y=positions[b];val z=positions[c]
                if((y.x-x.x)*(z.y-x.y)-(y.y-x.y)*(z.x-x.x)<0f)
                    faces.add(i to (depths[a]+depths[b]+depths[c])/3f)
            }
            faces.sortBy { it.second }
            for((i,_) in faces) {
                val a=mesh.indices[i];val b=mesh.indices[i+1];val c=mesh.indices[i+2]
                paint.color=color(base,(shades[a]+shades[b]+shades[c])/3f)
                canvas.drawPath(path(listOf(positions[a],positions[b],positions[c])),paint)
            }
            // Front texture is projected with the actual homography. Work in
            // a unit-height rectangle scaled to 1000 px to avoid tiny paths.
            val extent=.5f-RecordSpec.BEVEL
            val fw=1000f*format.width; val fh=1000f
            val outline=Path().apply {
                front.forEachIndexed { i, v ->
                    val x=(v.x+extent)/(2*extent)*fw
                    val y=(extent-v.y)/(2*extent)*fh
                    if(i==0) moveTo(x,y) else lineTo(x,y)
                }
                close()
            }
            canvas.save()
            try {
                canvas.concat(plane(p,RecordVec(-extent*format.width,extent,format.depth/2f),
                    RecordVec(2*extent*format.width/fw,0f,0f),RecordVec(0f,-2*extent/fh,0f)))
                canvas.clipPath(outline)
                paint.color=base
                canvas.drawRect(0f,0f,fw,fh,paint)
                val art=artwork
                if(art!=null && faceShader!=null) {
                    val scale=max(fw/art.width,fh/art.height)
                    faceShader.setLocalMatrix(Matrix().apply {
                        setScale(scale,scale)
                        postTranslate((fw-art.width*scale)/2f,(fh-art.height*scale)/2f)
                    })
                    paint.shader=faceShader
                    canvas.drawRect(0f,0f,fw,fh,paint)
                    paint.shader=null
                }
                if(format==SpatialMediaFormat.DVD) {
                    paint.color=0xFF15181D.toInt()
                    canvas.drawRect(0f,0f,fw*.035f,fh,paint)
                    canvas.drawRect(fw*.965f,0f,fw,fh,paint)
                }
                paint.shader=LinearGradient(0f,0f,fw,fh,intArrayOf(0x24FFFFFF,0x00FFFFFF,0x17000000),null,Shader.TileMode.CLAMP)
                canvas.drawRect(0f,0f,fw,fh,paint)
                paint.shader=null
                paint.color=0x40FFFFFF
                paint.style=Paint.Style.STROKE;paint.strokeWidth=2f
                canvas.drawPath(outline,paint)
                paint.style=Paint.Style.FILL
            } finally {canvas.restore()}
        } finally { canvas.restore() }
    }

    private fun disc(canvas: Canvas,p: RecordProjection,extraction: Float) {
        if(extraction<=.0001f)return
        val r=format.discRadius*1000f
        canvas.save()
        try {
            canvas.concat(plane(p,RecordVec(format.discOffset(extraction)-.5f,.5f,0f),
                RecordVec(.001f,0f,0f),RecordVec(0f,-.001f,0f)))
            val cx=500f;val cy=500f
            val optical=format==SpatialMediaFormat.DVD
            val colors=if(optical) intArrayOf(0xFFE8EDF2.toInt(),0xFF8C9EA9.toInt(),0xFFDFD7B2.toInt(),
                0xFFA3C8C3.toInt(),0xFFB7ACD8.toInt(),0xFFEEF3F6.toInt(),0xFFE8EDF2.toInt())
            else intArrayOf(0xFF131519.toInt(),0xFF33363B.toInt(),0xFF08090B.toInt(),0xFF42454A.toInt(),0xFF131519.toInt())
            paint.shader=SweepGradient(cx,cy,colors,null)
            canvas.drawCircle(cx,cy,r,paint);paint.shader=null
            paint.style=Paint.Style.STROKE;paint.strokeWidth=1.2f
            for(i in 1..72) {
                paint.color=if(i%8==0)0x28FFFFFF else 0x29000000
                canvas.drawCircle(cx,cy,r*(.30f+.68f*i/72f),paint)
            }
            paint.style=Paint.Style.FILL
            val label=r*(if(optical).19f else .315f)
            paint.color=base
            canvas.drawCircle(cx,cy,label,paint)
            val art=artwork
            if(!optical && art!=null && faceShader!=null) {
                val scale=2*label/minOf(art.width,art.height)
                faceShader.setLocalMatrix(Matrix().apply {
                    setScale(scale,scale);postTranslate(cx-art.width*scale/2f,cy-art.height*scale/2f)
                })
                paint.shader=faceShader;canvas.drawCircle(cx,cy,label,paint);paint.shader=null
            }
            paint.color=0xFF090A0B.toInt()
            canvas.drawCircle(cx,cy,r*(if(optical).125f else .036f),paint)
        } finally {canvas.restore()}
    }
}
