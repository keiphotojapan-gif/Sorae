package com.music.sorae.ui.components

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Molded details have actual volume and continuous vertex normals. Coordinates
 * remain inside the established case envelope, in the same physical space as
 * the optical disc (no extra DVD width scaling in the glTF exporter). */
internal data class CrystalPart(val name: String,val material: Int,val primitive: RecordPrimitive)
internal const val CLEAR_MOLDING_MATERIAL=4
internal const val DARK_MOLDING_MATERIAL=5

internal fun crystalDetailMeshes(format: SpatialMediaFormat): List<CrystalPart> {
    val clear=ArrayList<RecordPrimitive>()
    val dark=ArrayList<RecordPrimitive>()
    val lid=ArrayList<RecordPrimitive>()
    val width=format.width
    val half=format.depth/2f
    fun box(target: MutableList<RecordPrimitive>,x:Float,y:Float,z:Float,w:Float,h:Float,d:Float) {
        for(part in recordMesh(6,1f)) {
            target.add(RecordPrimitive(part.vertices.map { v ->
                val nx=v.nx/w;val ny=v.ny/h;val nz=v.nz/d
                val norm=sqrt(nx*nx+ny*ny+nz*nz).coerceAtLeast(.0001f)
                RecordVertex(x+v.x*w,y+v.y*h,z+v.z*d,nx/norm,ny/norm,nz/norm,v.u,v.v)
            },part.indices))
        }
    }
    fun annulus(target: MutableList<RecordPrimitive>,x:Float,y:Float,z:Float,r:Float,inner:Float,depth:Float,hinge:Boolean=false) {
        val n=40
        val vertices=ArrayList<RecordVertex>()
        val indices=ArrayList<Int>()
        fun ring(radius:Float,axial:Float,radialNormal:Float,axisNormal:Float):Int {
            val start=vertices.size
            for(i in 0..n) {
                val a=2*PI*i/n;val c=cos(a).toFloat();val s=sin(a).toFloat()
                // Right-handed rotation around X: local Z becomes +Y.
                val px=radius*c;val py=radius*s
                val nx=c*radialNormal;val ny=s*radialNormal
                vertices.add(if(hinge)RecordVertex(x+px,y+axial,z-py,nx,axisNormal,-ny,.5f+.5f*c,.5f-.5f*s)
                    else RecordVertex(x+px,y+py,z+axial,nx,ny,axisNormal,.5f+.5f*c,.5f-.5f*s))
            }
            return start
        }
        fun join(a:Int,b:Int,reverse:Boolean) {
            for(i in 0 until n) {
                val p=a+i;val q=b+i
                if(reverse)indices.addAll(listOf(p,p+1,q,p+1,q+1,q))
                else indices.addAll(listOf(p,q,p+1,p+1,q,q+1))
            }
        }
        val d=depth/2f
        join(ring(inner,d,0f,1f),ring(r,d,0f,1f),false)
        join(ring(inner,-d,0f,-1f),ring(r,-d,0f,-1f),true)
        join(ring(r,d,1f,0f),ring(r,-d,1f,0f),false)
        join(ring(inner,d,-1f,0f),ring(inner,-d,-1f,0f),true)
        target.add(RecordPrimitive(vertices,indices.toIntArray()))
    }
    // Inner tray raised from the back plate; real grooves are the gaps
    // between stepped rails, not white rectangles baked into a cover.
    val trayZ=-half+.008f
    box(dark,0f,.462f,trayZ,width*.91f,.021f,.016f)
    box(dark,0f,-.462f,trayZ,width*.91f,.021f,.016f)
    for(x in listOf(-.467f,.467f))box(dark,width*x,0f,trayZ,width*.022f,.90f,.016f)
    // Lid's stepped perimeter and opposing bright/dark bevels.
    val lidZ=half-.013f
    for(y in listOf(-.472f,.472f))box(lid,0f,y,lidZ,width*.92f,.010f,.018f)
    for(x in listOf(-.472f,.472f))box(lid,width*x,0f,lidZ,width*.011f,.92f,.018f)
    for(y in listOf(-.448f,.448f))box(lid,0f,y,lidZ-.006f,width*.86f,.006f,.010f)
    // Three hollow hinge barrels; their bores and round normals catch
    // light differently from the front sheet as the case rotates.
    val hingeR=minOf(width*.015f,half*.42f)
    for(y in listOf(-.33f,0f,.33f)) {
        annulus(clear,-width*.462f,y,half*.20f,hingeR,hingeR*.53f,.118f,hinge=true)
        box(lid,-width*.448f,y,lidZ,width*.033f,.108f,.015f)
    }
    for(y in listOf(-.255f,.255f)) {
        box(lid,width*.458f,y,lidZ,width*.043f,.048f,.019f)
        box(lid,width*.448f,y-.012f,lidZ-.012f,width*.024f,.016f,.011f)
    }
    // Fixed hub is physically behind the movable disc, with separate
    // raised concentric rings and six molded retaining teeth.
    val hub=format.hubRadius
    annulus(dark,0f,0f,-half+.014f,hub*1.83f,hub*.72f,.020f)
    annulus(clear,0f,0f,-half+.024f,hub*1.28f,hub*.77f,.010f)
    for(i in 0..5) {
        val a=2*PI*i/6
        box(dark,cos(a).toFloat()*hub*.84f,sin(a).toFloat()*hub*.84f,-half+.022f,hub*.32f,hub*.32f,.014f)
    }
    fun merge(parts:List<RecordPrimitive>):RecordPrimitive {
        val vertices=ArrayList<RecordVertex>();val indices=ArrayList<Int>()
        for(part in parts) {
            val offset=vertices.size
            vertices.addAll(part.vertices)
            part.indices.forEach { indices.add(it+offset) }
        }
        check(vertices.size<65536)
        return RecordPrimitive(vertices,indices.toIntArray())
    }
    return listOf(CrystalPart("ClearMoldings",CLEAR_MOLDING_MATERIAL,merge(clear)),
        CrystalPart("TrayMoldings",DARK_MOLDING_MATERIAL,merge(dark)),
        CrystalPart("LidMoldings",CLEAR_MOLDING_MATERIAL,merge(lid)))
}

