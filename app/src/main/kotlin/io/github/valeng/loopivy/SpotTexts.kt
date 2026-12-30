package io.github.valeng.loopivy

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.valeng.loopivy.companion.ClipSpot
import io.github.valeng.loopivy.companion.Transfer
import io.github.valeng.loopivy.core.Clip
import io.github.valeng.loopivy.core.Place

/** Where its video is. Null when it is stored on the TV. */
@Composable
fun spotTextOf(clip: Clip): String? = when (val place = clip.place) {
    null -> null
    is Place.OnDrive -> stringResource(R.string.library_on_drive)
    is Place.OnComputer -> stringResource(R.string.library_on_computer, place.address)
}

/**
 * What helps. [isWaiting] when it is the wallpaper as soon as it is back, and [isFetched] while the TV copies it
 * because it cannot play it before that.
 */
@Composable
fun awayTextOf(clip: Clip, isWaiting: Boolean, isFetched: Boolean): String {
    val place = clip.place
    return if (place is Place.OnComputer) {
        val text = when {
            isFetched -> R.string.library_computer_fetching
            isWaiting -> R.string.library_computer_away_wallpaper
            else -> R.string.library_computer_away
        }
        stringResource(text, place.address)
    } else {
        stringResource(if (isWaiting) R.string.library_away_wallpaper else R.string.library_away)
    }
}

@Composable
fun textOf(linked: Transfer.Linked): String {
    val isFar = linked.spot == ClipSpot.COMPUTER
    return stringResource(if (isFar) R.string.computer_linked else R.string.drive_linked, linked.name)
}
