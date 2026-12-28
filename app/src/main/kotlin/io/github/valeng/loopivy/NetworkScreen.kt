package io.github.valeng.loopivy

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleStartEffect
import io.github.valeng.loopivy.shares.SignIn
import java.io.Serializable

/** The computer that is open, or the one that was open or typed last. */
data class ChosenComputer(val address: String? = null, val isOpen: Boolean = false) : Serializable {
    private companion object {
        const val serialVersionUID = 1L
    }
}

/** Where the user is on the home network: at a computer, and in a folder there. */
class NetworkPlace(val computer: MutableState<ChosenComputer>, val folder: MutableState<DrivePlace>)

/** Adds clips from shared folders on the home network. [place] outlives the screen. */
@Composable
fun NetworkScreen(clips: Clips, computers: Computers, place: NetworkPlace, ways: FolderWays) {
    var chosen by place.computer
    val address = chosen.address
    val open = { other: String ->
        place.folder.value = DrivePlace()
        chosen = ChosenComputer(other, isOpen = true)
    }
    when {
        chosen.isOpen && address != null -> {
            ComputerOnScreen(clips, { OpenComputer(address, it, computers) }, place.folder, ways) {
                chosen = ChosenComputer(address)
            }
        }
        // An address that did not work comes back here, to be corrected.
        computers.known.isEmpty() || address != null && address !in computers.known ->
            AddressForm(address.orEmpty(), open) {
                if (computers.known.isEmpty()) ways.toClips() else chosen = ChosenComputer()
            }
        else -> ComputerChoice(computers, address, open, onOther = { chosen = ChosenComputer("") })
    }
}

@Composable
private fun ComputerOnScreen(
    clips: Clips,
    open: (SignIn?) -> OpenComputer,
    folder: MutableState<DrivePlace>,
    ways: FolderWays,
    onLeave: () -> Unit,
) {
    var typed by remember { mutableStateOf<SignIn?>(null) }
    val computer = remember(typed) { open(typed) }
    LifecycleStartEffect(computer) { onStopOrDispose { computer.stop() } }
    CopyScreen(clips, computer.source, ways) { onVideo ->
        ComputerBrowser(clips, computer, folder, onVideo, onSignIn = { typed = it }, onLeave)
    }
}
