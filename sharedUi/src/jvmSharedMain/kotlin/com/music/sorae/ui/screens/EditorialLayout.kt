package com.music.sorae.ui.screens

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.music.sorae.data.model.MoodGenre
import com.music.sorae.data.model.ShelfItem
import com.music.sorae.ui.components.PAGE_GUTTER
import com.music.sorae.ui.components.ShelfRow
import java.util.Locale
import kotlin.math.abs

/**
 * Read-only preferences for layout, not a new recommendation service.
 * Unknown items keep their original order. Pin order always wins over taste.
 * No listening history or recommendation data is sent anywhere by this code.
 */
data class EditorialTaste(
    val ids: Map<String, Int> = emptyMap(),
    val names: Map<String, Int> = emptyMap(),
    val genres: Map<String, Int> = emptyMap(),
    val moodParams: Set<String> = emptySet(),
) {
    fun score(item: ShelfItem): Int = maxOf(
        item.browseId?.let { ids[it] } ?: 0,
        item.videoId?.let { ids[it] } ?: 0,
        names[normalize(item.title)] ?: 0,
    )

    fun score(item: MoodGenre): Int {
        val genre = genres[normalize(item.title)] ?: 0
        return maxOf(genre, if (item.params?.let { it in moodParams } == true) 2_000 else 0)
    }

    fun rankGenres(items: List<MoodGenre>): List<MoodGenre> =
        items.sortedByDescending { score(it) }

    fun rankShelf(items: List<ShelfItem>, pinned: List<String> = emptyList()): List<ShelfItem> {
        val pinOrder = pinned.withIndex().associate { (index, id) -> id to index }
        return items.sortedWith(compareBy<ShelfItem> {
            it.browseId?.let { id -> pinOrder[id] } ?: Int.MAX_VALUE
        }.thenByDescending { score(it) })
    }

    companion object {
        private val punctuation = Regex("[^\\p{L}\\p{N}]+")
        fun normalize(value: String): String =
            value.lowercase(Locale.ROOT).replace(punctuation, "")
    }
}

/** Passing null keeps secondary / desktop surfaces on their original layouts. */
data class EditorialPresentation(
    val taste: EditorialTaste = EditorialTaste(),
    val reducedMotion: Boolean = false,
)

internal object EditorialLayout {
    val gap = 12.dp
    val sectionGap = 32.dp
    val maxPageWidth = 560.dp
    val maxCoverWidth = 400.dp

    fun coverWidth(available: Dp): Dp =
        (available - PAGE_GUTTER * 2).coerceIn(1.dp, maxCoverWidth)

    fun pageWidth(available: Dp): Dp =
        (available - PAGE_GUTTER * 2).coerceIn(1.dp, maxPageWidth)

    fun <T> pages(items: List<T>): List<List<T>> = items.chunked(3)

    fun split(width: Dp, fontScale: Float, count: Int): Boolean =
        count == 3 && width >= 320.dp && fontScale <= 1.3f

    fun chapterKey(id: String) = "editorial:chapter:$id"

    /**
     * A near-boundary snap, not a full-screen pager. Never jump over a dense
     * track list, trap the user in a tall feature, or force a distant chapter.
     * Offsets refer to the first content pixel after the existing top inset.
     */
    fun snapDistance(offsets: List<Int>, maximum: Int): Int? =
        offsets.minByOrNull { abs(it.toLong()) }
            ?.takeIf { abs(it.toLong()) <= maximum.toLong() && it != 0 }
}

/**
 * Snap vertically only at marked feature boundaries after an ordinary fling.
 * The existing scroll connection still owns glass collapse. No chrome color,
 * glass shader, navigation action or content inset is modified here.
 */
