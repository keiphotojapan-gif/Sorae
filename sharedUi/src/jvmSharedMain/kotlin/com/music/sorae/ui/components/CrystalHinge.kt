package com.music.sorae.ui.components

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Local mechanical joint: left hinge stays fixed; only the lid moves. */
internal class CrystalHinge(val format: SpatialMediaFormat, progress: Float) {
    val angle = -92f * progress.coerceIn(0f,1f)
    val pivot = RecordVec(-format.width/2f,0f,format.depth/2f-.007f)
    private val c=cos(angle*PI/180).toFloat()
    private val s=sin(angle*PI/180).toFloat()
    fun direction(v:RecordVec)=RecordVec(c*v.x+s*v.z,v.y,-s*v.x+c*v.z)
    fun point(v:RecordVec)=pivot+direction(RecordVec(v.x-pivot.x,v.y-pivot.y,v.z-pivot.z))
    fun plane(p:RecordProjection,origin:RecordVec,u:RecordVec,v:RecordVec)=
        p.plane(point(origin),direction(u),direction(v))
    companion object {
        const val LID_THICKNESS=.014f
        fun lidZ(format:SpatialMediaFormat)=format.depth/2f-LID_THICKNESS/2f
    }
}
