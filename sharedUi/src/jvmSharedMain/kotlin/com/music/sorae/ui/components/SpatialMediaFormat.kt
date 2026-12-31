package com.music.sorae.ui.components

/** Crystal Engine: existing record/DVD silhouette and a square jewel case.
 * All formats use the same clear shell, printed disc and black tray materials. */
enum class SpatialMediaFormat(val width: Float,val depth: Float,val discRadius: Float) {
    VINYL(1f,.105f,.455f),
    DVD(.71f,.075f,.315f),
    CD(1f,.085f,.445f);
    fun discOffset(progress: Float): Float =
        (width/2-discRadius+2*discRadius*.45f)*progress.coerceIn(0f,1f)
    val hubRadius: Float get() = discRadius * .105f
}

/** One material/geometry contract for native and projected exports. */
internal object CrystalSpec {
    const val MAX_TEXTURE = 2048
    const val SHELL_ROUGHNESS = .115f
    const val SHELL_ALPHA = .036f
    const val RIM_ALPHA = .24f
    const val TRAY_INSET = .035f
    const val TRAY_COLOR = 0xFF080A0D.toInt()
    const val DISC_METALLIC = .22f
    const val DISC_ROUGHNESS = .15f
    const val FPS_LIMIT = 60
    const val READBACK_PERIOD_NS = 33_333_334L
    /** Only one native scene may be live on the dedicated GL thread. */
    const val MAX_NATIVE_SCENES = 1
}
