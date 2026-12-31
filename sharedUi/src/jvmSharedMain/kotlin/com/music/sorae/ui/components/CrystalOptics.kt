package com.music.sorae.ui.components

/**
 * Original, normalized jewel-case detailing. Geometry is shared by the
 * projected UI, Filament's fixed lid atlas, and Android story exports.
 * Fine specular lines are an artistic approximation of molded clear
 * polystyrene, not a claim of physically traced refraction.
 */
internal data class CrystalRail(
    val x: Float,val y: Float,val right: Float,val bottom: Float,
    val radius: Float,val stroke: Float,val argb: Int,
)
internal data class CrystalSeam(
    val x: Float,val y: Float,val right: Float,val bottom: Float,
    val stroke: Float,val argb: Int,
)
internal object CrystalOptics {
    const val LID_ATLAS = 2048
    const val ENTER = .62f
    const val EXIT = .28f
    const val VISIBLE_EXTRACTION = .82f
    const val ENTER_STIFFNESS = 155f
    const val DAMPING = .87f
    const val GROOVES = 96
    const val TRANSMISSION = .91
    const val IOR = 1.59
    const val COATING_ATLAS = 512
    const val COATING_GRAIN = .034f

    /** Deterministic microstructure, reused by both rendering paths. */
    fun grain(x:Int,y:Int):Float {
        var v=x*73856093 xor y*19349663
        v=(v xor (v ushr 13))*1274126177
        return ((v ushr 16) and 255)/255f
    }

    /** Hysteresis avoids rapid retriggers around a viewport boundary. */
    fun visible(previous: Boolean, fraction: Float): Boolean =
        fraction.coerceIn(0f,1f) >= if(previous) EXIT else ENTER

    fun extraction(visible: Boolean, selected: Boolean, reduced: Boolean): Float =
        if(reduced || !visible) 0f else if(selected) 1f else VISIBLE_EXTRACTION

    fun fraction(clippedWidth: Float,clippedHeight: Float,width: Int,height: Int): Float {
        if(width<=0||height<=0||!clippedWidth.isFinite()||!clippedHeight.isFinite())return 0f
        return (clippedWidth.coerceIn(0f,width.toFloat())/width)*
            (clippedHeight.coerceIn(0f,height.toFloat())/height)
    }

    // Thin opposing bright/dark edges, injection seams, hollow hinge
    // barrels, two retaining tabs, corner welds and latch guides.
    val rails: List<CrystalRail> = buildList {
        add(CrystalRail(.005f,.005f,.995f,.995f,.029f,.0040f,0xB0FFFFFF.toInt()))
        add(CrystalRail(.011f,.011f,.989f,.989f,.027f,.0017f,0x9AEAF6FF.toInt()))
        add(CrystalRail(.021f,.021f,.979f,.979f,.020f,.0032f,0x76000000))
        add(CrystalRail(.026f,.026f,.974f,.974f,.019f,.0023f,0x9BD9E8EF.toInt()))
        add(CrystalRail(.039f,.038f,.961f,.962f,.015f,.0013f,0x65FFFFFF))
        add(CrystalRail(.055f,.046f,.950f,.954f,.010f,.0012f,0x3EFFFFFF))
        for(y in listOf(.085f,.43f,.775f)) {
            add(CrystalRail(.006f,y,.041f,y+.14f,.007f,.0030f,0xB0E4F3FF.toInt()))
            add(CrystalRail(.011f,y+.008f,.035f,y+.132f,.004f,.0016f,0xA0000000.toInt()))
            add(CrystalRail(.015f,y+.016f,.030f,y+.124f,.003f,.0012f,0x6DFFFFFF))
        }
        for(y in listOf(.21f,.72f)) {
            add(CrystalRail(.938f,y,.986f,y+.052f,.007f,.0026f,0xA4F2F7FF.toInt()))
            add(CrystalRail(.947f,y+.009f,.975f,y+.043f,.004f,.0015f,0x85000000.toInt()))
        }
        for(x in listOf(.055f,.872f)) for(y in listOf(.012f,.957f)) {
            add(CrystalRail(x,y,x+.071f,y+.026f,.004f,.0018f,0xA5FFFFFF.toInt()))
        }
    }
    val seams: List<CrystalSeam> = buildList {
        add(CrystalSeam(.045f,.055f,.045f,.945f,.0022f,0xB9FFFFFF.toInt()))
        add(CrystalSeam(.050f,.06f,.050f,.94f,.0018f,0x90000000.toInt()))
        add(CrystalSeam(.064f,.055f,.064f,.945f,.0014f,0x65EAF6FF))
        for(y in listOf(.017f,.983f)) {
            add(CrystalSeam(.115f,y,.86f,y,.0014f,0x76FFFFFF))
            for(i in 0..9) {
                val x=.13f+i*.08f
                add(CrystalSeam(x,y-.005f,x,y+.005f,.0013f,0x68FFFFFF))
            }
        }
        for(y in listOf(.102f,.118f,.452f,.468f,.802f,.818f)) {
            add(CrystalSeam(.008f,y,.039f,y,.0018f,0xA8FFFFFF.toInt()))
        }
        for(x in listOf(.015f,.985f)) for(y in listOf(.056f,.944f)) {
            add(CrystalSeam(x-.008f,y,x+.008f,y,.0022f,0xC4FFFFFF.toInt()))
        }
    }
    /** Narrow, separated studio streaks rather than a cloudy full-face tint. */
    val glints = listOf(
        CrystalSeam(.075f,.047f,.36f,.047f,.0023f,0xC8FFFFFF.toInt()),
        CrystalSeam(.052f,.19f,.052f,.36f,.0030f,0xB4FFFFFF.toInt()),
        CrystalSeam(.68f,.975f,.93f,.975f,.0024f,0xD2FFFFFF.toInt()),
        CrystalSeam(.974f,.64f,.974f,.86f,.0020f,0x90FFFFFF.toInt()),
    )
}
