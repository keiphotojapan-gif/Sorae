package com.music.sorae.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.sorae.ui.player.PlayerSettings
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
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
import kotlin.math.roundToInt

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

/** All artwork, including a live Canvas or generated station, is printed on
 * the disc plane rather than covering the transparent shell. Every frame is
 * drawn with the existing camera/pose/extraction; no flat-image placeholder. */
private fun ContentDrawScope.drawCrystalDisc(
    p: RecordProjection, progress: Float, grooves: CrystalGrooves, base: Color,
    format: SpatialMediaFormat, spin:Float, drawFace: () -> Unit,
) {
    val w=size.width;val h=size.height
    val r=format.discRadius
    val canvas=drawContext.canvas
    canvas.save()
    try {
        val disc=CrystalDiscPose(format,progress,spin)
        canvas.concat(Matrix(disc.plane(p,RecordVec(-r,r,0f),
            RecordVec(2*r/w,0f,0f),RecordVec(0f,-2*r/h,0f))))
        val bounds=Rect(0f,0f,w,h)
        val circle=Path().apply { addOval(bounds) }
        canvas.save()
        try {
            canvas.clipPath(circle)
            drawRect(base)
            // Keep the original image painter and any live foreground mounted.
            // With a static texture its source is already the exact same art.
            drawFace()
            val c=Offset(w/2f,h/2f)
            drawOval(Brush.sweepGradient(listOf(
                Color.White.copy(alpha=.38f),Color(0xFFE2BEFF).copy(alpha=.07f),
                Color.Transparent,Color(0xFFA9F1F5).copy(alpha=.12f),
                Color.Black.copy(alpha=.12f),Color.Transparent,Color.White.copy(alpha=.38f)),c))
            val grooveStroke=Stroke(width=max(.55f,min(w,h)*.0017f))
            drawPath(grooves.minor,Color.Black.copy(alpha=.11f),style=grooveStroke)
            drawPath(grooves.major,Color.White.copy(alpha=.16f),style=grooveStroke)
            // Clear annular hub, actual dark center bore and molded rings.
            val hub=format.hubRadius/r
            fun ring(f: Float,c: Color,stroke: Float=0f) {
                val top=Offset(w*(1-f)/2f,h*(1-f)/2f)
                val sz=Size(w*f,h*f)
                if(stroke>0)drawOval(c,top,sz,style=Stroke(stroke)) else drawOval(c,top,sz)
            }
            ring(hub*2.05f,Color(0xDC0C1118))
            ring(hub*2.18f,Color.White.copy(alpha=.68f),max(.8f,w*.004f))
            ring(hub*1.55f,Color(0xFF232931))
            ring(hub,Color(0xFF050608))
            ring(hub*1.1f,Color(0x9CBBCAD6),max(.7f,w*.0025f))
            ring(.984f,Color.White.copy(alpha=.62f),max(.8f,w*.003f))
        } finally { canvas.restore() }
    } finally { canvas.restore() }
}

private fun ContentDrawScope.crystalPlane(
    p: RecordProjection, format: SpatialMediaFormat, z: Float,
    hinge: CrystalHinge? = null,
    block: ContentDrawScope.(Path,Float,Float) -> Unit,
) {
    val w=size.width;val h=size.height;val extent=.5f-RecordSpec.BEVEL
    val canvas=drawContext.canvas
    canvas.save()
    try {
        val origin=RecordVec(-extent*format.width,extent,z)
        val u=RecordVec(2*extent*format.width/w,0f,0f);val v=RecordVec(0f,-2*extent/h,0f)
        canvas.concat(Matrix(hinge?.plane(p,origin,u,v) ?: p.plane(origin,u,v)))
        val rx=w*(RecordSpec.RADIUS-RecordSpec.BEVEL)/(2*extent)
        val ry=h*(RecordSpec.RADIUS-RecordSpec.BEVEL)/(2*extent)
        val outline=Path().apply { addRoundRect(RoundRect(Rect(0f,0f,w,h),CornerRadius(rx,ry))) }
        canvas.clipPath(outline)
        block(outline,w,h)
    } finally {canvas.restore()}
}

/** Share the immutable ULTRA mesh across every lazy-list item. */
private val crystalMeshes by lazy {
    SpatialMediaFormat.entries.associateWith { recordMesh(10,it.depth-CrystalHinge.LID_THICKNESS)[1] }
}

private class CrystalGrooves(val minor: Path,val major: Path)
private fun crystalGrooves(w: Float,h: Float): CrystalGrooves {
    val minor=Path();val major=Path()
    for(i in 1..CrystalOptics.GROOVES) {
        val f=.24f+.74f*i/CrystalOptics.GROOVES
        val x=w*(1-f)/2f;val y=h*(1-f)/2f
        (if(i%7==0)major else minor).addOval(Rect(x,y,x+w*f,y+h*f))
    }
    return CrystalGrooves(minor,major)
}

