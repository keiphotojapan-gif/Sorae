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
    @Test fun transparentMaterialsAndOriginalPose() {
        assertTrue(CrystalSpec.SHELL_ALPHA in .01f.. .25f)
        assertTrue(CrystalSpec.RIM_ALPHA in .1f.. .8f)
        assertEquals(24f,recordYaw(0f),.0001f)
        assertEquals(-18f,RecordSpec.PITCH,.0001f)
    }
}
