package io.github.valeng.loopivy

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.valeng.loopivy.companion.Transfer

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
    is Transfer.Cancelled -> stringResource(R.string.phone_cancelled, transfer.name)
    is Transfer.Failed -> stringResource(R.string.phone_failed, transfer.name, transfer.reason)
}

@Composable
private fun statusOf(moving: Transfer.Moving): String = when (moving) {
    is Transfer.Receiving -> stringResource(R.string.phone_receiving, moving.name)
    is Transfer.Looking -> stringResource(R.string.phone_looking)
    is Transfer.Trimming -> stringResource(R.string.phone_trimming, moving.name)
}
