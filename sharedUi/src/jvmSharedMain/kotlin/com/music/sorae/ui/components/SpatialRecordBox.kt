package com.music.sorae.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

enum class SpatialQuality { LIGHT, BALANCED, ULTRA }
val LocalSpatialQuality = staticCompositionLocalOf { SpatialQuality.ULTRA }
val LocalRecordPose = staticCompositionLocalOf<() -> Float> { { 0f } }
/** Signed stack distance, independent of reduced-motion rotation. */
val LocalRecordDistance = staticCompositionLocalOf<() -> Float> { { 0f } }
/** Only a settled, selected Cover Flow entry extracts its vinyl. */
val LocalRecordSelected = staticCompositionLocalOf<() -> Boolean> { { false } }

/** Compatibility for the live/animated slots not yet migrated to the explicit
 * native artwork component. Never draw detached grey polygons as a fallback. */
@Composable
fun Modifier.spatialRecordBox(
    enabled: Boolean = true,
    edgeColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    strength: () -> Float = { 1f },
): Modifier = this
