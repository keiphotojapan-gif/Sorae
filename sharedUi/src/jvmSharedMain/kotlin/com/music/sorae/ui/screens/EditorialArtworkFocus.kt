package com.music.sorae.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import com.music.sorae.data.model.BrowseItem
import com.music.sorae.data.model.MoodGenre
import com.music.sorae.data.model.ShelfItem
import com.music.sorae.ui.theme.ArtworkKeyColors
import com.music.sorae.ui.theme.rememberArtworkPalette
import kotlin.math.abs
import kotlin.math.roundToInt

/** A photograph or a real color from Sorae's procedural station artwork. */
data class EditorialArtwork(val url: String? = null, val color: Color? = null) {
    val keyColors: ArtworkKeyColors? get() = color?.let { ArtworkKeyColors(it, it) }
}

data class FocusedEditorialArtwork(val artwork: EditorialArtwork, val strength: Float)
val LocalFocusedEditorialArtwork = staticCompositionLocalOf<FocusedEditorialArtwork?> { null }

internal fun artworkFor(item: Any?): EditorialArtwork? = when (item) {
    is ShelfItem -> item.thumbnailUrl
    is MoodGenre -> item.thumbnailUrl
    is BrowseItem -> item.thumbnailUrl
    else -> null
}?.takeIf { it.isNotBlank() }?.let { EditorialArtwork(url = it) }

private class FocusRegistry {
    var viewport by mutableStateOf(Rect.Zero)
    val bounds = mutableStateMapOf<Any, Rect>()
    val selections = mutableStateMapOf<Any, EditorialArtwork>()
    fun remove(key: Any) {
        bounds.remove(key)
        selections.remove(key)
    }
    fun selected(): FocusedEditorialArtwork? {
        if (viewport.height <= 0f) return null
        // Ignore the chrome bands. Prefer the visible shelf closest to the
        // center of the usable screen, never one merely precomposed by LazyRow.
        val top = viewport.top + viewport.height * .10f
        val bottom = viewport.bottom - viewport.height * .16f
        val center = (top + bottom) / 2f
        var best: FocusedEditorialArtwork? = null
        var bestScore = 0f
        for ((key, artwork) in selections) {
            val rect = bounds[key] ?: continue
            val visible = (minOf(rect.bottom, bottom) - maxOf(rect.top, top)).coerceAtLeast(0f)
            val strength = editorialFocusStrength(visible, rect.height, abs(rect.center.y - center), viewport.height)
            if (strength > bestScore) {
                bestScore = strength
                best = FocusedEditorialArtwork(artwork, (strength * 12f).roundToInt() / 12f)
            }
        }
        return best?.takeIf { it.strength > 0f }
    }
}

internal fun editorialFocusStrength(visible: Float, height: Float, distance: Float, viewport: Float): Float {
    if (height <= 0f || viewport <= 0f) return 0f
    val coverage = (visible / height).coerceIn(0f, 1f)
    val proximity = (1f - distance / (viewport * .65f)).coerceIn(0f, 1f)
    return coverage * proximity
}

private val LocalFocusRegistry = staticCompositionLocalOf<FocusRegistry?> { null }
private fun LayoutCoordinates.rootRect(): Rect {
    val position = positionInRoot()
    return Rect(position.x, position.y, position.x + size.width, position.y + size.height)
}

/** Keep focus scoped to the destination, not the entire back stack. */
@Composable
fun EditorialArtworkFocusHost(
    applyTheme: Boolean,
    reducedMotion: Boolean,
    onPageColor: (Color) -> Unit = {},
    content: @Composable () -> Unit,
) {
    val registry = remember { FocusRegistry() }
    val focused by remember(registry) { derivedStateOf { registry.selected() } }
    val base = MaterialTheme.colorScheme.background
    CompositionLocalProvider(LocalFocusRegistry provides registry, LocalFocusedEditorialArtwork provides focused) {
        Box(Modifier.fillMaxSize().onGloballyPositioned { registry.viewport = it.rootRect() }) {
            if (applyTheme) {
                val artwork = focused?.artwork
                val raw = rememberArtworkPalette(artwork?.url, keyColors = artwork?.keyColors)
                val palette = rememberClearEditorialPalette(raw, focused?.strength ?: 0f, reducedMotion)
                SideEffect { onPageColor(palette.wash) }
                Box(Modifier.fillMaxSize().background(palette.wash)) {
                    EditorialArtworkTheme(palette, true, content)
                }
            } else {
                SideEffect { onPageColor(base) }
                content()
            }
        }
    }
}

/** Observe the actual centered item after snapping. Position updates follow
 * vertical scrolling independently, so off-screen shelves relinquish focus. */
@Composable
internal fun <T> Modifier.reportEditorialArtwork(
    state: LazyListState,
    entries: List<T>,
    artwork: (T) -> EditorialArtwork?,
): Modifier {
    val registry = LocalFocusRegistry.current ?: return this
    val token = remember(registry) { Any() }
    val latestEntries by rememberUpdatedState(entries)
    val latestArtwork by rememberUpdatedState(artwork)
    DisposableEffect(registry, token) { onDispose { registry.remove(token) } }
    LaunchedEffect(registry, token, state) {
        snapshotFlow {
            if (state.isScrollInProgress) null
            else centeredFlowIndex(state.layoutInfo)?.let { index ->
                // A pair distinguishes an artwork-free selection from a
                // scrolling frame, and also observes recommendation changes.
                index to latestEntries.getOrNull(index)?.let(latestArtwork)
            }
        }.collect { selected ->
            if (selected != null) {
                val art = selected.second
                if (art == null) registry.selections.remove(token)
                else registry.selections[token] = art
            }
        }
    }
    return onGloballyPositioned { registry.bounds[token] = it.rootRect() }
}
