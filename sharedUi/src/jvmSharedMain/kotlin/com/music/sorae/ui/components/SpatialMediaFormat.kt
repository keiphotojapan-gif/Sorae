package com.music.sorae.ui.components

/** Case height is the unit. DVD uses the proportions of a tall keep case. */
enum class SpatialMediaFormat(val width: Float,val depth: Float,val discRadius: Float) {
    VINYL(1f,.18f,.455f),
    DVD(.71f,.075f,.315f);
    fun discOffset(progress: Float): Float =
        (width/2-discRadius+2*discRadius*.45f)*progress.coerceIn(0f,1f)
}
