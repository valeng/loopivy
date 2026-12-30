package io.github.valeng.loopivy

import androidx.annotation.StringRes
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
    is Place.OnPhone -> stringResource(R.string.library_on_phone)
}

/** The same in a word or two, for a list with little room. */
@Composable
fun shortSpotOf(clip: Clip): String? = when (val place = clip.place) {
    null -> null
    is Place.OnDrive -> stringResource(R.string.manage_on_drive)
    is Place.OnComputer -> place.address
    is Place.OnPhone -> stringResource(R.string.manage_on_phone)
}

/**
 * What helps. [isWaiting] when it is the wallpaper as soon as it is back, and [isFetched] while the TV copies it
 * because it cannot play it before that.
 */
@Composable
fun awayTextOf(clip: Clip, isWaiting: Boolean, isFetched: Boolean): String {
    val words = when (clip.place) {
        is Place.OnComputer -> COMPUTER_AWAY
        is Place.OnPhone -> PHONE_AWAY
        else -> DRIVE_AWAY
    }
    val text = when {
        isFetched -> words.fetched
        isWaiting -> words.waiting
        else -> words.away
    }
    return stringResource(text, (clip.place as? Place.OnComputer)?.address.orEmpty())
}

/** While the video of a clip is away, while the wallpaper waits for it, and while the TV copies it. */
private class AwayWords(@StringRes val away: Int, @StringRes val waiting: Int, @StringRes val fetched: Int = away)

private val DRIVE_AWAY = AwayWords(R.string.library_away, R.string.library_away_wallpaper)

private val COMPUTER_AWAY = AwayWords(
    R.string.library_computer_away,
    R.string.library_computer_away_wallpaper,
    R.string.library_computer_fetching,
)

private val PHONE_AWAY = AwayWords(
    R.string.library_phone_away,
    R.string.library_phone_away_wallpaper,
    R.string.library_phone_fetching,
)

@Composable
fun textOf(linked: Transfer.Linked): String {
    val isFar = linked.spot == ClipSpot.COMPUTER
    return stringResource(if (isFar) R.string.computer_linked else R.string.drive_linked, linked.name)
}
