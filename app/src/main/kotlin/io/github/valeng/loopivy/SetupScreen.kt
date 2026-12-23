package io.github.valeng.loopivy

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import androidx.tv.material3.darkColorScheme
import io.github.valeng.loopivy.core.SetupStep

/** 5% of a 960 x 540 dp TV screen, so nothing is lost to overscan. */
private val OverscanMargin = PaddingValues(horizontal = 48.dp, vertical = 27.dp)

@Composable
fun SetupScreen(steps: List<SetupStep>, onClose: () -> Unit) {
    val closeButton = remember { FocusRequester() }
    LaunchedEffect(Unit) { closeButton.requestFocus() }

    MaterialTheme(colorScheme = darkColorScheme()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colorResource(R.color.background))
                .padding(OverscanMargin),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text(
                text = stringResource(R.string.setup_title),
                style = MaterialTheme.typography.displaySmall,
                color = Color.White,
            )
            steps.forEachIndexed { index, step -> SetupStepRow(number = index + 1, step = step) }
            Button(onClick = onClose, modifier = Modifier.focusRequester(closeButton)) {
                Text(stringResource(R.string.setup_done))
            }
            Text(
                text = stringResource(R.string.setup_unofficial),
                style = MaterialTheme.typography.bodyLarge,
                color = Color.LightGray,
            )
        }
    }
}

@Composable
private fun SetupStepRow(number: Int, step: SetupStep) {
    Row {
        Text(
            text = stringResource(R.string.setup_step_number, number),
            modifier = Modifier.width(48.dp).alignByBaseline(),
            style = MaterialTheme.typography.headlineSmall,
            color = Color.White,
        )
        Text(
            text = stringResource(step.text),
            modifier = Modifier.alignByBaseline(),
            style = MaterialTheme.typography.headlineSmall,
            color = Color.White,
        )
    }
}

private val SetupStep.text: Int
    @StringRes get() = when (this) {
        SetupStep.INSTALL_PROJECTIVY -> R.string.setup_install_projectivy
        SetupStep.CONFIRM_PREMIUM -> R.string.setup_confirm_premium
        SetupStep.CHOOSE_LOOPIVY -> R.string.setup_choose_loopivy
    }
