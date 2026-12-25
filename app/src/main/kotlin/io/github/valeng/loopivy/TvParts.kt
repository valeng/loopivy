package io.github.valeng.loopivy

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Text

private const val PERCENT = 100
private const val PROGRESS_SCREENS = 24
private val NumberWidth = 44.dp
private val NumberSpace = 20.dp

/** Where the text of a [NumberedStep] starts. */
val StepTextStart = NumberWidth + NumberSpace

private val ButtonPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)

/** Text to read from the sofa. */
@Composable
fun BodyText(text: String, modifier: Modifier = Modifier) = Text(text, modifier, style = Look.Body)

/** Less important than [BodyText], and still readable. */
@Composable
fun HintText(text: String, modifier: Modifier = Modifier) = Text(text, modifier, style = Look.Hint)

/** What a colour stands for. The small screen is the one from the icon. */
@Composable
fun ColorSign(color: Color, text: String, textColor: Color = Look.Quiet) {
    Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(width = 18.dp, height = 12.dp).background(color, RoundedCornerShape(3.dp)))
        Text(text, style = Look.Hint, color = textColor)
    }
}

@Composable
fun WallpaperSign() = ColorSign(Look.Mint, stringResource(R.string.library_wallpaper), Look.Mint)

/** The number stands on a small screen, like the ones in the icon. */
@Composable
fun NumberedStep(number: Int, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(NumberSpace)) {
        Text(
            text = number.toString(),
            modifier = Modifier.width(NumberWidth).background(Look.Raised, RoundedCornerShape(7.dp)),
            style = Look.Body,
            textAlign = TextAlign.Center,
        )
        BodyText(text)
    }
}

/** What is moving, and how far it is. */
@Composable
fun Progress(text: String, percent: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
        BodyText(text, Modifier.weight(1f))
        BodyText(stringResource(R.string.phone_percent, percent))
    }
    val lit = PROGRESS_SCREENS * percent / PERCENT
    Spacer(
        Modifier.fillMaxWidth().height(21.dp).drawBehind { drawScreens(PROGRESS_SCREENS, lit, gap = 6.dp.toPx()) },
    )
}

/** Such as "74 MB". */
@Composable
fun shortSize(bytes: Long): String = Formatter.formatShortFileSize(LocalContext.current, bytes)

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
    Button(
        onClick = onClick,
        modifier = modifier.then(width),
        scale = ButtonDefaults.scale(focusedScale = focusedScale),
        shape = ButtonDefaults.shape(Look.ButtonShape),
        colors = ButtonDefaults.colors(
            containerColor = Look.Raised,
            contentColor = Look.Text,
            focusedContainerColor = Color.White,
            focusedContentColor = Look.Night,
        ),
        contentPadding = ButtonPadding,
    ) { Text(text, width, textAlign = TextAlign.Center, style = Look.Label) }
}

/** The focus is here when the screen or the dialog opens, because Compose does not give it to anything by itself. */
@Composable
fun rememberFirstFocus(): FocusRequester {
    val requester = remember { FocusRequester() }
    LaunchedEffect(requester) { requester.requestFocus() }
    return requester
}
