package io.github.valeng.loopivy

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import io.github.valeng.loopivy.core.computerAddressOf

/** Wide enough for an address. */
private val FieldWidth = 420.dp

/** The computers that Loopivy knows. The remote starts on [start], and [onOther] is for one that is not there. */
@Composable
fun ComputerChoice(computers: Computers, start: String?, onOpen: (String) -> Unit, onOther: () -> Unit) =
    TvScreen(stringResource(R.string.computer_title)) {
        HintText(stringResource(R.string.computer_choose))
        // Without the one that was forgotten it is a new list, with a new place for the remote.
        key(computers.known) { ComputerList(computers, start, onOpen, onOther) }
    }

@Composable
private fun ColumnScope.ComputerList(
    computers: Computers,
    start: String?,
    onOpen: (String) -> Unit,
    onOther: () -> Unit,
) = Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
    // The last row is for another computer.
    val rows: List<String?> = computers.known + null
    val first = rememberFirstFocus()
    var focused by remember { mutableStateOf(start?.takeIf(rows::contains) ?: rows.first()) }
    val startRow = remember { focused }
    LazyColumn(
        modifier = Modifier.weight(1f).fillMaxHeight(),
        state = rememberLazyListState(initialFirstVisibleItemIndex = rows.indexOf(startRow)),
        // Room for the white line around the first and the last one.
        contentPadding = PaddingValues(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(rows, key = { it.orEmpty() }) { address ->
            TvRow(
                modifier = (if (address == startRow) Modifier.focusRequester(first) else Modifier)
                    .onFocusChanged { if (it.isFocused) focused = address },
                onClick = { if (address == null) onOther() else onOpen(address) },
            ) {
                RowIcon(if (address == null) R.drawable.ic_add else R.drawable.ic_computer)
                val name = address ?: stringResource(R.string.computer_other)
                Text(name, style = Look.Item, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            }
        }
    }
    About(focused, computers::forget)
}

@Composable
private fun About(address: String?, onForget: (String) -> Unit) = Column(
    modifier = Modifier.width(PanelWidth),
    verticalArrangement = Arrangement.spacedBy(16.dp),
) {
    if (address == null) {
        HintText(stringResource(R.string.computer_other_hint))
    } else {
        var asking by remember { mutableStateOf(false) }
        HintText(stringResource(R.string.computer_choice_hint))
        WideTvButton(stringResource(R.string.computer_forget)) { asking = true }
        if (asking) {
            ConfirmDialog(forgetting(address)) { confirmed ->
                asking = false
                if (confirmed) onForget(address)
            }
        }
    }
}

@Composable
private fun forgetting(address: String) = Question(
    text = stringResource(R.string.computer_forget_question, address),
    detail = stringResource(R.string.computer_forget_detail),
    keep = stringResource(R.string.computer_forget_keep),
    confirm = stringResource(R.string.computer_forget_confirm),
)

/** Asks for the address of a computer, starting with [typed]. */
@Composable
fun AddressForm(typed: String, onOpen: (String) -> Unit, onBack: () -> Unit) =
    TvScreen(stringResource(R.string.computer_title)) {
        val text = rememberTextFieldState(typed)
        var isBad by remember { mutableStateOf(false) }
        val open = {
            val address = computerAddressOf(text.text.toString())
            isBad = address == null
            if (address != null) onOpen(address)
        }
        BackHandler(onBack = onBack)
        BodyText(stringResource(if (isBad) R.string.computer_address_bad else R.string.computer_which), ReadingWidth)
        Column(Modifier.width(FieldWidth)) {
            val first = Modifier.focusRequester(rememberFirstFocus())
            // The keyboard for web addresses has the dot on its first page.
            TvField(R.string.computer_address, text, first, KeyboardType.Uri, open)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            TvButton(stringResource(R.string.computer_open), onClick = open)
            TvButton(stringResource(R.string.go_back), onClick = onBack)
        }
        HintText(stringResource(R.string.computer_address_hint), ReadingWidth)
    }
