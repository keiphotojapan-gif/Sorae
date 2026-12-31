package com.music.sorae.ui.components

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Hinge opens before the disc rises; closing follows the reverse path. */
internal object CrystalMotion {
    fun target(visible:Boolean,selected:Boolean,managed:Boolean,playing:Boolean,hero:Boolean,reduced:Boolean):Float =
        if(reduced || !visible) 0f
        else if(playing || selected) 1f
        else if(managed || hero) 0f
        else CrystalOptics.VISIBLE_EXTRACTION
    fun flight(progress:Float):Float {
        val t=((progress-.53f)/.47f).coerceIn(0f,1f)
        return t*t*(3f-2f*t)
    }
    fun rotation(angle:Float,elapsedSeconds:Float):Float =
        (angle+elapsedSeconds.coerceIn(0f,.05f)*36f)%360f
}

/** A physical disc rigid transform. The center rises and moves toward the
 * viewer; the printed label spins around the tilted disc's own normal. */
internal class CrystalDiscPose(format:SpatialMediaFormat,progress:Float,spin:Float=0f) {
    val flight=CrystalMotion.flight(progress)
    val center=RecordVec(format.width*.16f*flight,.15f*flight,.30f*flight)
    val tiltX=12f*flight
    val tiltY=-10f*flight
    val angle=spin
    private fun radians(v:Float)=v*PI/180
    private val cx=cos(radians(tiltX)).toFloat();private val sx=sin(radians(tiltX)).toFloat()
    private val cy=cos(radians(tiltY)).toFloat();private val sy=sin(radians(tiltY)).toFloat()
    private val cz=cos(radians(angle)).toFloat();private val sz=sin(radians(angle)).toFloat()
    fun direction(v:RecordVec):RecordVec {
        val x=cz*v.x-sz*v.y;val y=sz*v.x+cz*v.y
        val a=cx*y-sx*v.z;val b=sx*y+cx*v.z
        return RecordVec(cy*x+sy*b,a,-sy*x+cy*b)
    }
    fun point(v:RecordVec)=center+direction(v)
    fun plane(p:RecordProjection,origin:RecordVec,u:RecordVec,v:RecordVec)=
        p.plane(point(origin),direction(u),direction(v))
}