/** Ground silhouette of each actual object, projected along the same studio
 * light direction as Filament. Contact shadow is separately weighted near
 * the floor. This is a transparent-compositing shadow approximation, not
 * a native invisible shadow-receiver material. */
internal data class CrystalShadowPatch(val points:List<RecordScreenPoint>,val alpha:Float)
internal fun crystalShadowLayers(p:RecordProjection,format:SpatialMediaFormat,progress:Float,lidProgress:Float=0f):List<CrystalShadowPatch> {
    val corners=recordContour(segments=4)
    val case=buildList {
        for(v in corners)for(z in listOf(-format.depth/2f,format.depth/2f))add(p.rotate(RecordVec(v.x*format.width,v.y,z)))
    }
    val flight=CrystalDiscPose(format,lidProgress)
    val disc=List(48){i ->
        val a=2*PI*i/48
        val v=RecordVec(format.discRadius*cos(a).toFloat(),format.discRadius*sin(a).toFloat(),0f)
        p.rotate(if(lidProgress>0f)flight.point(v) else v+RecordVec(format.discOffset(progress),0f,0f))
    }
    val hinge=CrystalHinge(format,lidProgress)
    val lid=corners.map { v -> p.rotate(hinge.point(RecordVec(v.x*format.width,v.y,format.depth/2f))) }
    val floor=minOf(case.minOf{it.y},disc.minOf{it.y})-.016f
    fun hull(points:List<RecordScreenPoint>):List<RecordScreenPoint> {
        val sorted=points.distinct().sortedWith(compareBy<RecordScreenPoint>{it.x}.thenBy{it.y})
        if(sorted.size<3)return sorted
        fun cross(a:RecordScreenPoint,b:RecordScreenPoint,c:RecordScreenPoint)=
            (b.x-a.x)*(c.y-a.y)-(b.y-a.y)*(c.x-a.x)
        fun chain(seq:List<RecordScreenPoint>):List<RecordScreenPoint> {
            val out=ArrayList<RecordScreenPoint>()
            for(v in seq) {
                while(out.size>=2&&cross(out[out.size-2],out.last(),v)<=0f)out.removeAt(out.lastIndex)
                out.add(v)
            }
            return out
        }
        return chain(sorted).dropLast(1)+chain(sorted.asReversed()).dropLast(1)
    }
    fun silhouette(vertices:List<RecordVec>,light:Boolean):List<RecordScreenPoint> =
        hull(vertices.map { v ->
            val travel=(v.y-floor).coerceAtLeast(0f)/.65f
            p.projectRotated(RecordVec(v.x-(if(light) .35f*travel else 0f),floor,v.z-(if(light) travel else 0f)))
        })
    val result=ArrayList<CrystalShadowPatch>()
    fun feather(points:List<RecordScreenPoint>,radius:Float,opacity:Float) {
        if(points.size<3)return
        val cx=points.map{it.x}.average().toFloat()
        val cy=points.map{it.y}.average().toFloat()
        for(i in 8 downTo 1) {
            val spread=radius*i/8
            val expanded=points.map { v ->
                val dx=v.x-cx;val dy=(v.y-cy)*2.2f
                val len=sqrt(dx*dx+dy*dy).coerceAtLeast(.001f)
                RecordScreenPoint(v.x+dx/len*spread,v.y+dy/len*spread*.48f)
            }
            result.add(CrystalShadowPatch(expanded,opacity*(9-i)/36f))
        }
    }
    feather(silhouette(case,true),p.scale*.065f,.16f)
    feather(silhouette(disc,true),p.scale*(.055f+.045f*flight.flight),.10f-.025f*flight.flight)
    if(lidProgress>.01f)feather(silhouette(lid,true),p.scale*.080f,.085f)
    val low=(case+disc).filter{it.y-floor<.16f}
    feather(silhouette(low,false),p.scale*.030f,.23f)
    return result
}
