package com.music.sorae.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.VertexMode
import androidx.compose.ui.graphics.Vertices
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.pow

/** Android 26-28 hardware Canvas does not support textured drawVertices.
 * The projected front is still full fidelity on those devices. */
internal expect fun supportsRecordVertexTextures(): Boolean

private fun RecordScreenPoint.offset() = Offset(x,y)
private fun path(points: List<Offset>) = Path().apply {
    if (points.isNotEmpty()) {
        moveTo(points[0].x,points[0].y)
        points.drop(1).forEach { lineTo(it.x,it.y) }
        close()
    }
}

/** Same Coil image is used for the face and the band. Sampling is only a
 * fallback for older Canvas implementations; it never gates front artwork. */
private fun edgeColor(bitmap: ImageBitmap?,fallback: Color): Color {
    if (bitmap == null) return fallback
    return runCatching {
        val p = IntArray(1)
        var r=0f;var g=0f;var b=0f
        val samples = listOf(.05f to .25f,.05f to .75f,.25f to .05f,.75f to .05f,
            .95f to .25f,.95f to .75f,.25f to .95f,.75f to .95f)
        for ((x,y) in samples) {
            bitmap.readPixels(p,startX=(x*(bitmap.width-1)).toInt(),
                startY=(y*(bitmap.height-1)).toInt(),width=1,height=1)
            val c = Color(p[0])
            r+=c.red;g+=c.green;b+=c.blue
        }
        Color(r/8f,g/8f,b/8f)
    }.getOrDefault(fallback)
}

private class BandFace(val points: List<Offset>,val uv: List<Offset>,val colors: List<Color>,val depth: Float)

/** Draw the bevel and wrap from the same continuous mesh used by the native
 * engine. Visible triangles are depth sorted and shaded; texture coordinates
 * sample the actual artwork along its edge, not a grey substitute. */
private fun ContentDrawScope.drawRecordBand(
    projection: RecordProjection, mesh: RecordPrimitive,
    texture: ImageBitmap?, base: Color, textured: Boolean, format: SpatialMediaFormat,
) {
    val verts = mesh.vertices
    val pos = verts.map { projection.point(RecordVec(it.x*format.width,it.y,it.z)).offset() }
    val rot = verts.map { projection.rotate(RecordVec(it.x*format.width,it.y,it.z)) }
    val shade = verts.map { v ->
        val n = projection.rotate(RecordVec(v.nx,v.ny,v.nz))
        surfaceLighting(n,format)
    }
    val uv = verts.map { v ->
        val inward = .012f+.024f*v.v.coerceIn(0f,1f)
        Offset((v.x-v.nx*inward+.5f).coerceIn(0f,1f)*(texture?.width?.minus(1)?:1),
            (.5f-v.y+v.ny*inward).coerceIn(0f,1f)*(texture?.height?.minus(1)?:1))
    }
    val faces = ArrayList<BandFace>()
    for (i in mesh.indices.indices step 3) {
        val a=mesh.indices[i];val b=mesh.indices[i+1];val c=mesh.indices[i+2]
        val p=pos[a];val q=pos[b];val r=pos[c]
        if ((q.x-p.x)*(r.y-p.y)-(q.y-p.y)*(r.x-p.x)>=0f) continue
        val ix=listOf(a,b,c)
        faces.add(BandFace(ix.map { pos[it] },ix.map { uv[it] },
            ix.map { Color(shade[it],shade[it],shade[it]) },ix.map { rot[it].z }.average().toFloat()))
    }
    faces.sortBy { it.depth }
    if (textured && texture != null && faces.isNotEmpty()) {
        val p = faces.flatMap { it.points }
        val t = faces.flatMap { it.uv }
        val c = faces.flatMap { it.colors }
        val paint = Paint().apply { shader=ImageShader(texture);filterQuality=FilterQuality.High;isAntiAlias=true }
        // The standard Compose canvas draws the original bitmap; no GLB, no
        // PNG conversion, no native readback or asynchronously swapped frame.
        // A driver-specific vertex/shader failure must not interrupt the face.
        // Preserve the palette-matched solid band if the textured band fails.
        try {
            drawContext.canvas.drawVertices(Vertices(VertexMode.Triangles,p,t,c,emptyList()),BlendMode.Modulate,paint)
        } catch (_: Exception) {
            for (f in faces) {
                val shadeValue=f.colors.map { it.red }.average().toFloat()
                drawPath(path(f.points),Color(base.red*shadeValue,base.green*shadeValue,base.blue*shadeValue))
            }
        }
    } else {
        for (f in faces) {
            val s=f.colors.map { it.red }.average().toFloat()
            drawPath(path(f.points),Color(base.red*s,base.green*s,base.blue*s))
        }
    }
}

