package io.github.valeng.loopivy

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.Text
import io.github.valeng.loopivy.core.SetupStep

@Composable
fun SetupScreen(steps: List<SetupStep>, onContinue: () -> Unit) = TvScreen(stringResource(R.string.setup_title)) {
    steps.forEachIndexed { index, step -> SetupStepRow(number = index + 1, step = step) }
    Button(onClick = onContinue, modifier = Modifier.focusRequester(rememberFirstFocus())) {
        Text(stringResource(R.string.setup_done))
    }
    HintText(stringResource(R.string.setup_unofficial))
}

@Composable
private fun SetupStepRow(number: Int, step: SetupStep) {
    Row {
        BodyText(stringResource(R.string.setup_step_number, number), Modifier.width(48.dp).alignByBaseline())
        BodyText(stringResource(step.text), Modifier.alignByBaseline())
    }
}

private val SetupStep.text: Int
    @StringRes get() = when (this) {
        SetupStep.INSTALL_PROJECTIVY -> R.string.setup_install_projectivy
        SetupStep.CONFIRM_PREMIUM -> R.string.setup_confirm_premium
        SetupStep.CHOOSE_LOOPIVY -> R.string.setup_choose_loopivy
    }
