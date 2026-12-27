package io.github.valeng.loopivy

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.tv.material3.Text
import io.github.valeng.loopivy.companion.QrCode
import io.github.valeng.loopivy.companion.Transfer
import io.github.valeng.loopivy.companion.YouTubeProblem
import io.github.valeng.loopivy.companion.homeNetworkAddress
import io.github.valeng.loopivy.companion.isRunning
import java.net.InetAddress

private const val CODE_GROUP = 4

/** In squares of the code. Scanners need this much white around it. */
private const val QR_MARGIN = 4

/** Where the phone's screen leads. */
class PhoneWays(val toClips: () -> Unit, val toStorage: (RoomFor) -> Unit, val toUpdate: () -> Unit)

/** Adds clips from the phone, and makes the ones play that this TV refuses. */
@Composable
fun PhoneScreen(
    clips: Clips,
    updates: Updates,
    ways: PhoneWays,
    findAddress: () -> InetAddress? = ::homeNetworkAddress,
) {
    var rescuing by remember { mutableStateOf<Rescue?>(null) }
    // Refused videos can be large, so they wait only while someone is here to answer.
    LifecycleStartEffect(clips) {
        onStopOrDispose {
            rescuing = null
            clips.rescues.run { dropLater(waiting) }
        }
    }
    val rescue = rescuing
    if (rescue == null) {
        PageOnPhone(clips, updates, ways, onRescue = { rescuing = it }, findAddress)
    } else {
        val back = { rescuing = null }
        val drop = {
            back()
            clips.rescues.dropLater(listOf(rescue))
        }
        RescueScreen(clips, rescue, onBack = back, onDrop = drop, onShowClips = ways.toClips)
    }
}

/** The phone page is open while this shows, and not a moment longer. */
@Composable
private fun PageOnPhone(
    clips: Clips,
    updates: Updates,
    ways: PhoneWays,
    onRescue: (Rescue) -> Unit,
    findAddress: () -> InetAddress?,
) {
    val context = LocalContext.current
    var attempt by remember { mutableIntStateOf(0) }
    var session by remember { mutableStateOf<PhoneSession?>(null) }
    LifecycleStartEffect(attempt) {
        // The phone asks from its own thread.
        val offer = { ContextCompat.getMainExecutor(context).execute(updates::offerPart) }
        session = openPhoneSession(context, findAddress(), clips, TvYouTube(context, offer))
        onStopOrDispose { session?.close() }
    }

    // The page stays open behind this, so the phone waits for its answer.
    if (updates.offersPart) return UpdateScreen(updates, updates::leave)

    // Nobody touches the remote while a clip arrives, and a sleeping TV would end the transfer.
    TvScreen(stringResource(R.string.phone_title), Modifier.keepScreenOn()) {
        val open = session
        val code = open?.state?.code
        when {
            open == null -> Message(R.string.phone_no_network, R.string.phone_try_again) { attempt++ }
            code != null -> CodeToScan(open, code, clips.rescues.waiting, ways.toClips, onRescue)
            else -> {
                val makeRoom = ways.toStorage.takeIf { clips.library.clips.isNotEmpty() }
                Connected(open, clips.rescues.waiting, ways, makeRoom, onRescue)
            }
        }
    }
}

/** One thing to read and one thing to do. */
@Composable
fun Message(text: Int, button: Int, onClick: () -> Unit) {
    BodyText(stringResource(text), ReadingWidth)
    TvButton(stringResource(button), Modifier.focusRequester(rememberFirstFocus()), onClick)
}

