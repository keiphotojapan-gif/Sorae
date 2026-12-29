package com.music.sorae.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** One set of dimensions and the artist header's punched-out Play glyph. */
object EditorialActionSpec {
    val playSize = 70.dp
    val sideSize = 52.dp
    val gap = 24.dp
    const val playIconScale = .56f
}

@Composable
fun EditorialPlayCircle(
    description: String,
    onClick: () -> Unit,
    size: Dp = EditorialActionSpec.playSize,
    iconScale: Float = EditorialActionSpec.playIconScale,
    containerColor: Color = Color.White,
) {
    Box(Modifier.size(size).clip(CircleShape)
        .clickable(role = Role.Button, onClick = onClick)
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawCircle(containerColor)
            val box = this.size.minDimension * iconScale
            val unit = box / 24f
            val origin = Offset((this.size.width - box) / 2f, (this.size.height - box) / 2f)
            val triangle = Path().apply {
                moveTo(origin.x + 6.8f * unit, origin.y + 4.8f * unit)
                lineTo(origin.x + 19.2f * unit, origin.y + 12f * unit)
                lineTo(origin.x + 6.8f * unit, origin.y + 19.2f * unit)
                close()
            }
            drawPath(triangle, Color.Black, blendMode = BlendMode.Clear)
            drawPath(triangle, Color.Black, style = Stroke(width = 2f * unit,
                cap = StrokeCap.Round, join = StrokeJoin.Round), blendMode = BlendMode.Clear)
        }
        .semantics { contentDescription = description })
}

@Composable
fun EditorialSideCircle(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    size: Dp = EditorialActionSpec.sideSize,
    enabled: Boolean = true,
) {
    Box(Modifier.size(size).alpha(if (enabled) 1f else .38f).clip(CircleShape)
        .contentGlassPanel(CircleShape, Color.White.copy(alpha = .07f))
        .border(1.dp, Color.White.copy(alpha = .10f), CircleShape)
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center) {
        Icon(icon, description, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(size * .44f))
    }
}
