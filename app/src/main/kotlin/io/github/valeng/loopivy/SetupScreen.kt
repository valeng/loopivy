package io.github.valeng.loopivy

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import io.github.valeng.loopivy.core.SetupStep

private val NumberWidth = 44.dp
private val NumberSpace = 20.dp

@Composable
fun SetupScreen(steps: List<SetupStep>, onContinue: () -> Unit) = TvTheme {
    Row(
        modifier = Modifier.fillMaxSize().background(Look.Night).padding(OverscanMargin),
        horizontalArrangement = Arrangement.spacedBy(56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
            LoopMark(Modifier.size(width = 260.dp, height = 127.dp))
            Text(stringResource(R.string.setup_title), style = Look.Title)
        }
        Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
            steps.forEachIndexed { index, step -> SetupStepRow(number = index + 1, step = step) }
            Column(Modifier.padding(start = NumberWidth + NumberSpace), Arrangement.spacedBy(18.dp)) {
                TvButton(
                    text = stringResource(R.string.setup_done),
                    modifier = Modifier.focusRequester(rememberFirstFocus()),
                    onClick = onContinue,
                )
                HintText(stringResource(R.string.setup_unofficial))
            }
        }
    }
}

/** The number stands on a small screen, like the ones in the icon. */
@Composable
private fun SetupStepRow(number: Int, step: SetupStep) {
    Row(horizontalArrangement = Arrangement.spacedBy(NumberSpace)) {
        Text(
            text = number.toString(),
            modifier = Modifier.width(NumberWidth).background(Look.Raised, RoundedCornerShape(7.dp)),
            style = Look.Body,
            textAlign = TextAlign.Center,
        )
        BodyText(stringResource(step.text))
    }
}

private val SetupStep.text: Int
    @StringRes get() = when (this) {
        SetupStep.INSTALL_PROJECTIVY -> R.string.setup_install_projectivy
        SetupStep.CONFIRM_PREMIUM -> R.string.setup_confirm_premium
        SetupStep.CHOOSE_LOOPIVY -> R.string.setup_choose_loopivy
    }
