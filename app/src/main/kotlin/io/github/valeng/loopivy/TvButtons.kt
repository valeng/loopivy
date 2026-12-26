package io.github.valeng.loopivy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Text

private val ButtonPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)

@Composable
fun TvButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    WhiteWhenFocused(text, modifier, Modifier, focusedScale = 1.05f, onClick)

/** Fills a column. It does not grow, because that would take it out of the overscan margin. */
@Composable
fun WideTvButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    WhiteWhenFocused(text, modifier, Modifier.fillMaxWidth(), focusedScale = 1f, onClick)

@Composable
private fun WhiteWhenFocused(
    text: String,
    modifier: Modifier,
    width: Modifier,
    focusedScale: Float,
    onClick: () -> Unit,
) {
    // The button itself can miss that it has the focus: when the one before it goes away, Android moves the focus here
    // before the button listens.
    var isFocused by remember { mutableStateOf(false) }
    Button(
        onClick = onClick,
        modifier = modifier.onFocusChanged { isFocused = it.isFocused }.then(width),
        scale = ButtonDefaults.scale(if (isFocused) focusedScale else 1f, focusedScale),
        shape = ButtonDefaults.shape(Look.ButtonShape),
        colors = ButtonDefaults.colors(
            containerColor = if (isFocused) Color.White else Look.Raised,
            contentColor = if (isFocused) Look.Night else Look.Text,
            focusedContainerColor = Color.White,
            focusedContentColor = Look.Night,
        ),
        contentPadding = ButtonPadding,
    ) { Text(text, width, textAlign = TextAlign.Center, style = Look.Label) }
}

@Composable
fun Choices(vararg choices: Pair<Int, () -> Unit>) =
    ChoicesIn(choices.map { (text, onClick) -> stringResource(text) to onClick })

/** Buttons in a row. The focus is on the first one when they appear. */
@Composable
fun ChoicesIn(choices: List<Pair<String, () -> Unit>>) {
    val first = rememberFirstFocus()
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        choices.forEachIndexed { index, (text, onClick) ->
            TvButton(text, if (index == 0) Modifier.focusRequester(first) else Modifier, onClick)
        }
    }
}

/** The focus is here when the screen or the dialog opens, because Compose does not give it to anything by itself. */
@Composable
fun rememberFirstFocus(): FocusRequester {
    val requester = remember { FocusRequester() }
    LaunchedEffect(requester) { requester.requestFocus() }
    return requester
}
