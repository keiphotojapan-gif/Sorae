package com.music.sorae.ui.components

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import kotlin.math.min

/** Native atlas and software exports use the identical molded lid pattern.
 * Draw only the fine optical marks; the caller supplies the clear face. */
internal fun drawCrystalOptics(canvas: Canvas,w: Float,h: Float,paint: Paint) {
    val unit=min(w,h)
    paint.shader=null
    paint.style=Paint.Style.STROKE
    val bounds=RectF()
    for(rail in CrystalOptics.rails) {
        paint.color=rail.argb
        paint.strokeWidth=(unit*rail.stroke).coerceAtLeast(.45f)
        bounds.set(w*rail.x,h*rail.y,w*rail.right,h*rail.bottom)
        canvas.drawRoundRect(bounds,unit*rail.radius,unit*rail.radius,paint)
    }
    for(line in CrystalOptics.seams+CrystalOptics.glints) {
        paint.color=line.argb
        paint.strokeWidth=(unit*line.stroke).coerceAtLeast(.45f)
        canvas.drawLine(w*line.x,h*line.y,w*line.right,h*line.bottom,paint)
    }
    paint.style=Paint.Style.FILL
}
