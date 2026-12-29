package io.github.valeng.loopivy

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text

private const val PERCENT = 100
private const val PROGRESS_SCREENS = 24
private val NumberWidth = 44.dp
private val NumberSpace = 20.dp

/** Per second. Twice as fast as Compose does it by itself, so the end of a name comes soon. */
private val ScrollSpeed = 60.dp

/** Where the text of a [NumberedStep] starts. */
val StepTextStart = NumberWidth + NumberSpace

/** Longer lines are hard to read. */
val ReadingWidth = Modifier.width(720.dp)

/** Text to read from the sofa. */
@Composable
fun BodyText(text: String, modifier: Modifier = Modifier) = Text(text, modifier, style = Look.Body)

/** Less important than [BodyText], and still readable. */
@Composable
fun HintText(text: String, modifier: Modifier = Modifier) = Text(text, modifier, style = Look.Hint)

/** The name of the one clip that a screen is about. A long one scrolls: parts of one clip only differ at the end. */
@Composable
fun ClipTitle(name: String) =
    Text(name, Modifier.basicMarquee(velocity = ScrollSpeed), style = Look.ClipName, maxLines = 1)

/** What a colour stands for. The small screen is the one from the icon. */
@Composable
fun ColorSign(color: Color, text: String, textColor: Color = Look.Quiet) {
    Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(width = 18.dp, height = 12.dp).background(color, RoundedCornerShape(3.dp)))
        Text(text, style = Look.Hint, color = textColor)
    }
}

/** What a row in a list is about. */
@Composable
fun OneLine(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = Look.Item, maxLines = 1, overflow = TextOverflow.Ellipsis)

/** [isChosen] by the user for all times without a schedule. Mint is only for what plays now. */
@Composable
fun WallpaperSign(isNow: Boolean, isChosen: Boolean) = when {
    isNow && isChosen -> ColorSign(Look.Mint, stringResource(R.string.library_wallpaper), Look.Mint)
    isNow -> ColorSign(Look.Mint, stringResource(R.string.library_scheduled), Look.Mint)
    isChosen -> ColorSign(Look.Dim, stringResource(R.string.library_unscheduled))
    else -> {}
}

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
