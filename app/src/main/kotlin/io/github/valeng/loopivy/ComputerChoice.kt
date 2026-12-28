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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.tv.material3.Text
import io.github.valeng.loopivy.core.computerAddressOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Wide enough for an address. */
private val FieldWidth = 420.dp

/** Between two looks for computers that were not on, or did not hear the question. */
private const val LOOK_AGAIN_MILLIS = 30_000L

/** The computers that Loopivy knows or finds. The remote starts on [start]. [onOther] is for one that is not there. */
@Composable
fun ComputerChoice(computers: Computers, start: String?, onOpen: (String) -> Unit, onOther: () -> Unit) {
    val isLooking = looksFor(computers)
    TvScreen(stringResource(R.string.computer_title)) {
        if (computers.listed.isEmpty()) {
            BodyText(stringResource(if (isLooking) R.string.computer_looking else R.string.computer_none), ReadingWidth)
            Choices(R.string.computer_type to onOther)
            if (!isLooking) HintText(stringResource(R.string.computer_none_hint), ReadingWidth)
        } else {
            HintText(stringResource(if (isLooking) R.string.computer_choose_looking else R.string.computer_choose))
            // Without the one that was forgotten it is a new list, with a new place for the remote.
            key(computers.known) { ComputerList(computers, start, onOpen, onOther) }
        }
    }
}

/** Looks for computers as long as this shows. True until the first look is over. */
@Composable
private fun looksFor(computers: Computers): Boolean {
    val owner = LocalLifecycleOwner.current
    var isFirst by remember { mutableStateOf(true) }
    LaunchedEffect(owner, computers) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                withContext(Dispatchers.IO) { computers.look() }
                isFirst = false
                delay(LOOK_AGAIN_MILLIS)
            }
        }
    }
    return isFirst
}

@Composable
private fun ColumnScope.ComputerList(
    computers: Computers,
    start: String?,
    onOpen: (String) -> Unit,
    onOther: () -> Unit,
) = Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
    // The last row is for another computer.
    val names = computers.listed
    val rows: List<String?> = names.keys.toList() + null
    val first = rememberFirstFocus()
    var focused by remember { mutableStateOf(start?.takeIf(rows::contains) ?: rows.first()) }
    val startRow = remember { focused }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = rows.indexOf(startRow))
    // The ones that turn up later must not push the row that the remote is on off the screen.
    LaunchedEffect(rows) { if (!list.showsAllOf(focused.orEmpty())) list.scrollToItem(rows.indexOf(focused)) }
    LazyColumn(
        modifier = Modifier.weight(1f).fillMaxHeight(),
        state = list,
        // Room for the white line around the first and the last one.
        contentPadding = PaddingValues(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(rows, key = { it.orEmpty() }) { address ->
            val modifier = (if (address == startRow) Modifier.focusRequester(first) else Modifier)
                .onFocusChanged { if (it.isFocused) focused = address }
            if (address == null) {
                NameRow(R.drawable.ic_add, stringResource(R.string.computer_other), address = "", modifier, onOther)
            } else {
                val name = names.getValue(address)
                NameRow(R.drawable.ic_computer, name, address.takeIf { it != name }.orEmpty(), modifier) {
                    onOpen(address)
                }
            }
        }
    }
    About(focused, isKnown = focused in computers.known, computers::forget)
}

@Composable
private fun NameRow(icon: Int, name: String, address: String, modifier: Modifier, onClick: () -> Unit) =
    TvRow(modifier, onClick) {
        RowIcon(icon)
        Column {
            Text(name, style = Look.Item, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            if (address.isNotEmpty()) Text(address, style = Look.Hint, maxLines = 1)
        }
    }

private fun LazyListState.showsAllOf(row: String) = layoutInfo.run {
    visibleItemsInfo.any { it.key == row && it.offset >= 0 && it.offset + it.size <= viewportEndOffset }
}

@Composable
private fun About(address: String?, isKnown: Boolean, onForget: (String) -> Unit) = Column(
    modifier = Modifier.width(PanelWidth),
    verticalArrangement = Arrangement.spacedBy(16.dp),
) {
    if (address == null) {
        HintText(stringResource(R.string.computer_other_hint))
    } else {
        var asking by remember { mutableStateOf(false) }
        HintText(stringResource(R.string.computer_choice_hint))
        if (isKnown) WideTvButton(stringResource(R.string.computer_forget)) { asking = true }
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
