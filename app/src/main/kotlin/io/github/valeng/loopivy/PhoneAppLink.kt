package io.github.valeng.loopivy

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import io.github.valeng.loopivy.companion.PhoneState

/** Ends the link with the phone app, after a question. Nothing while no app is linked. */
@Composable
internal fun ForgetPhoneApp(phone: LoopPhone) {
    if (phone.state == PhoneState.NONE) return
    var asking by remember { mutableStateOf(false) }
    TvButton(stringResource(R.string.phone_app_forget)) { asking = true }
    if (asking) {
        val question = Question(
            text = stringResource(R.string.phone_app_forget_question),
            detail = stringResource(R.string.phone_app_forget_detail),
            keep = stringResource(R.string.computer_forget_keep),
            confirm = stringResource(R.string.computer_forget_confirm),
        )
        ConfirmDialog(question) { confirmed ->
            asking = false
            if (confirmed) phone.forget()
        }
    }
}
