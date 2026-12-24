package io.github.valeng.loopivy

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import io.github.valeng.loopivy.companion.QrCode
import io.github.valeng.loopivy.companion.Transfer
import io.github.valeng.loopivy.companion.homeNetworkAddress
import io.github.valeng.loopivy.companion.isRunning
import java.net.InetAddress

private const val CODE_GROUP = 4
private const val PERCENT = 100f

/** In squares of the code. Scanners need this much white around it. */
private const val QR_MARGIN = 4

/** The phone page is open while this shows, and not a moment longer. */
@Composable
fun PhoneScreen(clips: Clips, onLeave: () -> Unit, findAddress: () -> InetAddress? = ::homeNetworkAddress) {
    val context = LocalContext.current
    var attempt by remember { mutableIntStateOf(0) }
    var session by remember { mutableStateOf<PhoneSession?>(null) }
    LifecycleStartEffect(attempt) {
        session = openPhoneSession(context, findAddress(), clips)
        onStopOrDispose { session?.close() }
    }

    // Nobody touches the remote while a clip arrives, and a sleeping TV would end the transfer.
    TvScreen(stringResource(R.string.phone_title), Modifier.keepScreenOn()) {
        val open = session
        val code = open?.state?.code
        when {
            open == null -> Message(R.string.phone_no_network, R.string.phone_try_again) { attempt++ }
            code != null -> CodeToScan(open, code, onLeave)
            else -> Connected(open, onLeave)
        }
    }
}

/** One thing to read and one thing to do. */
@Composable
fun Message(text: Int, button: Int, onClick: () -> Unit) {
    BodyText(stringResource(text), Modifier.width(720.dp))
    Button(onClick = onClick, modifier = Modifier.focusRequester(rememberFirstFocus())) {
        Text(stringResource(button))
    }
}

@Composable
private fun CodeToScan(session: PhoneSession, code: String, onLeave: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(48.dp)) {
        QrPicture(session.urlWith(code))
        Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
            BodyText(stringResource(R.string.phone_step_network))
            BodyText(stringResource(R.string.phone_step_scan))
            HintText(
                stringResource(R.string.phone_type_instead, session.url, code.chunked(CODE_GROUP).joinToString(" ")),
            )
            HintText(
                stringResource(if (session.state.knowsPhone) R.string.phone_linked_hint else R.string.phone_leave_hint),
            )
            Button(onClick = onLeave, modifier = Modifier.focusRequester(rememberFirstFocus())) {
                Text(stringResource(R.string.phone_show_clips))
            }
        }
    }
}

@Composable
private fun QrPicture(text: String) {
    val description = stringResource(R.string.phone_qr_description)
    Box(
        Modifier.size(300.dp).clip(MaterialTheme.shapes.medium).background(Color.White)
            .semantics { contentDescription = description }
            .drawWithCache {
                val code = QrCode(text)
                // Whole pixels, so that no thin lines show between the squares.
                val square = (size.width / (code.size + 2 * QR_MARGIN)).toInt().toFloat()
                val start = (size.width - square * code.size) / 2
                val dark = (0 until code.size).flatMap { y -> (0 until code.size).map { x -> x to y } }
                    .filter { (x, y) -> code.isDark(x, y) }
                    .map { (x, y) -> Offset(start + x * square, start + y * square) }
                onDrawBehind { dark.forEach { drawRect(Color.Black, it, Size(square, square)) } }
            },
    )
}

@Composable
private fun Connected(session: PhoneSession, onLeave: () -> Unit) {
    val transfer = session.state.transfer
    val moving = transfer is Transfer.Moving
    var leaving by remember { mutableStateOf(false) }
    val leave = { if (moving) leaving = true else onLeave() }

    BackHandler(onBack = leave)
    TransferStatus(transfer)
    ConnectedButtons(
        transfer = transfer,
        onLeave = leave,
        onCancel = session::cancelTransfer,
        onAnotherPhone = session::renewCode,
    )
    if (leaving && moving) {
        ConfirmDialog(
            question = stringResource(R.string.phone_stop_question),
            detail = stringResource(R.string.phone_stop_detail, transfer.name),
            keep = stringResource(R.string.phone_stop_keep),
            confirm = stringResource(R.string.phone_stop_confirm),
        ) { stop -> if (stop) onLeave() else leaving = false }
    }
    // The clip arrived while the question was open, so there is nothing left to ask.
    LaunchedEffect(moving) { if (!moving) leaving = false }
}

@Composable
private fun TransferStatus(transfer: Transfer?) {
    BodyText(
        when (transfer) {
            null -> stringResource(R.string.phone_connected)
            is Transfer.Receiving -> stringResource(R.string.phone_receiving, transfer.name, transfer.percent)
            is Transfer.Trimming -> stringResource(R.string.phone_trimming, transfer.name, transfer.percent)
            is Transfer.Checking -> stringResource(R.string.phone_checking, transfer.name)
            is Transfer.Added -> stringResource(R.string.phone_added, transfer.name)
            is Transfer.Cancelled -> stringResource(R.string.phone_cancelled, transfer.name)
            is Transfer.Failed -> stringResource(R.string.phone_failed, transfer.name, transfer.reason)
        },
        Modifier.width(720.dp),
    )
    if (transfer is Transfer.Moving) ProgressBar(transfer.percent / PERCENT)
}

@Composable
private fun ProgressBar(part: Float) {
    Box(Modifier.width(720.dp).height(8.dp).clip(MaterialTheme.shapes.small).background(Color.DarkGray)) {
        Box(Modifier.fillMaxWidth(part).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
    }
}

/** The first button never changes, so that OK does the same thing while clips come and go. */
@Composable
private fun ConnectedButtons(
    transfer: Transfer?,
    onLeave: () -> Unit,
    onCancel: () -> Unit,
    onAnotherPhone: () -> Unit,
) {
    val first = rememberFirstFocus()
    var focused by remember { mutableStateOf(false) }
    val moving = transfer is Transfer.Moving
    Row(
        modifier = Modifier.onFocusChanged { focused = it.hasFocus },
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Button(onClick = onLeave, modifier = Modifier.focusRequester(first)) {
            Text(stringResource(R.string.phone_show_clips))
        }
        if (moving) {
            OutlinedButton(onClick = onCancel) { Text(stringResource(R.string.phone_cancel)) }
        } else if (!transfer.isRunning) {
            OutlinedButton(onClick = onAnotherPhone) { Text(stringResource(R.string.phone_another)) }
        }
    }
    // The second button takes the focus with it when it goes.
    LaunchedEffect(moving, transfer.isRunning) { if (!focused) first.requestFocus() }
}
