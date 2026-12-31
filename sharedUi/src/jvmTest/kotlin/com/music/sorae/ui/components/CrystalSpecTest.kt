package com.music.sorae.ui.components

import org.junit.Assert.*
import org.junit.Test

class CrystalSpecTest {
    @Test fun onlyUltraQuality() {
        assertEquals(listOf(SpatialQuality.ULTRA), SpatialQuality.entries.toList())
        assertEquals(2048, CrystalSpec.MAX_TEXTURE)
        assertEquals(1, CrystalSpec.MAX_NATIVE_SCENES)
    }
    @Test fun everyFormatUsesAnAnnularDiscAndFitsExtraction() {
        for(format in SpatialMediaFormat.entries) {
            assertTrue(format.discRadius < format.width/2f)
            assertTrue(format.hubRadius > 0f)
            assertEquals(0f,format.discOffset(0f),.00001f)
            val vertices=recordDiscMesh(format=format).vertices
            assertTrue(vertices.all { kotlin.math.hypot(it.x,it.y) >= format.hubRadius-.0001f })
            for(progress in listOf(0f,.5f,1f)) {
                val p=RecordProjection.fit(800f,800f,RecordSpec.YAW,RecordSpec.PITCH,progress,format)
                for(v in vertices) {
                    val point=p.point(RecordVec(v.x+format.discOffset(progress),v.y,v.z))
                    assertTrue(point.x in 0f..800f)
                    assertTrue(point.y in 0f..800f)
                }
            }
        }
    }
    @Test fun projectionIsStableAcrossRepeatedScrollAndExtraction() {
        for(format in SpatialMediaFormat.entries) {
            for(i in 0..120) {
                val pose=-1f+2f*i/120f
                val extraction=(i%21)/20f
                val yaw=recordYaw(pose)
                val a=RecordProjection.fit(420f,440f,yaw,RecordSpec.PITCH,extraction,format)
                val b=RecordProjection.fit(420f,440f,yaw,RecordSpec.PITCH,extraction,format)
                assertEquals(a.scale,b.scale,0f)
                assertEquals(a.centerX,b.centerX,0f)
                assertEquals(a.centerY,b.centerY,0f)
                assertTrue(a.scale.isFinite() && a.scale>0f)
                val disc=recordDiscMesh(format=format)
                for(v in disc.vertices) {
                    val pt=a.point(RecordVec(v.x+format.discOffset(extraction),v.y,v.z))
                    assertTrue(pt.x.isFinite()&&pt.y.isFinite())
                    assertTrue(pt.x in 0f..420f && pt.y in 0f..440f)
                }
            }
        }
    }
    @Test fun transparentMaterialsAndOriginalPose() {
        assertTrue(CrystalSpec.SHELL_ALPHA in .01f.. .25f)
        assertTrue(CrystalSpec.RIM_ALPHA in .1f.. .8f)
        assertEquals(24f,recordYaw(0f),.0001f)
        assertEquals(-18f,RecordSpec.PITCH,.0001f)
    }
}
