package io.github.valeng.loopivy

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import io.github.valeng.loopivy.core.Clip

/**
 * Rows to go through with the remote. Opens with the focus on [first]. Each [row] uses the modifier that it gets.
 *
 * Another [order] is another list, which starts at its top and leaves the focus where it is.
 */
@Composable
fun <T : Any> TvList(
    things: List<T>,
    idOf: (T) -> String,
    modifier: Modifier,
    first: T? = things.firstOrNull(),
    order: Any? = null,
    row: @Composable (T, Modifier) -> Unit,
) {
    var opening by remember { mutableStateOf(true) }
    val start = remember { FocusRequester() }
    key(order) {
        LazyColumn(
            // In a new window, Android itself focuses a row further up for a moment, and the list then scrolls there.
            modifier = modifier.fillMaxHeight().focusRestorer(start),
            state = rememberLazyListState(if (opening) things.indexOf(first).coerceAtLeast(0) else 0),
            // Room for the white line around the first and the last row.
            contentPadding = PaddingValues(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(things, key = idOf, contentType = { "row" }) { thing ->
                val isStart = opening && thing == first
                if (isStart) LaunchedEffect(start) { start.requestFocus() }
                val place = if (isStart) Modifier.focusRequester(start) else Modifier
                row(thing, place.onFocusChanged { if (it.isFocused) opening = false })
            }
        }
    }
}

/** What the user did with a clip in a list. */
sealed interface ClipMark {
    data object Ticked : ClipMark

    /** Its place in a playlist or a schedule, from 1. */
    data class Place(val number: Int) : ClipMark
}

/** [sign] says what the clip does now, if anything, and [spot] where its video is when it is not on the TV. */
@Composable
fun ClipToMark(
    clip: Clip,
    picture: ImageBitmap?,
    sign: String?,
    mark: ClipMark?,
    modifier: Modifier,
    spot: String? = null,
    onClick: () -> Unit,
) = RowToMark(
    name = clip.name,
    picture = picture,
    mark = mark,
    modifier = modifier,
    signs = {
        if (sign != null) ColorSign(Look.Mint, sign, Look.Mint)
        if (spot != null) Text(spot, style = Look.Hint, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
    },
    end = { Text(shortSize(clip.sizeBytes), style = Look.Item) },
    onClick = onClick,
)

@Composable
fun RowToMark(
    name: String,
    picture: ImageBitmap?,
    mark: ClipMark?,
    modifier: Modifier,
    signs: @Composable () -> Unit = {},
    end: @Composable () -> Unit = {},
    onClick: () -> Unit,
) = TvRow(modifier.semantics { toggleableState = ToggleableState(mark != null) }, onClick, startSpace = 8.dp) {
    ClipPicture(picture, Modifier.size(width = 96.dp, height = 54.dp))
    Column(Modifier.weight(1f)) {
        Text(name, style = Look.Item, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { signs() }
    }
    end()
    MarkBox(mark)
}

@Composable
fun MarkBox(mark: ClipMark?) {
    val shape = RoundedCornerShape(7.dp)
    val look = if (mark == null) Modifier.border(2.dp, Look.Quiet, shape) else Modifier.background(Look.Blue, shape)
    Box(Modifier.size(28.dp).then(look), Alignment.Center) {
        when (mark) {
            null -> {}
            ClipMark.Ticked ->
                Image(painterResource(R.drawable.ic_tick), contentDescription = null, Modifier.fillMaxSize())
            is ClipMark.Place -> Text(mark.number.toString(), style = Look.Label, color = Look.Text)
        }
    }
}