@Composable
private fun CodeToScan(
    session: PhoneSession,
    code: String,
    rescues: List<Rescue>,
    onLeave: () -> Unit,
    onRescue: (Rescue) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(48.dp)) {
        QrPicture(session.urlWith(code))
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            BodyText(stringResource(R.string.phone_step_network))
            BodyText(stringResource(R.string.phone_step_scan))
            CodeToType(session.url, code)
            val hint = if (session.state.knowsPhone) R.string.phone_linked_hint else R.string.phone_leave_hint
            if (rescues.isEmpty()) HintText(stringResource(hint)) else Waiting(rescues)
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                TvButton(
                    text = stringResource(R.string.phone_show_clips),
                    modifier = Modifier.focusRequester(rememberFirstFocus()),
                    onClick = onLeave,
                )
                rescues.firstOrNull()?.let { TvButton(stringResource(R.string.rescue_open)) { onRescue(it) } }
            }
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
private fun Connected(
    session: PhoneSession,
    rescues: List<Rescue>,
    phoneWays: PhoneWays,
    onMakeRoom: ((RoomFor) -> Unit)?,
    onRescue: (Rescue) -> Unit,
) {
    val transfer = session.state.transfer
    val moving = transfer is Transfer.Moving
    val question = Question(
        text = stringResource(R.string.phone_stop_question),
        detail = stringResource(R.string.phone_stop_detail, transfer?.name.orEmpty()),
        keep = stringResource(R.string.phone_stop_keep),
        confirm = stringResource(R.string.phone_stop_confirm),
    )
    val leave = rememberLeaving(moving, question, phoneWays.toClips)

    TransferStatus(transfer)
    Waiting(rescues)
    val roomFor = transfer.roomNeeded()
    val ways = ConnectedWays(
        toLeave = leave,
        toCancel = session::cancelTransfer,
        toMakeRoom = if (roomFor != null && onMakeRoom != null) ({ onMakeRoom(roomFor) }) else null,
        toRescue = rescues.firstOrNull()?.let { { onRescue(it) } },
        // YouTube changed, and a newer Loopivy may know how.
        toUpdate = phoneWays.toUpdate.takeIf { (transfer as? Transfer.Failed)?.youTube == YouTubeProblem.BROKEN },
        toAnotherPhone = session::renewCode,
    )
    ConnectedButtons(transfer, ways)
}

@Composable
private fun TransferStatus(transfer: Transfer?) {
    val measured = (transfer as? Transfer.Moving).takeIf { transfer !is Transfer.Looking }
    if (measured != null) Progress(statusOf(measured), measured.percent) else BodyText(statusOf(transfer), ReadingWidth)
}

@Composable
private fun statusOf(transfer: Transfer?): String = when (transfer) {
    null -> stringResource(R.string.phone_connected)
    is Transfer.Receiving -> stringResource(R.string.phone_receiving, transfer.name)
    is Transfer.Looking -> stringResource(R.string.phone_looking)
    is Transfer.Trimming -> stringResource(R.string.phone_trimming, transfer.name)
    is Transfer.Checking -> stringResource(R.string.phone_checking, transfer.name)
    is Transfer.Added ->
        listOfNotNull(stringResource(R.string.phone_added, transfer.name), transfer.change).joinToString(" ")
    is Transfer.Cancelled -> stringResource(R.string.phone_cancelled, transfer.name)
    is Transfer.Failed -> stringResource(R.string.phone_failed, transfer.name, transfer.reason)
}

/** Null unless the last clip did not fit. */
private fun Transfer?.roomNeeded(): RoomFor? =
    (this as? Transfer.Failed)?.run { neededBytes?.let { RoomFor(name, it) } }

/** Where the buttons lead. Those without a way do not show. */
private class ConnectedWays(
    val toLeave: () -> Unit,
    val toCancel: () -> Unit,
    val toMakeRoom: (() -> Unit)?,
    val toRescue: (() -> Unit)?,
    val toUpdate: (() -> Unit)?,
    val toAnotherPhone: () -> Unit,
)

/** The first button never changes, so that OK does the same thing while clips come and go. */
@Composable
private fun ConnectedButtons(transfer: Transfer?, ways: ConnectedWays) {
    val first = rememberFirstFocus()
    var focused by remember { mutableStateOf(false) }
    val moving = transfer is Transfer.Moving
    Row(
        modifier = Modifier.onFocusChanged { focused = it.hasFocus },
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        TvButton(stringResource(R.string.phone_show_clips), Modifier.focusRequester(first), ways.toLeave)
        if (moving) {
            TvButton(stringResource(R.string.phone_cancel), onClick = ways.toCancel)
        } else if (!transfer.isRunning) {
            ways.toMakeRoom?.let { TvButton(stringResource(R.string.phone_make_room), onClick = it) }
            ways.toRescue?.let { TvButton(stringResource(R.string.rescue_open), onClick = it) }
            ways.toUpdate?.let { TvButton(stringResource(R.string.library_update), onClick = it) }
            TvButton(stringResource(R.string.phone_another), onClick = ways.toAnotherPhone)
        }
    }
    // The second button takes the focus with it when it goes.
    LaunchedEffect(moving, transfer.isRunning) { if (!focused) first.requestFocus() }
}
