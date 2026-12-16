package coredevices.pebble.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.roundToInt

/**
 * Lazy list/grid scroll offsets are stored in pixels. When the window moves to a display with a
 * different scale factor the items keep their dp size, so the same pixel offset points at a
 * different item position and the content jumps. Convert the offset to the new density once.
 *
 * The conversion runs during composition (not in an effect) so it lands before the layout pass
 * that renders the new density; requestScrollToItem is synchronous and schedules a remeasure.
 */
@Composable
fun rememberDensityAwareLazyListState(): LazyListState {
    val state = rememberLazyListState()
    PreserveScrollOffsetOnDensityChange(state)
    return state
}

@Composable
fun rememberDensityAwareLazyGridState(): LazyGridState {
    val state = rememberLazyGridState()
    PreserveScrollOffsetOnDensityChange(state)
    return state
}

/** Keeps a list state created outside composition (e.g. in a ViewModel) aligned across screens. */
@Composable
fun PreserveScrollOffsetOnDensityChange(state: LazyListState) {
    PreserveScrollOffsetOnDensityChange(
        firstVisibleItemIndex = { state.firstVisibleItemIndex },
        firstVisibleItemScrollOffset = { state.firstVisibleItemScrollOffset },
        requestScrollToItem = { index, offset -> state.requestScrollToItem(index, offset) },
    )
}

/** Keeps a grid state created outside composition (e.g. in a ViewModel) aligned across screens. */
@Composable
fun PreserveScrollOffsetOnDensityChange(state: LazyGridState) {
    PreserveScrollOffsetOnDensityChange(
        firstVisibleItemIndex = { state.firstVisibleItemIndex },
        firstVisibleItemScrollOffset = { state.firstVisibleItemScrollOffset },
        requestScrollToItem = { index, offset -> state.requestScrollToItem(index, offset) },
    )
}

@Composable
private fun PreserveScrollOffsetOnDensityChange(
    firstVisibleItemIndex: () -> Int,
    firstVisibleItemScrollOffset: () -> Int,
    requestScrollToItem: (Int, Int) -> Unit,
) {
    val density = LocalDensity.current.density
    var lastDensity by remember { mutableStateOf(density) }
    if (lastDensity != density) {
        val previous = lastDensity
        lastDensity = density
        if (previous > 0f) {
            // Reading the scroll position subscribes to scroll changes; this only runs on a
            // density change, so read it without observation.
            val position = Snapshot.withoutReadObservation {
                firstVisibleItemIndex() to firstVisibleItemScrollOffset()
            }
            val (index, offset) = position
            if (index != 0 || offset != 0) {
                requestScrollToItem(index, (offset * density / previous).roundToInt())
            }
        }
    }
}