/**
 * Same full-resolution geometry, grouped into 64 lighting bands rather than
 * hundreds of separately allocated triangle Paths per draw. A convex rim has
 * no overlapping visible front faces. Rebuild only for a changed pose/size.
 */
private fun crystalBandPaths(p: RecordProjection,mesh: RecordPrimitive,format: SpatialMediaFormat): List<Pair<Path,Color>> {
    val pos=mesh.vertices.map { p.point(RecordVec(it.x*format.width,it.y,it.z-CrystalHinge.LID_THICKNESS/2f)).offset() }
    val shade=mesh.vertices.map { surfaceLighting(p.rotate(RecordVec(it.nx,it.ny,it.nz)),format) }
    val bins=arrayOfNulls<Path>(64)
    for(i in mesh.indices.indices step 3) {
        val a=mesh.indices[i];val b=mesh.indices[i+1];val c=mesh.indices[i+2]
        val x=pos[a];val y=pos[b];val z=pos[c]
        if((y.x-x.x)*(z.y-x.y)-(y.y-x.y)*(z.x-x.x)>=0f)continue
        val t=((shade[a]+shade[b]+shade[c])/3f).coerceIn(.25f,1f)
        val bucket=((t-.25f)/.75f*63f).roundToInt().coerceIn(0,63)
        val path=bins[bucket] ?: Path().also { bins[bucket]=it }
        path.moveTo(x.x,x.y);path.lineTo(y.x,y.y);path.lineTo(z.x,z.y);path.close()
    }
    return bins.mapIndexedNotNull { index,path ->
        path?.let {
            val t=.25f+.75f*index/63f
            it to Color(.86f+.14f*t,.91f+.09f*t,.96f+.04f*t,CrystalSpec.RIM_ALPHA*(.28f+.72f*t))
        }
    }
}

