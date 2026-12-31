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
 * The shared thin-lid optics are rendered with software alpha compositing.
 */
class SpatialStoryArtwork(private val artwork: Bitmap?, private val format: SpatialMediaFormat, fallbackColor: Int) {
    private val mesh = recordMesh(10, format.depth-CrystalHinge.LID_THICKNESS)[1]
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
        val p=RecordProjection.fit(w,h,yaw,RecordSpec.PITCH,0f,format,hinged=true)
        canvas.save()
        try {
            canvas.translate(bounds.left,bounds.top)
            paint.shader=null
            for(patch in crystalShadowLayers(p,format,0f,extraction)) {
                paint.color=Color.argb((255*patch.alpha).toInt().coerceIn(0,255),0,0,0)
                canvas.drawPath(path(patch.points),paint)
            }
            casePlane(canvas,p,-format.depth/2f,false)
            val floating=CrystalMotion.flight(extraction)>.24f
            if(!floating)disc(canvas,p,extraction)
            // Same connected mesh and depth order as the Compose renderer.
            val positions=mesh.vertices.map { p.point(RecordVec(it.x*format.width,it.y,it.z-CrystalHinge.LID_THICKNESS/2f)) }
            val depths=mesh.vertices.map { p.rotate(RecordVec(it.x*format.width,it.y,it.z-CrystalHinge.LID_THICKNESS/2f)).z }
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
                paint.color=Color.argb((255*CrystalSpec.RIM_ALPHA*(.28f+.72f*t)).toInt(),(219+36*t).toInt(),(232+23*t).toInt(),(245+10*t).toInt())
                canvas.drawPath(path(listOf(positions[a],positions[b],positions[c])),paint)
            }
            val joint=CrystalHinge(format,extraction)
            val contour=recordContour(segments=10)
            for(i in contour.indices) {
                val a=contour[i];val b=contour[(i+1)%contour.size]
                val z=format.depth/2f;val low=z-CrystalHinge.LID_THICKNESS
                val points=listOf(RecordVec(a.x*format.width,a.y,z),RecordVec(b.x*format.width,b.y,z),
                    RecordVec(b.x*format.width,b.y,low),RecordVec(a.x*format.width,a.y,low)).map { p.point(joint.point(it)) }
                val light=surfaceLighting(p.rotate(joint.direction(RecordVec(a.nx,a.ny,0f))),format)
                paint.color=Color.argb((255*(.08f+.40f*light*light)).toInt(),255,255,255)
                canvas.drawPath(path(points),paint)
            }
            casePlane(canvas,p,format.depth/2f,true,joint)
            if(floating)disc(canvas,p,extraction)
        } finally { canvas.restore() }
    }

    private fun casePlane(canvas: Canvas,p: RecordProjection,z: Float,lid: Boolean,joint:CrystalHinge?=null) {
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
            val origin=RecordVec(-extent*format.width,extent,z)
            val u=RecordVec(2*extent*format.width/fw,0f,0f);val v=RecordVec(0f,-2*extent/fh,0f)
            canvas.concat(if(joint==null)plane(p,origin,u,v) else plane(p,joint.point(origin),joint.direction(u),joint.direction(v)))
            canvas.clipPath(outline)
            paint.style=Paint.Style.FILL
            paint.color=if(lid)Color.argb((255*CrystalSpec.SHELL_ALPHA).toInt(),255,255,255) else CrystalSpec.TRAY_COLOR
            canvas.drawPath(outline,paint)
            if(lid) {
                val normal=p.rotate(joint?.direction(RecordVec(0f,0f,1f)) ?: RecordVec(0f,0f,1f))
                val g=(1f-kotlin.math.abs(normal.z)).coerceIn(0f,1f)
                val bright=(255*(.08f+g*g*.23f)).toInt()
                paint.shader=LinearGradient(0f,0f,fw,fh*.84f,intArrayOf(
                    Color.argb(bright/4,255,255,255),Color.TRANSPARENT,Color.argb(bright,255,255,255),
                    Color.argb(bright/3,255,255,255),Color.TRANSPARENT,Color.TRANSPARENT,
                    Color.argb(bright/2,183,205,225)),floatArrayOf(0f,.18f,.38f,.43f,.48f,.79f,1f),Shader.TileMode.CLAMP)
                canvas.drawRect(0f,0f,fw,fh,paint);paint.shader=null
                paint.color=Color.argb((255*CrystalOptics.COATING_GRAIN).toInt(),255,255,255)
                for(i in 0 until 420)canvas.drawCircle(CrystalOptics.grain(i,17)*fw,CrystalOptics.grain(i,43)*fh,.7f,paint)
                drawCrystalOptics(canvas,fw,fh,paint)
                paint.style=Paint.Style.STROKE
                paint.strokeWidth=minOf(fw,fh)*.0028f
                paint.color=0x9FFFFFFF.toInt()
                canvas.drawPath(outline,paint)
            } else {
                val inset=CrystalSpec.TRAY_INSET
                paint.style=Paint.Style.STROKE
                paint.strokeWidth=minOf(fw,fh)*.005f
                paint.color=0xFF242932.toInt()
                canvas.drawRoundRect(RectF(fw*inset,fh*inset,fw*(1-inset),fh*(1-inset)),fw*.025f,fh*.025f,paint)
            }
            paint.style=Paint.Style.FILL
        } finally {canvas.restore()}
    }

    private fun disc(canvas: Canvas,p: RecordProjection,extraction: Float) {
        val r=500f;val cx=500f;val cy=500f
        val radius=format.discRadius
        canvas.save()
        try {
            val motion=CrystalDiscPose(format,extraction)
            canvas.concat(plane(p,motion.point(RecordVec(-radius,radius,0f)),
                motion.direction(RecordVec(2*radius/1000f,0f,0f)),motion.direction(RecordVec(0f,-2*radius/1000f,0f))))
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
            paint.shader=SweepGradient(cx,cy,intArrayOf(0x61FFFFFF,0x12E2BEFF,0x00FFFFFF,0x1FA9F1F5,
                0x1F000000,0x00FFFFFF,0x61FFFFFF),null)
            canvas.drawCircle(cx,cy,r,paint);paint.shader=null
            paint.style=Paint.Style.STROKE;paint.strokeWidth=1.7f
            for(i in 1..CrystalOptics.GROOVES) {
                paint.color=if(i%7==0)0x28FFFFFF else 0x1C000000
                canvas.drawCircle(cx,cy,r*(.24f+.74f*i/CrystalOptics.GROOVES),paint)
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
