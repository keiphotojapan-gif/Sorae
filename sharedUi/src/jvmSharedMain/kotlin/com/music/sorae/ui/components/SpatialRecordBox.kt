package com.music.sorae.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/** Single fixed spatial quality; accessibility still controls motion, not materials. */
enum class SpatialQuality { ULTRA }
val LocalSpatialQuality = staticCompositionLocalOf { SpatialQuality.ULTRA }
val LocalRecordPose = staticCompositionLocalOf<() -> Float> { { 0f } }
/** Signed stack distance, independent of reduced-motion rotation. */
val LocalRecordDistance = staticCompositionLocalOf<() -> Float> { { 0f } }
/** Only a settled, selected Cover Flow entry extracts its vinyl. */
val LocalCrystalFocusManaged = staticCompositionLocalOf { false }
val LocalRecordSelected = staticCompositionLocalOf<() -> Boolean> { { false } }

/** Compatibility for the live/animated slots not yet migrated to the explicit
 * native artwork component. Never draw detached grey polygons as a fallback. */
@Composable
fun Modifier.spatialRecordBox(
    enabled: Boolean = true,
    edgeColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    strength: () -> Float = { 1f },
): Modifier = recordSurface(enabled=enabled,edge=edgeColor,extract=false)