/** A single vinyl surface drawn in the exact same perspective as the sleeve. */
private fun ContentDrawScope.drawVinyl(
    projection: RecordProjection, extraction: Float, texture: ImageBitmap?, base: Color, format: SpatialMediaFormat,
) {
    if (extraction<=.0001f) return
    val w=size.width;val h=size.height;val r=min(w,h)*format.discRadius
    val cx=w*.5f;val cy=h*.5f
    val offset=format.discOffset(extraction)
    val canvas=drawContext.canvas
    canvas.save()
    try {
        canvas.concat(Matrix(projection.plane(RecordVec(offset-.5f,.5f,0f),
            RecordVec(1f/w,0f,0f),RecordVec(0f,-1f/h,0f))))
        val center=Offset(cx,cy)
        drawCircle(Color(0xFF090A0C),r+max(1f,r*.009f),center)
        if (format == SpatialMediaFormat.DVD) {
            drawOpticalDisc(center,r)
        } else {
        drawCircle(Brush.sweepGradient(
            listOf(Color(0xFF131519),Color(0xFF33363B),Color(0xFF17191D),
                Color(0xFF08090B),Color(0xFF42454A),Color(0xFF17191D),Color(0xFF131519)),center),r,center)
        val rings = if (r>130f) 72 else 42
        for (i in 0 until rings) {
            val rad=r*(.355f+.625f*i/rings)
            drawCircle(if (i%8==0) Color.White.copy(alpha=.12f) else Color.Black.copy(alpha=.25f),
                rad,center,style=Stroke(width=max(.55f,r*.0024f)))
        }
        }
        val label=r*(if (format == SpatialMediaFormat.DVD) .19f else .315f)
        drawCircle(base,label,center)
        if (texture!=null && format == SpatialMediaFormat.VINYL) {
            canvas.save()
            try {
                canvas.clipPath(Path().apply { addOval(Rect(cx-label,cy-label,cx+label,cy+label)) })
                val side=min(texture.width,texture.height)
                drawImage(texture,srcOffset=IntOffset((texture.width-side)/2,(texture.height-side)/2),
                    srcSize=IntSize(side,side),dstOffset=IntOffset((cx-label).toInt(),(cy-label).toInt()),
                    dstSize=IntSize((2*label).toInt().coerceAtLeast(1),(2*label).toInt().coerceAtLeast(1)),
                    filterQuality=FilterQuality.High)
            } finally { canvas.restore() }
        }
        drawCircle(Color.White.copy(alpha=.16f),label,center,style=Stroke(max(.6f,r*.004f)))
        drawCircle(Color(0xFF090A0B),r*(if (format == SpatialMediaFormat.DVD) .125f else .036f),center)
        drawCircle(Color.White.copy(alpha=.25f),r*.036f,center,style=Stroke(max(.5f,r*.002f)))
    } finally { canvas.restore() }
}

/** Always render in record form, including the first decoded/cached image.
 * Composited content is the front face itself, including generated station
 * art, badges and live artwork; it is never hidden behind an unverified render. */
