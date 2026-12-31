package io.github.valeng.loopivy

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import io.github.valeng.loopivy.core.Clip

private const val COLUMNS = 5
private const val PICTURE_SHAPE = 16f / 9
private val SideSpace = 48.dp
private val ColumnSpace = 24.dp
private val RowSpace = 16.dp

/** Room for the clip under the remote, which grows. */
private val TopSpace = 12.dp

/** More than [RowSpace], so that the edge of the next row shows that there are more clips. */
private val BottomSpace = 24.dp

/**
 * All clips. Two rows are in sight, and the others come up with the remote. Opens with the focus on [shown], and gives
 * it back to the last clip when the focus comes up from the buttons.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ClipGrid(
    clips: Clips,
    shown: Clip,
    pictures: ClipPictures,
    onFocus: (Clip) -> Unit,
    onChoose: (Clip) -> Unit,
) {
    val all = clips.library.clips
    val playingIds = clips.playing.wallpaperIds
    // Not saveable: after Android has ended Loopivy, the focus is on the wallpaper again. The old place could hide it.
    val state = remember { LazyGridState(firstVisibleItemIndex = all.indexOf(shown)) }
    LaunchedEffect(state, pictures) { snapshotFlow { state.inSight() }.collect { pictures.inSight = it } }
    val density = LocalDensity.current
    var opening by remember { mutableStateOf(true) }
    val last = remember { FocusRequester() }
    // Never to another clip: when the screen opens, Android itself focuses one further up for a moment, and the grid
    // then scrolls to that one.
    val toTheLast = Modifier.focusProperties { onEnter = { last.requestFocus() } }
    CompositionLocalProvider(LocalBringIntoViewSpec provides remember(density) { WholeRows(density) }) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(COLUMNS),
            modifier = Modifier.asHighAsItsRows(clipRows(all.size)).then(toTheLast),
            state = state,
            contentPadding = PaddingValues(SideSpace, TopSpace, SideSpace, BottomSpace),
            horizontalArrangement = Arrangement.spacedBy(ColumnSpace),
            verticalArrangement = Arrangement.spacedBy(RowSpace),
        ) {
            itemsIndexed(all, key = { _, clip -> clip.id }, contentType = { _, _ -> "clip" }) { index, clip ->
                val isShown = clip.id == shown.id
                val place = if (isShown) Modifier.focusRequester(last) else Modifier
                if (isShown && opening) LaunchedEffect(last) { last.requestFocus() }
                ClipTile(
                    name = clip.name,
                    picture = pictures.small(clip),
                    isShown = isShown,
                    isWallpaper = clip.id in playingIds,
                    // Nothing is next to the last one. Without this, the focus jumps up a row.
                    modifier = place.focusProperties { if (index == all.lastIndex) right = FocusRequester.Cancel },
                    onFocus = {
                        opening = false
                        onFocus(clip)
                    },
                    onClick = { onChoose(clip) },
                )
            }
        }
    }
}

/** The ids of the clips in sight. The grid also keeps the row right above them, which is hidden. */
private fun LazyGridState.inSight(): List<String> = layoutInfo.run {
    visibleItemsInfo.filter { it.offset.y + it.size.height > viewportStartOffset }.map { it.key as String }
}

/** How many rows are in sight with that many clips. */
fun clipRows(count: Int): Int = if (count > COLUMNS) 2 else 1

/** The clips are as wide as the screen allows, so the height follows the width. */
private fun Modifier.asHighAsItsRows(rows: Int) = layout { measurable, constraints ->
    val clipWidth = (constraints.maxWidth.toDp() - SideSpace * 2 - ColumnSpace * (COLUMNS - 1)) / COLUMNS
    val height = (TopSpace + clipWidth / PICTURE_SHAPE * rows + RowSpace * (rows - 1) + BottomSpace).roundToPx()
    val grid = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
    layout(grid.width, grid.height) { grid.place(0, 0) }
}

/**
 * Scrolls only as far as the row under the remote needs, so that whole rows are in sight. By itself, Compose keeps what
 * has the focus at a third of the height on a TV.
 */
private class WholeRows(density: Density) : BringIntoViewSpec {
    private val top = with(density) { TopSpace.toPx() }
    private val bottom = with(density) { BottomSpace.toPx() }

    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val lowest = containerSize - bottom - size
        return when {
            offset < top -> offset - top
            offset > lowest -> offset - lowest
            else -> 0f
        }
    }
}

@Composable
private fun ClipTile(
    name: String,
    picture: ImageBitmap?,
    isShown: Boolean,
    isWallpaper: Boolean,
    modifier: Modifier,
    onFocus: () -> Unit,
    onClick: () -> Unit,
) {
    // Also without the focus, so that "Delete" is clear about which clip it means.
    val quietBorder = if (isShown) Border(BorderStroke(2.dp, Look.Quiet), shape = Look.PictureShape) else Border.None
    Surface(
        onClick = onClick,
        modifier = modifier
            .aspectRatio(PICTURE_SHAPE)
            .onFocusChanged { if (it.isFocused) onFocus() }
            .semantics { contentDescription = name },
        shape = ClickableSurfaceDefaults.shape(Look.PictureShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.15f),
        border = ClickableSurfaceDefaults.border(
            border = quietBorder,
            focusedBorder = Border(BorderStroke(4.dp, Color.White), shape = Look.PictureShape),
        ),
    ) {
        ClipPicture(picture, Modifier.fillMaxSize())
        if (isWallpaper) {
            Box(
                Modifier.align(Alignment.BottomStart).padding(8.dp).size(width = 24.dp, height = 16.dp)
                    .background(Look.Mint, RoundedCornerShape(4.dp))
                    .border(2.dp, Look.Night, RoundedCornerShape(4.dp)),
            )
        }
    }
}
