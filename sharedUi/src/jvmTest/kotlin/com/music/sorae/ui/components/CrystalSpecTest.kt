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
    @Test fun viewportRevealHysteresisAndReducedMotion() {
        assertFalse(CrystalOptics.visible(false,.61f))
        assertTrue(CrystalOptics.visible(false,.62f))
        assertTrue(CrystalOptics.visible(true,.30f))
        assertFalse(CrystalOptics.visible(true,.27f))
        assertEquals(.82f,CrystalOptics.extraction(true,false,false),.0001f)
        assertEquals(1f,CrystalOptics.extraction(true,true,false),.0001f)
        assertEquals(0f,CrystalOptics.extraction(false,true,false),.0001f)
        assertEquals(0f,CrystalOptics.extraction(true,true,true),.0001f)
        assertEquals(.5f,CrystalOptics.fraction(100f,50f,100,100),.0001f)
        assertEquals(0f,CrystalOptics.fraction(100f,50f,0,100),.0001f)
    }
    @Test fun thinOpticsStayWithinAtlas() {
        assertEquals(2048,CrystalOptics.LID_ATLAS)
        assertTrue(CrystalSpec.SHELL_ALPHA < .04f)
        assertTrue(CrystalOptics.rails.all { it.x>=0f && it.y>=0f && it.right<=1f && it.bottom<=1f && it.stroke<=.004f })
        assertTrue((CrystalOptics.seams+CrystalOptics.glints).all { it.x in 0f..1f && it.right in 0f..1f && it.y in 0f..1f && it.bottom in 0f..1f })
    }

    @Test fun physicalMoldingsHaveVolumeAndValidNormals() {
        for(format in SpatialMediaFormat.entries) {
            val parts=crystalDetailMeshes(format)
            assertEquals(listOf("ClearMoldings","TrayMoldings","LidMoldings"),parts.map {it.name})
            assertEquals(listOf(CLEAR_MOLDING_MATERIAL,DARK_MOLDING_MATERIAL,CLEAR_MOLDING_MATERIAL),parts.map {it.material})
            for(part in parts) {
                val mesh=part.primitive
                assertTrue(mesh.vertices.size in 100..65535)
                assertTrue(mesh.indices.size%3==0 && mesh.indices.all { it in mesh.vertices.indices })
                assertTrue(mesh.vertices.maxOf{it.z}-mesh.vertices.minOf{it.z}>.005f)
                for(v in mesh.vertices) {
                    assertTrue(kotlin.math.abs(v.x)<=format.width/2f+.0001f)
                    assertTrue(kotlin.math.abs(v.y)<=.5001f)
                    assertTrue(kotlin.math.abs(v.z)<=format.depth/2f+.0001f)
                    assertEquals(1f,v.nx*v.nx+v.ny*v.ny+v.nz*v.nz,.0002f)
                }
            }
        }
    }
    @Test fun shadowFollowsPoseAndDiscInsteadOfFixedEllipse() {
        for(format in SpatialMediaFormat.entries) {
            val a=RecordProjection.fit(800f,800f,24f,-18f,0f,format)
            val b=RecordProjection.fit(800f,800f,32f,-18f,1f,format)
            val before=crystalShadowLayers(a,format,0f)
            val after=crystalShadowLayers(b,format,1f)
            assertTrue(before.size>=16 && after.size>=16)
            assertNotEquals(before,after)
            for(patch in before+after) {
                assertTrue(patch.alpha>0f && patch.alpha<.1f)
                assertTrue(patch.points.size>=3)
                assertTrue(patch.points.all{it.x.isFinite()&&it.y.isFinite()})
            }
        }
    }
    @Test fun hingePreservesPivotAndDiscWhileLidOpens() {
        for(format in SpatialMediaFormat.entries) {
            val closed=CrystalHinge(format,0f)
            val opened=CrystalHinge(format,1f)
            assertEquals(-92f,opened.angle,.0001f)
            val pivot=opened.pivot
            val locked=opened.point(pivot)
            assertEquals(pivot.x,locked.x,.0001f)
            assertEquals(pivot.z,locked.z,.0001f)
            val edge=RecordVec(format.width/2f,0f,pivot.z)
            assertEquals(edge.x,closed.point(edge).x,.0001f)
            assertTrue(opened.point(edge).z>edge.z+format.width*.9f)
            val d=opened.point(edge)
            assertEquals(format.width,kotlin.math.hypot(d.x-pivot.x,d.z-pivot.z),.0001f)
            val fixed=recordDiscMesh(format=format).vertices
            for(pose in listOf(-1f,0f,1f)) {
                val p=RecordProjection.fit(420f,440f,recordYaw(pose),RecordSpec.PITCH,0f,format,hinged=true)
                for(step in 0..20) {
                    val joint=CrystalHinge(format,step/20f)
                    for(v in recordContour(segments=8)) {
                        val pt=p.point(joint.point(RecordVec(v.x*format.width,v.y,format.depth/2f)))
                        assertTrue(pt.x in 0f..420f && pt.y in 0f..440f)
                    }
                    assertTrue(fixed.all { v ->
                        val pt=p.point(RecordVec(v.x,v.y,v.z))
                        pt.x in 0f..420f && pt.y in 0f..440f
                    })
                }
                assertNotEquals(crystalShadowLayers(p,format,0f,0f),crystalShadowLayers(p,format,0f,1f))
            }
        }
    }
    @Test fun focusFlightAndSpinContract() {
        assertEquals(0f,CrystalMotion.target(true,false,true,false,false,false),0f)
        assertEquals(0f,CrystalMotion.target(false,true,true,true,false,false),0f)
        assertEquals(1f,CrystalMotion.target(true,false,true,true,false,false),0f)
        assertEquals(0f,CrystalMotion.target(true,true,true,true,false,true),0f)
        assertEquals(0f,CrystalMotion.flight(.5f),0f)
        assertEquals(1f,CrystalMotion.flight(1f),0f)
        assertEquals(1f,CrystalMotion.rotation(359.2f,.05f),.001f)
        for(format in SpatialMediaFormat.entries) {
            val closed=CrystalDiscPose(format,0f)
            val open=CrystalDiscPose(format,1f,180f)
            assertEquals(0f,closed.center.z,0f)
            assertTrue(open.center.z>format.depth/2f && open.center.y>0f)
            val v=RecordVec(format.discRadius,0f,0f)
            val n=open.direction(v)
            assertEquals(format.discRadius,kotlin.math.sqrt(n.x*n.x+n.y*n.y+n.z*n.z),.0001f)
            for(pose in listOf(-1f,0f,1f)) {
                val p=RecordProjection.fit(420f,440f,recordYaw(pose),RecordSpec.PITCH,0f,format,hinged=true)
                val vertices=recordDiscMesh(format=format).vertices
                for(i in 0..20) {
                    val d=CrystalDiscPose(format,i/20f,90f)
                    for(vertex in vertices) {
                        val pt=p.point(d.point(RecordVec(vertex.x,vertex.y,vertex.z)))
                        assertTrue(pt.x in 0f..420f && pt.y in 0f..440f)
                    }
                }
            }
        }
    }
    @Test fun coatingIsDeterministicAndTransmits() {
        assertTrue(CrystalOptics.TRANSMISSION in .8.. .99)
        assertTrue(CrystalOptics.IOR in 1.4..1.65)
        assertEquals(CrystalOptics.grain(91,12),CrystalOptics.grain(91,12),0f)
        assertTrue((0..100).map{CrystalOptics.grain(it,42)}.distinct().size>50)
    }
}
