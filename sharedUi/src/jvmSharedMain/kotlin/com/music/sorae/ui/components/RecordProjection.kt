package com.music.sorae.ui.components

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.min

internal data class RecordVec(val x: Float,val y: Float,val z: Float) {
    operator fun plus(v: RecordVec) = RecordVec(x+v.x,y+v.y,z+v.z)
    operator fun times(k: Float) = RecordVec(x*k,y*k,z*k)
}
internal data class RecordScreenPoint(val x: Float,val y: Float)

/** Shared, perspective-correct projection for every face, edge and vinyl.
 * Coordinates are in unit-width object space; the camera never touches the model. */
internal class RecordProjection(
    yaw: Float,pitch: Float,
    val centerX: Float,val centerY: Float,val scale: Float,
    val camera: Float = 3.6f,
) {
    private val cy = cos(yaw*PI/180).toFloat()
    private val sy = sin(yaw*PI/180).toFloat()
    private val cp = cos(pitch*PI/180).toFloat()
    private val sp = sin(pitch*PI/180).toFloat()

    fun rotate(v: RecordVec): RecordVec {
        val y = cp*v.y-sp*v.z
        val z = sp*v.y+cp*v.z
        return RecordVec(cy*v.x+sy*z,y,-sy*v.x+cy*z)
    }
    fun point(v: RecordVec): RecordScreenPoint = projectRotated(rotate(v))

    /** Project a world-space point that is already rotated, e.g. the floor. */
    fun projectRotated(r: RecordVec): RecordScreenPoint {
        val d = 1f-r.z/camera
        return RecordScreenPoint(centerX+scale*r.x/d,centerY-scale*r.y/d)
    }

    /** Column-major 4x4 homography, consumed by Compose Canvas.concat.
     * Exactly the same projection as point(); no independently positioned face. */
    fun plane(origin: RecordVec, u: RecordVec, v: RecordVec): FloatArray {
        val a = rotate(origin)
        val b = rotate(u)
        val c = rotate(v)
        val d0 = 1f-a.z/camera
        val dx = -b.z/camera
        val dy = -c.z/camera
        return floatArrayOf(
            centerX*dx+scale*b.x,centerY*dx-scale*b.y,0f,dx,
            centerX*dy+scale*c.x,centerY*dy-scale*c.y,0f,dy,
            0f,0f,1f,0f,
            centerX*d0+scale*a.x,centerY*d0-scale*a.y,0f,d0,
        )
    }

    companion object {
        // Object-space bounds are immutable, reused by every card and pose.
        private val caseContour=recordContour(segments=8)
        private val discContour=List(48) { i ->
            val a=i*2*PI/48
            RecordVec(cos(a).toFloat(),sin(a).toFloat(),0f)
        }
        /** Fit the actual projected bounds, including vinyl at any extraction
         * progress. Smooth interpolation of the pose means no abrupt resize. */
        fun fit(width: Float,height: Float,yaw: Float,pitch: Float,extraction: Float, format: SpatialMediaFormat = SpatialMediaFormat.VINYL, hinged: Boolean = false): RecordProjection {
            val unit = RecordProjection(yaw,pitch,0f,0f,1f)
            val half = format.depth/2f
            var l=Float.POSITIVE_INFINITY;var r=Float.NEGATIVE_INFINITY
            var t=Float.POSITIVE_INFINITY;var b=Float.NEGATIVE_INFINITY
            fun include(v: RecordVec) {
                val p=unit.point(v)
                l=minOf(l,p.x);r=maxOf(r,p.x)
                t=minOf(t,p.y);b=maxOf(b,p.y)
            }
            for(p in caseContour) {
                include(RecordVec(p.x*format.width,p.y,-half))
                include(RecordVec(p.x*format.width,p.y,half))
            }
            // Reserve the same envelope throughout opening, so the base
            // does not jump or resize as the lid rotates. Include intermediate
            // angles because perspective extrema need not be at the endpoints.
            if(hinged) for(step in 0..8) {
                val joint=CrystalHinge(format,step/8f)
                for(v in caseContour) for(z in listOf(format.depth/2f,format.depth/2f-CrystalHinge.LID_THICKNESS))
                    include(joint.point(RecordVec(v.x*format.width,v.y,z)))
            }
            if(hinged) {
                for(step in 0..12) {
                    val disc=CrystalDiscPose(format,step/12f)
                    for(v in discContour) include(disc.point(RecordVec(format.discRadius*v.x,format.discRadius*v.y,0f)))
                }
            } else {
                val slide=format.discOffset(extraction)
                for(p in discContour)include(RecordVec(slide+format.discRadius*p.x,format.discRadius*p.y,0f))
            }
            val s = min(width*.96f/(r-l).coerceAtLeast(.001f),height*.90f/(b-t).coerceAtLeast(.001f))
            return RecordProjection(yaw,pitch,width/2f-(l+r)*s/2f,height*.48f-(t+b)*s/2f,s)
        }
    }
}