@Composable
fun Modifier.recordSurface(
    enabled: Boolean = true,
    edge: Color = MaterialTheme.colorScheme.surfaceVariant,
    texture: ImageBitmap? = null,
    extract: Boolean = true,
    format: SpatialMediaFormat = SpatialMediaFormat.VINYL,
): Modifier {
    if (!enabled) return this
    val pose = LocalRecordPose.current
    val distance = LocalRecordDistance.current
    val selected = LocalRecordSelected.current
    val quality = LocalSpatialQuality.current
    val isSelected by remember(selected,extract) { derivedStateOf { extract && selected() } }
    val extraction = animateFloatAsState(if (isSelected) 1f else 0f,
        spring(dampingRatio=.90f,stiffness=115f),label="vinyl-extraction")
    val band = remember(quality,format) { recordMesh(if (quality==SpatialQuality.LIGHT) 5 else 10,format.depth)[1] }
    val color = remember(texture,edge) { edgeColor(texture,edge) }
    val textured = remember { supportsRecordVertexTextures() }
    return this.drawWithContent {
        val w=size.width;val h=size.height
        if (w<2f||h<2f) { drawContent();return@drawWithContent }
        val progress=extraction.value.coerceIn(0f,1f)
        val projection=RecordProjection.fit(w,h,recordYaw(pose()),RecordSpec.PITCH,progress,format)
        val canvas=drawContext.canvas
        val shadow=Offset(projection.centerX,h*.93f)
        // Layered contact and ambient shadows, fitted to the projected object.
        val floor = projection.point(RecordVec(0f,-.5f,0f)).y.coerceIn(h*.55f,h*.92f)
        for (i in 6 downTo 1) {
            val spread=i/6f
            val sw=projection.scale*format.width*(.78f+spread*.30f)
            val sh=h*(.026f+spread*.10f)
            drawOval(Color.Black.copy(alpha=.025f*(1f-kotlin.math.abs(distance())*.35f)),
                topLeft=Offset(projection.centerX-sw/2f,floor-sh*.28f),size=Size(sw,sh))
        }
        drawOval(Brush.radialGradient(listOf(Color.Black.copy(alpha=.34f),Color.Transparent),
            center=Offset(projection.centerX,floor),radius=projection.scale*.38f),
            topLeft=Offset(projection.centerX-projection.scale*.40f,floor-h*.018f),size=Size(projection.scale*.8f,h*.045f))
        drawVinyl(projection,progress,texture,color,format)
        // Render the real connected bevel before the clipped, projected front.
        drawRecordBand(projection,band,if (format == SpatialMediaFormat.DVD) null else texture,if (format == SpatialMediaFormat.DVD) Color(0xFF24272C) else color,textured,format)
        canvas.save()
        try {
            val half=format.depth/2f
            // The original mesh's flat face is inset by BEVEL, exactly where
            // the band ends. The whole image is mapped to this plane.
            val extent=.5f-RecordSpec.BEVEL
            canvas.concat(Matrix(projection.plane(RecordVec(-extent*format.width,extent,half),
                RecordVec(2*extent*format.width/w,0f,0f),RecordVec(0f,-2*extent/h,0f))))
            val rx=w*(RecordSpec.RADIUS-RecordSpec.BEVEL)/(2*extent)
            val ry=h*(RecordSpec.RADIUS-RecordSpec.BEVEL)/(2*extent)
            val outline=Path().apply { addRoundRect(RoundRect(Rect(0f,0f,w,h),CornerRadius(rx,ry))) }
            canvas.clipPath(outline)
            // Existing art and its loading/error behavior stay mounted. A
            // cached image can be visible on the very first frame.
            drawPath(outline,color)
            drawContent()
            if (format == SpatialMediaFormat.DVD) {
                val rail=w*.035f
                drawRect(Color(0xFF15181D),size=Size(rail,h))
                drawRect(Color(0xFF15181D),topLeft=Offset(w-rail,0f),size=Size(rail,h))
                drawRect(Color.White.copy(alpha=.17f),topLeft=Offset(rail,0f),size=Size(w*.004f,h))
            }
            drawRect(Color.Black.copy(alpha=.23f * kotlin.math.abs(distance()).coerceIn(0f,1f)))
            drawRect(Brush.linearGradient(listOf(Color.White.copy(alpha=.045f),Color.Transparent,
                Color.Transparent,Color.Black.copy(alpha=.045f)),start=Offset(0f,0f),end=Offset(w,h)))
            drawPath(outline,Color.White.copy(alpha=.15f),style=Stroke(max(.75f,w*.0025f)))
        } finally { canvas.restore() }
    }
}


/** Normal-based diffuse and broad microfacet-inspired reflection. This is
 * a local lighting approximation, not a full environment/PBR integrator. */
internal fun surfaceLighting(n: RecordVec, format: SpatialMediaFormat): Float {
    val lambert = (n.x*-.35f+n.y*.78f+n.z*.50f).coerceIn(0f,1f)
    val halfDot = (n.x*-.19f+n.y*.45f+n.z*.87f).coerceIn(0f,1f)
    val fresnel = .04f+.96f*(1f-kotlin.math.abs(n.z).coerceIn(0f,1f)).pow(5)
    val spec = halfDot.pow(if (format==SpatialMediaFormat.DVD) 22 else 9) * (.08f+fresnel*.12f)
    return (.32f+lambert*.58f+spec).coerceIn(.24f,1f)
}

/** Reflective optical disc: directional diffraction colors, fine data
 * tracks and clear inner hub, distinct from the black grooved vinyl. */
private fun ContentDrawScope.drawOpticalDisc(center: Offset,r: Float) {
    drawCircle(Color(0xFFB9C2CC),r,center)
    drawCircle(Brush.sweepGradient(listOf(
        Color(0xFFE8EDF2),Color(0xFF8C9EA9),Color(0xFFDFD7B2),
        Color(0xFFA3C8C3),Color(0xFFB7ACD8),Color(0xFFEEF3F6),
        Color(0xFF8795A3),Color(0xFFE8EDF2)),center),r,center)
    for (i in 1..90) {
        val rr=r*(.24f+.75f*i/90f)
        drawCircle(if(i%5==0) Color.White.copy(alpha=.18f) else Color(0xFF405164).copy(alpha=.12f),
            rr,center,style=Stroke(max(.45f,r*.0017f)))
    }
    drawCircle(Color(0xFFDAE0E5),r*.235f,center)
    drawCircle(Color(0xFF6F7884),r*.20f,center,style=Stroke(max(.7f,r*.006f)))
    drawCircle(Color.White.copy(alpha=.65f),r*.97f,center,style=Stroke(max(.6f,r*.003f)))
}
