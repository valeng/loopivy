package io.github.valeng.loopivy

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import androidx.tv.material3.darkColorScheme

/** 5% of a 960 x 540 dp TV screen, so nothing is lost to overscan. */
val OverscanMargin = PaddingValues(horizontal = 48.dp, vertical = 27.dp)

private val DialogWidth = 720.dp

/** Where the loops are in the icon, which is 80 wide and high. */
private const val MARK_LEFT = 2f
private const val MARK_TOP = 21.5f
private const val MARK_WIDTH = 76f
private const val MARK_HEIGHT = 37f

/** The frame of most screens: background, margins and title. */
@Composable
fun TvScreen(
    title: String,
    modifier: Modifier = Modifier,
    version: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) = TvTheme {
    Column(
        modifier = modifier.fillMaxSize().background(Look.Night).padding(OverscanMargin),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        ScreenTitle(title, version)
        content()
    }
}

/** For what comes from TV Material itself, such as the ripple of a button. */
@Composable
fun TvTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(primary = Look.Mint, background = Look.Night, surface = Look.Night),
    content = content,
)

/**
 * The icon and the name of the app, and then which screen this is. The [version] is in the right corner, for who has to
 * tell it to someone.
 */
@Composable
fun ScreenTitle(title: String, version: String? = null) {
    Row(Modifier, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        LoopMark(Modifier.size(width = 74.dp, height = 36.dp))
        Text(stringResource(R.string.app_name), style = Look.Header, fontWeight = FontWeight.Bold)
        Box(Modifier.size(width = 2.dp, height = 26.dp).background(Look.Dim))
        Text(title, style = Look.Header)
        if (version != null) {
            Spacer(Modifier.weight(1f))
            HintText(stringResource(R.string.library_version, version))
        }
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

/** A picture of a clip, or black until there is one. The thin line parts a dark picture from the dark screen. */
@Composable
fun ClipPicture(picture: ImageBitmap?, modifier: Modifier = Modifier) {
    Box(modifier.clip(Look.PictureShape).background(Color.Black).border(1.dp, Look.Edge, Look.PictureShape)) {
        if (picture != null) {
            Image(picture, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

/** What to ask, and the two answers. */
class Question(val text: String, val detail: String, val keep: String, val confirm: String)

/** Asks before something that cannot be undone. Back and the first button both keep things as they are. */
@Composable
fun ConfirmDialog(question: Question, picture: ImageBitmap? = null, onAnswer: (Boolean) -> Unit) =
    PanelDialog(onBack = { onAnswer(false) }, picture) {
        Text(question.text, style = Look.Question, maxLines = 4, overflow = TextOverflow.Ellipsis)
        HintText(question.detail)
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            TvButton(question.keep, Modifier.focusRequester(rememberFirstFocus())) { onAnswer(false) }
            TvButton(question.confirm) { onAnswer(true) }
        }
    }

/**
 * A panel in front of the screen.
 *
 * Without the property, Android makes the window 440 dp wide on a TV, whatever its content asks for.
 */
@Composable
fun PanelDialog(onBack: () -> Unit, picture: ImageBitmap? = null, content: @Composable ColumnScope.() -> Unit) =
    Dialog(onBack, DialogProperties(usePlatformDefaultWidth = false)) {
        Row(
            modifier = Modifier.width(DialogWidth).background(Look.Night, Look.PanelShape)
                .border(1.dp, Look.Edge, Look.PanelShape).padding(32.dp),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            if (picture != null) ClipPicture(picture, Modifier.size(width = 192.dp, height = 108.dp))
            Column(verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
        }
    }

/** What Back and the buttons that leave have to call. It asks [question] first while something is [moving]. */
@Composable
fun rememberLeaving(moving: Boolean, question: Question, onLeave: () -> Unit): () -> Unit {
    var asking by remember { mutableStateOf(false) }
    val leave = { if (moving) asking = true else onLeave() }

    BackHandler(onBack = leave)
    if (asking && moving) ConfirmDialog(question) { stop -> if (stop) onLeave() else asking = false }
    // It arrived while the question was open, so there is nothing left to ask.
    LaunchedEffect(moving) { if (!moving) asking = false }
    return leave
}
