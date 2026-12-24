package io.github.valeng.loopivy

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Text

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