@Composable
fun Modifier.recordSurface(
    enabled: Boolean = true,
    edge: Color = MaterialTheme.colorScheme.surfaceVariant,
    texture: ImageBitmap? = null,
    extract: Boolean = true,
    format: SpatialMediaFormat = SpatialMediaFormat.VINYL,
    revealOnVisible: Boolean = true,
    playing: Boolean = false,
): Modifier {
    if (!enabled) return this
    val pose=LocalRecordPose.current
    val distance=LocalRecordDistance.current
    val selected=LocalRecordSelected.current
    val reduceMotion by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    var visible by remember { mutableStateOf(false) }
    val isSelected by remember(selected,extract) { derivedStateOf { extract && selected() } }
    val managed=LocalCrystalFocusManaged.current
    val target=if(!extract)0f else CrystalMotion.target(visible,isSelected,managed,playing,!revealOnVisible,reduceMotion)
    val spin=remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing,visible,reduceMotion,extract) {
        if(playing&&visible&&!reduceMotion&&extract) {
            var last=0L
            while(true)withFrameNanos { now ->
                if(last!=0L)spin.floatValue=CrystalMotion.rotation(spin.floatValue,(now-last)/1e9f)
                last=now
            }
        }
    }
    val extraction=animateFloatAsState(target,
        spring(dampingRatio=CrystalOptics.DAMPING,stiffness=CrystalOptics.ENTER_STIFFNESS),
        label="crystal-hinge-opening")
    val mesh=remember(format){crystalMeshes.getValue(format)}
    // Visibility is determined from clipped bounds, not lazy precomposition.
    // Only threshold transitions write state; scrolling does not update a
    // per-pixel Compose animation target.
    val visibilityModifier=if(extract && !reduceMotion)
        Modifier.onGloballyPositioned { coordinates ->
            if(coordinates.isAttached) {
                val b=coordinates.boundsInWindow()
                val next=CrystalOptics.visible(visible,CrystalOptics.fraction(
                    b.width,b.height,coordinates.size.width,coordinates.size.height))
                if(next!=visible)visible=next
            }
        } else Modifier
    return this.then(visibilityModifier).drawWithCache {
        val w=size.width;val h=size.height
        if(w<2f||h<2f) {
            onDrawWithContent { drawContent() }
        } else {
        val progress=extraction.value.coerceIn(0f,1f)
        val projection=RecordProjection.fit(w,h,recordYaw(pose()),RecordSpec.PITCH,0f,format,hinged=true)
        val rimPaths=crystalBandPaths(projection,mesh,format)
        val grooves=crystalGrooves(w,h)
        val grain=Path().apply {
            for(i in 0 until 420) {
                val x=CrystalOptics.grain(i,17)*w;val y=CrystalOptics.grain(i,43)*h
                addOval(Rect(x,y,x+.65f,y+.65f))
            }
        }
        val shadows=crystalShadowLayers(projection,format,0f,progress).map { patch -> path(patch.points.map { it.offset() }) to patch.alpha }
        // Real lid thickness: a second projected plane and edge strips share
        // the hinge transform. Draw behind the front optical detailing.
        val joint=CrystalHinge(format,progress)
        val contour=recordContour(segments=10)
        val lidEdges=contour.indices.map { i ->
            val a=contour[i];val b=contour[(i+1)%contour.size]
            val z=format.depth/2f;val low=z-CrystalHinge.LID_THICKNESS
            val points=listOf(
                RecordVec(a.x*format.width,a.y,z),RecordVec(b.x*format.width,b.y,z),
                RecordVec(b.x*format.width,b.y,low),RecordVec(a.x*format.width,a.y,low)
            ).map { projection.point(joint.point(it)).offset() }
            val normal=projection.rotate(joint.direction(RecordVec(a.nx,a.ny,0f)))
            val light=surfaceLighting(normal,format)
            path(points) to Color.White.copy(alpha=.08f+.40f*light*light)
        }
        onDrawWithContent {
        shadows.forEach { (outline,alpha) -> drawPath(outline,Color.Black.copy(alpha=alpha)) }
        // Black tray is the rear plane, not the front face.
        crystalPlane(projection,format,-format.depth/2f) { outline,pw,ph ->
            drawPath(outline,Color(CrystalSpec.TRAY_COLOR))
            val inset=CrystalSpec.TRAY_INSET
            drawRoundRect(Color(0xFF242932),topLeft=Offset(pw*inset,ph*inset),
                size=Size(pw*(1-2*inset),ph*(1-2*inset)),cornerRadius=CornerRadius(pw*.085f,ph*.085f),
                style=Stroke(max(.8f,pw*.005f)))
            for(i in 0..8) {
                val y=ph*(.13f+.092f*i)
                drawLine(Color(0xFF333943),Offset(pw*.025f,y),Offset(pw*.06f,y),max(.7f,pw*.002f))
            }
        }
        val floating=CrystalMotion.flight(progress)>.24f
        if(!floating)drawCrystalDisc(projection,progress,grooves,edge,format,spin.floatValue) { drawContent() }
        rimPaths.forEach { (path,color) -> drawPath(path,color) }
        lidEdges.forEach { (outline,color) -> drawPath(outline,color) }
        crystalPlane(projection,format,format.depth/2f,joint) { outline,pw,ph ->
            // A nearly untinted lid with thin optical seams; never obscure
            // the printed disc with a white rectangle or a broad grey bevel.
            drawPath(outline,Color.White.copy(alpha=CrystalSpec.SHELL_ALPHA))
            val unit=min(pw,ph)
            // Layered studio reflection on a slightly diffuse clear coat.
            // The specular response follows the lid normal, rather than a
            // white opaque overlay fixed to the screen.
            val normal=projection.rotate(joint.direction(RecordVec(0f,0f,1f)))
            val grazing=(1f-kotlin.math.abs(normal.z)).coerceIn(0f,1f).pow(2)
            val highlight=(.08f+grazing*.23f).coerceIn(0f,.36f)
            drawRect(Brush.linearGradient(
                0f to Color.White.copy(alpha=highlight*.25f),
                .18f to Color.Transparent,.38f to Color.White.copy(alpha=highlight),
                .43f to Color.White.copy(alpha=highlight*.35f),
                .48f to Color.Transparent,.79f to Color.Transparent,
                1f to Color(0xFFB7CDE1).copy(alpha=highlight*.65f),
                start=Offset(0f,0f),end=Offset(pw,ph*.84f)))
            drawPath(grain,Color.White.copy(alpha=CrystalOptics.COATING_GRAIN))
            for(rail in CrystalOptics.rails) {
                drawRoundRect(Color(rail.argb),
                    topLeft=Offset(pw*rail.x,ph*rail.y),
                    size=Size(pw*(rail.right-rail.x),ph*(rail.bottom-rail.y)),
                    cornerRadius=CornerRadius(unit*rail.radius,unit*rail.radius),
                    style=Stroke(max(.45f,unit*rail.stroke)))
            }
            for(line in CrystalOptics.seams+CrystalOptics.glints) {
                drawLine(Color(line.argb),Offset(pw*line.x,ph*line.y),
                    Offset(pw*line.right,ph*line.bottom),max(.45f,unit*line.stroke))
            }
            drawPath(outline,Color(0x9FFFFFFF),style=Stroke(max(.55f,unit*.0028f)))
            val shade=.12f*kotlin.math.abs(distance()).coerceIn(0f,1f)
            if(shade>0f)drawPath(outline,Color.Black.copy(alpha=shade))
        }
        if(floating)drawCrystalDisc(projection,progress,grooves,edge,format,spin.floatValue) { drawContent() }
        }
        }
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
