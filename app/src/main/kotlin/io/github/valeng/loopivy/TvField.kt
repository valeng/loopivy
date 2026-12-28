package io.github.valeng.loopivy

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

private val Cursor = SolidColor(Color.White)

/** One line to type with the keyboard of the TV. Its last key does [onDone], or goes on to the next field. */
@Composable
fun TvField(
    @StringRes label: Int,
    text: TextFieldState,
    modifier: Modifier = Modifier,
    type: KeyboardType = KeyboardType.Text,
    onDone: (() -> Unit)? = null,
) = Labelled(label) { named, box ->
    BasicTextField(
        state = text,
        modifier = modifier.then(named),
        textStyle = Look.Item,
        keyboardOptions = keyboardFor(type, onDone),
        onKeyboardAction = onDone?.let { done -> KeyboardActionHandler { done() } },
        lineLimits = TextFieldLineLimits.SingleLine,
        cursorBrush = Cursor,
        decorator = box,
    )
}

/** Like [TvField], for a password. With [isShown] others in the room can read it. */
@Composable
fun TvPasswordField(
    @StringRes label: Int,
    text: TextFieldState,
    isShown: Boolean,
    modifier: Modifier = Modifier,
    onDone: () -> Unit,
) = Labelled(label) { named, box ->
    BasicSecureTextField(
        state = text,
        modifier = modifier.then(named),
        textStyle = Look.Item,
        keyboardOptions = keyboardFor(KeyboardType.Password, onDone),
        onKeyboardAction = { onDone() },
        cursorBrush = Cursor,
        decorator = box,
        textObfuscationMode = if (isShown) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
    )
}

/** Without help from the keyboard, which would correct names and learn them. */
private fun keyboardFor(type: KeyboardType, onDone: (() -> Unit)?) = KeyboardOptions(
    autoCorrectEnabled = false,
    keyboardType = type,
    imeAction = if (onDone == null) ImeAction.Next else ImeAction.Done,
)

@Composable
private fun Labelled(@StringRes label: Int, field: @Composable (named: Modifier, box: TextFieldDecorator) -> Unit) {
    val name = stringResource(label)
    var isFocused by remember { mutableStateOf(false) }
    val line = if (isFocused) Modifier.border(4.dp, Color.White, Look.ButtonShape) else Modifier
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        HintText(name)
        field(Modifier.onFocusChanged { isFocused = it.isFocused }.semantics { contentDescription = name }) { text ->
            Box(
                Modifier.fillMaxWidth().background(Look.Raised, Look.ButtonShape).then(line)
                    .padding(horizontal = 18.dp, vertical = 12.dp),
            ) { text() }
        }
    }
}
