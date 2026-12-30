package io.github.valeng.loopivy

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect

/** Asked once, before the first look that the user does not start. */
@Composable
fun DailyQuestion(daily: DailyLook) = TvScreen(stringResource(R.string.daily_title)) {
    BodyText(stringResource(R.string.daily_question), ReadingWidth)
    HintText(stringResource(R.string.daily_question_detail), ReadingWidth)
    if (rememberReach(daily) == Reach.UNREAD) HintText(stringResource(Reach.UNREAD.text), ReadingWidth)
    Choices(R.string.daily_yes to rememberTurningOn(daily), R.string.daily_no to { daily.turn(on = false) })
}

/** On or off, and what that means on this TV. */
@Composable
fun DailySwitch(daily: DailyLook) {
    val reach = rememberReach(daily)
    val turnOn = rememberTurningOn(daily)
    val isOn = daily.isOn == true
    Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
        TvButton(stringResource(if (isOn) R.string.daily_on else R.string.daily_off)) {
            if (isOn) daily.turn(on = false) else turnOn()
        }
        HintText(stringResource(if (isOn) reach.text else R.string.daily_off_detail), Modifier.weight(1f))
    }
}

/** The user may come back from the settings, or from Android's question. */
@Composable
private fun rememberReach(daily: DailyLook): Reach {
    var reach by remember { mutableStateOf(daily.reach) }
    LifecycleResumeEffect(daily) {
        reach = daily.reach
        onPauseOrDispose { }
    }
    return reach
}

/**
 * From Android 13 on, Android asks the user about notifications, but Google TV allows them by itself. After a no there,
 * Loopivy still looks, and the screen with the clips says what it found.
 */
@Composable
private fun rememberTurningOn(daily: DailyLook): () -> Unit {
    val request = rememberLauncherForActivityResult(RequestPermission()) { daily.turn(on = true) }
    return {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || daily.reach != Reach.BLOCKED) {
            daily.turn(on = true)
        } else {
            request.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