@Composable
internal fun editorialFlingBehavior(
    state: LazyListState,
    editorial: EditorialPresentation?,
): FlingBehavior {
    val normal = ScrollableDefaults.flingBehavior()
    val tolerance = with(LocalDensity.current) { 64.dp.roundToPx() }
    return remember(state, editorial != null, editorial?.reducedMotion, tolerance, normal) {
        if (editorial == null || editorial.reducedMotion) normal
        else object : FlingBehavior {
            override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
                val scope = this
                val remaining = with(normal) { scope.performFling(initialVelocity) }
                if (abs(remaining) > 1f || !state.canScrollBackward || !state.canScrollForward) return remaining
                val info = state.layoutInfo
                val boundary = info.viewportStartOffset + info.beforeContentPadding
                val offsets = info.visibleItemsInfo
                    .filter { (it.key as? String)?.startsWith("editorial:chapter:") == true }
                    .map { it.offset - boundary }
                val delta = EditorialLayout.snapDistance(offsets, tolerance) ?: return remaining
                var consumed = 0f
                AnimationState(0f).animateTo(delta.toFloat(), tween(durationMillis = 170)) {
                    consumed += scope.scrollBy(value - consumed)
                }
                return remaining
            }
        }
    }
}

/**
 * A magazine page: a lead story and at most two supporting stories. Small
 * windows / large font settings use an unclipped vertical stack. Each supplied
 * item is rendered exactly once and keeps the caller's original click/menu.
 */
@Composable
internal fun <T> EditorialPanel(
    entries: List<T>,
    modifier: Modifier = Modifier,
    asymmetric: Boolean = true,
    card: @Composable (T, Boolean, Modifier) -> Unit,
) {
    if (entries.isEmpty()) return
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val scale = LocalDensity.current.fontScale
        val split = asymmetric && EditorialLayout.split(maxWidth, scale, entries.size)
        val sideBySide = maxWidth >= 260.dp && scale <= 1.3f
        if (entries.size == 2 && sideBySide && asymmetric) {
            Row(horizontalArrangement = Arrangement.spacedBy(EditorialLayout.gap),
                verticalAlignment = Alignment.Top) {
                card(entries[0], true, Modifier.weight(1.65f))
                card(entries[1], false, Modifier.weight(1f))
            }
        } else if (split) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(EditorialLayout.gap),
                verticalAlignment = Alignment.Top,
            ) {
                card(entries.first(), true, Modifier.weight(1.65f))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(EditorialLayout.gap),
                ) {
                    entries.drop(1).forEach { card(it, false, Modifier.fillMaxWidth()) }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(EditorialLayout.gap)) {
                card(entries.first(), true, Modifier.fillMaxWidth())
                if (entries.size > 1) {
                    if (sideBySide && entries.size == 3) {
                        Row(horizontalArrangement = Arrangement.spacedBy(EditorialLayout.gap)) {
                            entries.drop(1).forEach { card(it, false, Modifier.weight(1f)) }
                        }
                    } else {
                        entries.drop(1).forEach { card(it, false, Modifier.fillMaxWidth()) }
                    }
                }
            }
        }
    }
}

/** Page-sized shelves snap to the leading gutter; the normal page scroll stays vertical. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun <T> EditorialPages(
    entries: List<T>,
    modifier: Modifier = Modifier,
    card: @Composable (T, Boolean, Modifier) -> Unit,
) {
    if (entries.isEmpty()) return
    val pages = remember(entries) { EditorialLayout.pages(entries) }
    val rowState = rememberLazyListState()
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val width = EditorialLayout.pageWidth(maxWidth)
        ShelfRow(
            state = rowState,
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
            horizontalArrangement = Arrangement.spacedBy(EditorialLayout.gap),
            flingBehavior = rememberSnapFlingBehavior(
                lazyListState = rowState,
                snapPosition = SnapPosition.Start,
            ),
        ) {
            itemsIndexed(pages) { index, page ->
                EditorialPanel(
                    entries = page,
                    modifier = Modifier.width(width),
                    asymmetric = index != 0,
                    card = card,
                )
            }
        }
    }
}
