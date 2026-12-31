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
    private val mesh = recordMesh(10, format.depth)[1]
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
            casePlane(canvas,p,-format.depth/2f,false)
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
                val t=((shades[a]+shades[b]+shades[c])/3f).coerceIn(.25f,1f)
                paint.color=Color.argb((255*CrystalSpec.RIM_ALPHA*(.45f+.55f*t)).toInt(),(148+107*t).toInt(),(178+77*t).toInt(),(204+51*t).toInt())
                canvas.drawPath(path(listOf(positions[a],positions[b],positions[c])),paint)
            }
            casePlane(canvas,p,format.depth/2f,true)
        } finally { canvas.restore() }
    }

    private fun casePlane(canvas: Canvas,p: RecordProjection,z: Float,lid: Boolean) {
        val extent=.5f-RecordSpec.BEVEL
        val fw=1000f*format.width;val fh=1000f
        val outline=Path().apply {
            front.forEachIndexed { i,v ->
                val x=(v.x+extent)/(2*extent)*fw;val y=(extent-v.y)/(2*extent)*fh
                if(i==0)moveTo(x,y) else lineTo(x,y)
            }
            close()
        }
        canvas.save()
        try {
            canvas.concat(plane(p,RecordVec(-extent*format.width,extent,z),
                RecordVec(2*extent*format.width/fw,0f,0f),RecordVec(0f,-2*extent/fh,0f)))
            canvas.clipPath(outline)
            paint.style=Paint.Style.FILL
            paint.color=if(lid)0x1FDCEEFF else CrystalSpec.TRAY_COLOR
            canvas.drawPath(outline,paint)
            val inset=CrystalSpec.TRAY_INSET
            paint.style=Paint.Style.STROKE
            paint.strokeWidth=if(lid)4f else 5f
            paint.color=if(lid)0x91D4E5F2.toInt() else 0xFF242932.toInt()
            canvas.drawRoundRect(RectF(fw*inset,fh*inset,fw*(1-inset),fh*(1-inset)),fw*.07f,fh*.07f,paint)
            if(lid) {
                paint.color=0xCFE8F5FF.toInt();paint.strokeWidth=12f
                canvas.drawPath(outline,paint)
                paint.style=Paint.Style.FILL
                paint.shader=LinearGradient(0f,0f,fw,fh,intArrayOf(0x33FFFFFF,0x00FFFFFF,0x14FFFFFF),null,Shader.TileMode.CLAMP)
                canvas.drawRect(0f,0f,fw,fh,paint);paint.shader=null
                for(i in 0..2) {
                    val y=fh*(.13f+i*.32f)
                    paint.shader=LinearGradient(0f,y,fw*.055f,y,intArrayOf(0xA7C9DCE8.toInt(),0x25FFFFFF,0xC9E7F2FF.toInt()),null,Shader.TileMode.CLAMP)
                    canvas.drawRoundRect(RectF(0f,y,fw*.055f,y+fh*.12f),fw*.012f,fh*.012f,paint)
                }
                paint.shader=null;paint.color=0x7ADDECF8
                for(y in listOf(.23f,.72f))canvas.drawRoundRect(RectF(fw*.955f,fh*y,fw*.995f,fh*(y+.055f)),fw*.009f,fh*.009f,paint)
            }
            paint.style=Paint.Style.FILL
        } finally {canvas.restore()}
    }

    private fun disc(canvas: Canvas,p: RecordProjection,extraction: Float) {
        val r=500f;val cx=500f;val cy=500f
        val radius=format.discRadius
        canvas.save()
        try {
            canvas.concat(plane(p,RecordVec(format.discOffset(extraction)-radius,radius,0f),
                RecordVec(2*radius/1000f,0f,0f),RecordVec(0f,-2*radius/1000f,0f)))
            paint.style=Paint.Style.FILL
            paint.color=base
            val art=artwork
            if(art!=null && faceShader!=null) {
                val scale=1000f/minOf(art.width,art.height)
                faceShader.setLocalMatrix(Matrix().apply {
                    setScale(scale,scale);postTranslate(cx-art.width*scale/2f,cy-art.height*scale/2f)
                })
                paint.shader=faceShader
            }
            canvas.drawCircle(cx,cy,r,paint);paint.shader=null
            paint.shader=SweepGradient(cx,cy,intArrayOf(0x45FFFFFF,0x23E2BEFF,0x00FFFFFF,0x35A9F1F5,
                0x30000000,0x00FFFFFF,0x45FFFFFF),null)
            canvas.drawCircle(cx,cy,r,paint);paint.shader=null
            paint.style=Paint.Style.STROKE;paint.strokeWidth=1.7f
            for(i in 1..64) {
                paint.color=if(i%7==0)0x28FFFFFF else 0x1C000000
                canvas.drawCircle(cx,cy,r*(.22f+.76f*i/64f),paint)
            }
            paint.style=Paint.Style.FILL
            paint.color=0xDC0C1118.toInt();canvas.drawCircle(cx,cy,r*.215f,paint)
            paint.color=0xFF232931.toInt();canvas.drawCircle(cx,cy,r*.16f,paint)
            paint.color=0xFF050608.toInt();canvas.drawCircle(cx,cy,r*.105f,paint)
            paint.style=Paint.Style.STROKE;paint.strokeWidth=4f
            paint.color=0xB0FFFFFF.toInt();canvas.drawCircle(cx,cy,r*.23f,paint)
            paint.color=0xA0BBCAD6.toInt();canvas.drawCircle(cx,cy,r*.115f,paint)
            paint.color=0x9EFFFFFF.toInt();canvas.drawCircle(cx,cy,r*.984f,paint)
            paint.style=Paint.Style.FILL
        } finally {canvas.restore()}
    }
}
