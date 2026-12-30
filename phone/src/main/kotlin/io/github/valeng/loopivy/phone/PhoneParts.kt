package io.github.valeng.loopivy.phone

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.github.valeng.loopivy.Look

@Composable
internal fun BodyText(text: String) = BasicText(text, style = Letters.Body)

@Composable
internal fun HintText(text: String) = BasicText(text, style = Letters.Hint)

@Composable
internal fun Header(@StringRes text: Int) =
    BasicText(stringResource(text), Modifier.semantics { heading() }, style = Letters.Header)

/** Something that belongs together, on its own ground. */
@Composable
internal fun Panel(content: @Composable ColumnScope.() -> Unit) = Column(
    modifier = Modifier.fillMaxWidth().background(Look.Panel, Look.PanelShape).padding(18.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
    content = content,
)

/** The one thing to do now is mint, and all others are quiet. */
@Composable
internal fun WideButton(@StringRes text: Int, isMain: Boolean = false, onClick: () -> Unit) {
    val style = Letters.Name.copy(
        color = if (isMain) Look.Night else Look.Text,
        fontWeight = if (isMain) FontWeight.Bold else FontWeight.Medium,
        textAlign = TextAlign.Center,
    )
    TextButton(stringResource(text), Modifier.fillMaxWidth(), style, if (isMain) Look.Mint else Look.Raised, onClick)
}

/** Next to the thing that it is about. [spoken] names that thing for who cannot see it. */
@Composable
internal fun SmallButton(@StringRes text: Int, spoken: String, onClick: () -> Unit) =
    TextButton(
        text = stringResource(text),
        modifier = Modifier.semantics { contentDescription = spoken },
        style = Letters.Hint.copy(color = Look.Text, fontWeight = FontWeight.Medium),
        ground = Look.Raised,
        onClick = onClick,
    )

@Composable
private fun TextButton(text: String, modifier: Modifier, style: TextStyle, ground: Color, onClick: () -> Unit) = Box(
    modifier = modifier.clip(Look.ButtonShape).background(ground).clickable(role = Role.Button, onClick = onClick)
        .defaultMinSize(minHeight = 48.dp).padding(horizontal = 14.dp, vertical = 11.dp),
    contentAlignment = Alignment.Center,
) { BasicText(text, style = style) }

/** Mint means "done", as on the TV. The small screen is the one from the icon. */
@Composable
internal fun DoneSign(text: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(width = 15.dp, height = 10.dp).background(Look.Mint, RoundedCornerShape(2.5.dp)))
    BasicText(text, Modifier.padding(start = 8.dp), style = Letters.Hint.copy(color = Look.Mint))
}

@Composable
internal fun NumberedStep(number: Int, @StringRes text: Int) = Row {
    val style = Letters.Body.copy(color = Look.Teal, fontWeight = FontWeight.Bold)
    BasicText("$number", Modifier.width(26.dp), style = style)
    BodyText(stringResource(text))
}

/** Asks before something ends that the user may still want. */
@Composable
internal fun Question(
    title: String,
    detail: String,
    @StringRes yes: Int,
    @StringRes no: Int?,
    onYes: () -> Unit,
    onNo: () -> Unit,
) = Dialog(onDismissRequest = onNo) {
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Panel {
            BasicText(title, Modifier.semantics { heading() }, style = Letters.Header)
            BodyText(detail)
            WideButton(yes, isMain = true, onClick = onYes)
            if (no != null) WideButton(no, onClick = onNo)
        }
    }
}
