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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.focusRequester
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
import io.github.valeng.loopivy.companion.PhoneState
import io.github.valeng.loopivy.companion.QrCode
import io.github.valeng.loopivy.companion.Transfer
import io.github.valeng.loopivy.companion.YouTubeProblem
import io.github.valeng.loopivy.companion.homeNetworkAddress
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
    computers: Computers,
    ways: PhoneWays,
    findAddress: () -> InetAddress? = ::homeNetworkAddress,
) {
    WithRescues(clips, ways.toClips) { onRescue -> PageOnPhone(clips, updates, computers, ways, onRescue, findAddress) }
}

/** The phone page is open while this shows, and not a moment longer. */
@Composable
private fun PageOnPhone(
    clips: Clips,
    updates: Updates,
    computers: Computers,
    ways: PhoneWays,
    onRescue: (Rescue) -> Unit,
    findAddress: () -> InetAddress?,
) {
    val context = LocalContext.current
    val phone = (context.applicationContext as LoopivyApp).loopPhone
    var attempt by remember { mutableIntStateOf(0) }
    var session by remember { mutableStateOf<PhoneSession?>(null) }
    LifecycleStartEffect(attempt) {
        // The phone asks from its own thread.
        val offer = { ContextCompat.getMainExecutor(context).execute(updates::offerPart) }
        val youTube = TvYouTube(context, offer)
        val shared = PhoneComputers(computers) { video, address -> clips.link(video, address) }
        session = openPhoneSession(context, findAddress(), clips, youTube, shared)
        if (session != null) youTube.prepare()
        onStopOrDispose {
            session?.close()
            youTube.close()
            shared.close()
        }
    }

    // The page stays open behind this, so the phone waits for its answer.
    if (updates.offersPart) return UpdateScreen(updates, updates::leave)

    // Nobody touches the remote while a clip arrives, and a sleeping TV would end the transfer.
    TvScreen(stringResource(R.string.phone_title), Modifier.keepScreenOn()) {
        val open = session
        val code = open?.state?.code
        when {
            open == null -> Message(R.string.phone_no_network, R.string.phone_try_again) { attempt++ }
            // Starts anew when the phone app is forgotten, because the focus was on that button.
            code != null -> key(phone.state == PhoneState.NONE) {
                CodeToScan(open, code, phone, clips.rescues.waiting, ways.toClips, onRescue)
            }
            else -> {
                val makeRoom = ways.toStorage.takeIf { clips.library.storedClips.isNotEmpty() }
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
    phone: LoopPhone,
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
                if (rescues.isEmpty()) ForgetPhoneApp(phone)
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
    val leave = rememberLeaving(moving, stopQuestion(transfer), phoneWays.toClips)

    TransferStatus(transfer)
    Waiting(rescues)
    val roomFor = transfer.roomNeeded()
    // YouTube changed, and a newer Loopivy may know how.
    val outdated = (transfer as? Transfer.Failed)?.youTube == YouTubeProblem.BROKEN
    TransferButtons(
        transfer = transfer,
        first = R.string.phone_show_clips to leave,
        onCancel = session::cancelTransfer,
        others = listOfNotNull(
            if (roomFor != null && onMakeRoom != null) R.string.phone_make_room to { onMakeRoom(roomFor) } else null,
            rescues.firstOrNull()?.let { R.string.rescue_open to { onRescue(it) } },
            if (outdated) R.string.library_update to phoneWays.toUpdate else null,
            R.string.phone_another to session::renewCode,
        ),
    )
}
