package io.github.valeng.loopivy

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import androidx.tv.material3.darkColorScheme

/** 5% of a 960 x 540 dp TV screen, so nothing is lost to overscan. */
val OverscanMargin = PaddingValues(horizontal = 48.dp, vertical = 27.dp)

private val DialogWidth = 720.dp
private val ButtonPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)

/** Where the loops are in the icon, which is 80 wide and high. */
private const val MARK_LEFT = 2f
private const val MARK_TOP = 21.5f
private const val MARK_WIDTH = 76f
private const val MARK_HEIGHT = 37f

/** The frame of most screens: background, margins and title. */
@Composable
fun TvScreen(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = TvTheme {
    Column(
        modifier = modifier.fillMaxSize().background(Look.Night).padding(OverscanMargin),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        ScreenTitle(title)
        content()
    }
}

/** For what comes from TV Material itself, such as the ripple of a button. */
@Composable
fun TvTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(primary = Look.Mint, background = Look.Night, surface = Look.Night),
    content = content,
)

@Composable
fun ScreenTitle(title: String, modifier: Modifier = Modifier, style: TextStyle = Look.Title) {
    Row(modifier, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        LoopMark(Modifier.size(width = 74.dp, height = 36.dp))
        Text(title, style = style)
    }
}

/** The loops of the icon without its background. */
@Composable
fun LoopMark(modifier: Modifier = Modifier) {
    val icon = ImageVector.vectorResource(R.drawable.ic_launcher)
    val mark = remember(icon) { withoutBackground(icon) }
    Image(mark, contentDescription = null, modifier)
}

/** The background is the first path. */
private fun withoutBackground(icon: ImageVector): ImageVector =
    ImageVector.Builder("mark", MARK_WIDTH.dp, MARK_HEIGHT.dp, MARK_WIDTH, MARK_HEIGHT)
        .addGroup(translationX = -MARK_LEFT, translationY = -MARK_TOP)
        .apply {
            for (screen in icon.root.filterIsInstance<VectorPath>().drop(1)) {
                addPath(
                    pathData = screen.pathData,
                    fill = screen.fill,
                    stroke = screen.stroke,
                    strokeLineWidth = screen.strokeLineWidth,
                )
            }
        }
        .build()

/** Text to read from the sofa. */
@Composable
fun BodyText(text: String, modifier: Modifier = Modifier) = Text(text, modifier, style = Look.Body)

/** Less important than [BodyText], and still readable. */
@Composable
fun HintText(text: String, modifier: Modifier = Modifier) = Text(text, modifier, style = Look.Hint)

/** White while the remote is on it. */
@Composable
fun TvButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = modifier,
        scale = ButtonDefaults.scale(focusedScale = 1.05f),
        shape = ButtonDefaults.shape(Look.ButtonShape),
        colors = ButtonDefaults.colors(
            containerColor = Look.Raised,
            contentColor = Look.Text,
            focusedContainerColor = Color.White,
            focusedContentColor = Look.Night,
        ),
        contentPadding = ButtonPadding,
    ) { Text(text, style = Look.Label) }
}

/** A picture of a clip, or black until there is one. The thin line parts a dark picture from the dark screen. */
@Composable
fun ClipPicture(picture: ImageBitmap?, modifier: Modifier = Modifier) {
    Box(modifier.clip(Look.PictureShape).background(Color.Black).border(1.dp, Look.Edge, Look.PictureShape)) {
        if (picture != null) {
            Image(picture, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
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

/** What to ask, and the two answers. */
class Question(val text: String, val detail: String, val keep: String, val confirm: String)

/**
 * Asks before something that cannot be undone. Back and the first button both keep things as they are.
 *
 * Without the property, Android makes the window 440 dp wide on a TV, whatever its content asks for.
 */
@Composable
fun ConfirmDialog(question: Question, picture: ImageBitmap? = null, onAnswer: (Boolean) -> Unit) {
    Dialog({ onAnswer(false) }, DialogProperties(usePlatformDefaultWidth = false)) {
        Row(
            modifier = Modifier.width(DialogWidth).background(Look.Night, Look.PanelShape)
                .border(1.dp, Look.Edge, Look.PanelShape).padding(32.dp),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            if (picture != null) ClipPicture(picture, Modifier.size(width = 192.dp, height = 108.dp))
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(question.text, style = Look.Question, maxLines = 2, overflow = TextOverflow.Ellipsis)
                HintText(question.detail)
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    TvButton(question.keep, Modifier.focusRequester(rememberFirstFocus())) { onAnswer(false) }
                    TvButton(question.confirm) { onAnswer(true) }
                }
            }
        }
    }
}
