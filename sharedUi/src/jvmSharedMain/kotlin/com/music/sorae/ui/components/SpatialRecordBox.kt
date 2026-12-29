package com.music.sorae.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.abs
import kotlin.math.min

enum class SpatialQuality { LIGHT, BALANCED, ULTRA }
val LocalSpatialQuality = staticCompositionLocalOf { SpatialQuality.BALANCED }
val LocalRecordPose = staticCompositionLocalOf<() -> Float> { { 0f } }

internal data class RecordGeometry(val left: Float, val top: Float, val scale: Float, val depth: Float)

/** Preserve the original measured rectangle. All faces and the original art
 * fit inside it, even during an item crossing the center or a player docking. */
internal fun recordGeometry(width: Float, height: Float, strength: Float, pose: Float): RecordGeometry {
    val extent = min(width, height).coerceAtLeast(0f)
    val amount = strength.coerceIn(0f, 1f)
    val depth = extent * .06f * amount
    val turn = (pose.coerceIn(-1f, 1f) * .8f + .2f).coerceIn(-1f, 1f)
    val left = depth * (.5f + turn * .5f)
    return RecordGeometry(left, depth, if (extent > 0f) 1f - depth / extent else 1f, depth)
}

/** A lightweight extruded, glossy sleeve. No bitmap readback, new decoder,
 * offscreen shader, or layout measurement. The current live glass/artwork
 * remains the front face; the entire card keeps its hit region and stable key.
 * Video/full-bleed surfaces opt out so the native video compositor stays intact. */
@Composable
fun Modifier.spatialRecordBox(
    enabled: Boolean = true,
    edgeColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    strength: () -> Float = { 1f },
): Modifier {
    val quality = LocalSpatialQuality.current
    val pose = LocalRecordPose.current
    if (!enabled) return this
    val topColor = lerp(edgeColor, Color.White, .25f)
    val sideColor = lerp(edgeColor, Color.Black, .30f)
    return drawWithCache {
        val topBrush = Brush.horizontalGradient(listOf(topColor, lerp(topColor, Color.White, .20f), topColor))
        val edgeBrush = Brush.verticalGradient(listOf(topColor, sideColor, lerp(sideColor, Color.Black, .23f)))
        val sheen = Brush.linearGradient(
            .0f to Color.White.copy(alpha = .09f),
            .26f to Color.White.copy(alpha = .015f),
            .52f to Color.Transparent,
            start = Offset.Zero, end = Offset(size.width, size.height),
        )
        onDrawWithContent {
            val amount = strength().coerceIn(0f, 1f)
            val turn = if (quality == SpatialQuality.LIGHT) 0f else pose().coerceIn(-1f, 1f)
            val geometry = recordGeometry(size.width, size.height, amount, turn)
            val d = geometry.depth
            if (d < .5f) { drawContent(); return@onDrawWithContent }
            val fw = size.width * geometry.scale
            val fh = size.height * geometry.scale
            val x = geometry.left.coerceAtMost((size.width - fw).coerceAtLeast(0f))
            val y = geometry.top.coerceAtMost((size.height - fh).coerceAtLeast(0f))
            // Rear plane offset is opposite to the apparent angle. At the
            // center a small side face remains visible, even at rest.
            val rearLeft = (d - x).coerceIn(0f, (size.width - fw).coerceAtLeast(0f))
            val rearRight = rearLeft + fw
            val topFace = Path().apply {
                moveTo(x, y); lineTo(rearLeft, 0f); lineTo(rearRight, 0f); lineTo(x + fw, y); close()
            }
            val sideFace = Path().apply {
                if (rearLeft <= x) {
                    moveTo(x, y); lineTo(rearLeft, 0f); lineTo(rearLeft, fh); lineTo(x, y + fh)
                } else {
                    moveTo(x + fw, y); lineTo(rearRight, 0f); lineTo(rearRight, fh); lineTo(x + fw, y + fh)
                }
                close()
            }
            if (quality == SpatialQuality.LIGHT) {
                drawPath(topFace, topColor); drawPath(sideFace, sideColor)
            } else {
                drawPath(topFace, topBrush); drawPath(sideFace, edgeBrush)
            }
            translate(x, y) { scale(geometry.scale, geometry.scale, Offset.Zero) { this@onDrawWithContent.drawContent() } }
            // Preserve jacket contrast. The coating is a small reflection,
            // not a wash over the entire screen or a substitute for glass.
            if (quality == SpatialQuality.ULTRA) {
                drawRect(sheen, topLeft = Offset(x, y), size = Size(fw, fh))
            }
            drawLine(Color.White.copy(alpha = .20f), Offset(x, y), Offset(x + fw, y), strokeWidth = 1f)
        }
    }
}
