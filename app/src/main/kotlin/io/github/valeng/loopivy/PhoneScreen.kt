package io.github.valeng.loopivy

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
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
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.tv.material3.Text
import io.github.valeng.loopivy.companion.QrCode
import io.github.valeng.loopivy.companion.Transfer
import io.github.valeng.loopivy.companion.homeNetworkAddress
import io.github.valeng.loopivy.companion.isRunning
import java.net.InetAddress

private const val CODE_GROUP = 4
private const val PERCENT = 100
private const val PROGRESS_SCREENS = 24

/** In squares of the code. Scanners need this much white around it. */
private const val QR_MARGIN = 4

/** The phone page is open while this shows, and not a moment longer. */
@Composable
fun PhoneScreen(
    clips: Clips,
    onLeave: () -> Unit,
    onMakeRoom: (RoomFor) -> Unit,
    findAddress: () -> InetAddress? = ::homeNetworkAddress,
) {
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
            else -> Connected(open, onLeave, onMakeRoom.takeIf { clips.library.clips.isNotEmpty() })
        }
    }
}

/** One thing to read and one thing to do. */
@Composable
fun Message(text: Int, button: Int, onClick: () -> Unit) {
    BodyText(stringResource(text), Modifier.width(720.dp))
    TvButton(stringResource(button), Modifier.focusRequester(rememberFirstFocus()), onClick)
}

@Composable
private fun CodeToScan(session: PhoneSession, code: String, onLeave: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(48.dp)) {
        QrPicture(session.urlWith(code))
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            BodyText(stringResource(R.string.phone_step_network))
            BodyText(stringResource(R.string.phone_step_scan))
            CodeToType(session.url, code)
            HintText(
                stringResource(if (session.state.knowsPhone) R.string.phone_linked_hint else R.string.phone_leave_hint),
            )
            TvButton(
                text = stringResource(R.string.phone_show_clips),
                modifier = Modifier.focusRequester(rememberFirstFocus()),
                onClick = onLeave,
            )
        }
    }
}

@Composable
private fun CodeToType(url: String, code: String) {
    Column(
        modifier = Modifier.fillMaxWidth().background(Look.Panel, Look.ButtonShape)
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        HintText(stringResource(R.string.phone_type_instead, url))
        Text(code.chunked(CODE_GROUP).joinToString(" "), style = Look.Title, letterSpacing = 4.sp)
    }
}

@Composable
private fun QrPicture(text: String) {
    val description = stringResource(R.string.phone_qr_description)
    Box(
        Modifier.size(340.dp).clip(Look.PanelShape).background(Color.White)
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
private fun Connected(session: PhoneSession, onLeave: () -> Unit, onMakeRoom: ((RoomFor) -> Unit)?) {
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
        onMakeRoom = onMakeRoom,
        onAnotherPhone = session::renewCode,
    )
    if (leaving && moving) {
        val question = Question(
            text = stringResource(R.string.phone_stop_question),
            detail = stringResource(R.string.phone_stop_detail, transfer.name),
            keep = stringResource(R.string.phone_stop_keep),
            confirm = stringResource(R.string.phone_stop_confirm),
        )
        ConfirmDialog(question) { stop -> if (stop) onLeave() else leaving = false }
    }
    // The clip arrived while the question was open, so there is nothing left to ask.
    LaunchedEffect(moving) { if (!moving) leaving = false }
}

@Composable
private fun TransferStatus(transfer: Transfer?) {
    Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
        BodyText(statusOf(transfer), Modifier.weight(1f))
        if (transfer is Transfer.Moving) BodyText(stringResource(R.string.phone_percent, transfer.percent))
    }
    if (transfer is Transfer.Moving) ProgressBar(transfer.percent)
}

@Composable
private fun statusOf(transfer: Transfer?): String = when (transfer) {
    null -> stringResource(R.string.phone_connected)
    is Transfer.Receiving -> stringResource(R.string.phone_receiving, transfer.name)
    is Transfer.Trimming -> stringResource(R.string.phone_trimming, transfer.name)
    is Transfer.Checking -> stringResource(R.string.phone_checking, transfer.name)
    is Transfer.Added -> stringResource(R.string.phone_added, transfer.name)
    is Transfer.Cancelled -> stringResource(R.string.phone_cancelled, transfer.name)
    is Transfer.Failed -> stringResource(R.string.phone_failed, transfer.name, transfer.reason)
}

@Composable
private fun ProgressBar(percent: Int) {
    val lit = PROGRESS_SCREENS * percent / PERCENT
    Spacer(
        Modifier.fillMaxWidth().height(21.dp).drawBehind { drawScreens(PROGRESS_SCREENS, lit, gap = 6.dp.toPx()) },
    )
}

/** Null unless the last clip did not fit. */
private fun Transfer?.roomNeeded(): RoomFor? =
    (this as? Transfer.Failed)?.run { neededBytes?.let { RoomFor(name, it) } }

/** The first button never changes, so that OK does the same thing while clips come and go. */
@Composable
private fun ConnectedButtons(
    transfer: Transfer?,
    onLeave: () -> Unit,
    onCancel: () -> Unit,
    onMakeRoom: ((RoomFor) -> Unit)?,
    onAnotherPhone: () -> Unit,
) {
    val first = rememberFirstFocus()
    var focused by remember { mutableStateOf(false) }
    val moving = transfer is Transfer.Moving
    Row(
        modifier = Modifier.onFocusChanged { focused = it.hasFocus },
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        TvButton(stringResource(R.string.phone_show_clips), Modifier.focusRequester(first), onLeave)
        if (moving) {
            TvButton(stringResource(R.string.phone_cancel), onClick = onCancel)
        } else if (!transfer.isRunning) {
            val roomFor = transfer.roomNeeded()
            if (roomFor != null && onMakeRoom != null) {
                TvButton(stringResource(R.string.phone_make_room)) { onMakeRoom(roomFor) }
            }
            TvButton(stringResource(R.string.phone_another), onClick = onAnotherPhone)
        }
    }
    // The second button takes the focus with it when it goes.
    LaunchedEffect(moving, transfer.isRunning) { if (!focused) first.requestFocus() }
}
