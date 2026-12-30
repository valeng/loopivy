package io.github.valeng.loopivy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.valeng.loopivy.companion.Transfer
import io.github.valeng.loopivy.companion.isRunning

/** What happens with the clip that is on its way, or with the last one. */
@Composable
fun TransferStatus(transfer: Transfer?) {
    val measured = (transfer as? Transfer.Moving).takeIf { transfer !is Transfer.Looking }
    if (measured != null) Progress(statusOf(measured), measured.percent) else BodyText(statusOf(transfer), ReadingWidth)
}

@Composable
private fun statusOf(transfer: Transfer?): String = when (transfer) {
    null -> stringResource(R.string.phone_connected)
    is Transfer.Moving -> statusOf(transfer)
    is Transfer.Found -> stringResource(R.string.phone_found, transfer.name)
    is Transfer.Checking -> stringResource(R.string.phone_checking, transfer.name)
    is Transfer.Added ->
        listOfNotNull(stringResource(R.string.phone_added, transfer.name), transfer.change).joinToString(" ")
    is Transfer.Linked -> stringResource(R.string.drive_linked, transfer.name)
    is Transfer.Cancelled -> stringResource(R.string.phone_cancelled, transfer.name)
    is Transfer.Failed -> stringResource(R.string.phone_failed, transfer.name, transfer.reason)
}

@Composable
private fun statusOf(moving: Transfer.Moving): String = when (moving) {
    is Transfer.Receiving -> stringResource(R.string.phone_receiving, moving.name)
    is Transfer.Looking -> stringResource(R.string.phone_looking)
    is Transfer.Trimming -> stringResource(R.string.phone_trimming, moving.name)
}

/** Asked before the user leaves while [transfer] moves. */
@Composable
fun stopQuestion(transfer: Transfer?) = Question(
    text = stringResource(R.string.phone_stop_question),
    detail = stringResource(R.string.phone_stop_detail, transfer?.name.orEmpty()),
    keep = stringResource(R.string.phone_stop_keep),
    confirm = stringResource(R.string.phone_stop_confirm),
)

/** Null unless the last clip did not fit. */
fun Transfer?.roomNeeded(): RoomFor? = (this as? Transfer.Failed)?.run { neededBytes?.let { RoomFor(name, it) } }

/**
 * The [first] button never changes, so that OK does the same thing while clips come and go. The [others] show only
 * while nothing is on its way.
 */
@Composable
fun TransferButtons(
    transfer: Transfer?,
    first: Pair<Int, () -> Unit>,
    onCancel: () -> Unit,
    others: List<Pair<Int, () -> Unit>>,
) {
    val (firstText, onFirst) = first
    val firstFocus = rememberFirstFocus()
    var focused by remember { mutableStateOf(false) }
    val moving = transfer is Transfer.Moving
    Row(
        modifier = Modifier.onFocusChanged { focused = it.hasFocus },
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        TvButton(stringResource(firstText), Modifier.focusRequester(firstFocus), onFirst)
        if (moving) {
            TvButton(stringResource(R.string.phone_cancel), onClick = onCancel)
        } else if (!transfer.isRunning) {
            for ((text, onClick) in others) TvButton(stringResource(text), onClick = onClick)
        }
    }
    // The second button takes the focus with it when it goes.
    LaunchedEffect(moving, transfer.isRunning) { if (!focused) firstFocus.requestFocus() }
}
