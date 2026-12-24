package io.github.valeng.loopivy

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import androidx.tv.material3.darkColorScheme

/** 5% of a 960 x 540 dp TV screen, so nothing is lost to overscan. */
private val OverscanMargin = PaddingValues(horizontal = 48.dp, vertical = 27.dp)

private val DialogWidth = 520.dp

/** The frame of every screen: background, margins and title. */
@Composable
fun TvScreen(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    MaterialTheme(colorScheme = darkColorScheme()) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(colorResource(R.color.background))
                .padding(OverscanMargin),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text(text = title, style = MaterialTheme.typography.displaySmall, color = Color.White)
            content()
        }
    }
}

/** Text to read from the sofa. */
@Composable
fun BodyText(text: String, modifier: Modifier = Modifier) {
    Text(text = text, modifier = modifier, style = MaterialTheme.typography.headlineSmall, color = Color.White)
}

/** Less important than [BodyText], and still readable. */
@Composable
fun HintText(text: String, modifier: Modifier = Modifier) {
    Text(text = text, modifier = modifier, style = MaterialTheme.typography.bodyLarge, color = Color.LightGray)
}

/** The focus is here when the screen or the dialog opens, because Compose does not give it to anything by itself. */
@Composable
fun rememberFirstFocus(): FocusRequester {
    val requester = remember { FocusRequester() }
    LaunchedEffect(requester) { requester.requestFocus() }
    return requester
}

/** Asks before something that cannot be undone. Back and the first button both keep things as they are. */
@Composable
fun ConfirmDialog(question: String, detail: String, keep: String, confirm: String, onAnswer: (Boolean) -> Unit) {
    Dialog(onDismissRequest = { onAnswer(false) }) {
        Surface(
            shape = MaterialTheme.shapes.large,
            colors = SurfaceDefaults.colors(containerColor = colorResource(R.color.dialog), contentColor = Color.White),
        ) {
            Column(
                modifier = Modifier.width(DialogWidth).padding(32.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                BodyText(question)
                HintText(detail)
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Button(onClick = { onAnswer(false) }, modifier = Modifier.focusRequester(rememberFirstFocus())) {
                        Text(keep)
                    }
                    OutlinedButton(onClick = { onAnswer(true) }) { Text(confirm) }
                }
            }
        }
    }
}
