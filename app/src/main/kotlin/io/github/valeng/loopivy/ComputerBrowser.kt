package io.github.valeng.loopivy

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.valeng.loopivy.core.DriveVideo
import io.github.valeng.loopivy.shares.ShareProblem
import io.github.valeng.loopivy.shares.SignIn
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Between two looks at an open folder. Seldom, because a look can wake up a disk that sleeps. */
private const val LOOK_AGAIN_MILLIS = 30_000L

/** After this long, the user sees that Loopivy waits. */
private const val SLOW_MILLIS = 1_000L

/** The folders of [computer], or what is in the way. [onSignIn] opens it again as someone else. */
@Composable
fun ComputerBrowser(
    clips: Clips,
    computer: OpenComputer,
    place: MutableState<DrivePlace>,
    onVideo: (DriveVideo) -> Unit,
    onSignIn: (SignIn) -> Unit,
    onLeave: () -> Unit,
) {
    var attempt by remember { mutableIntStateOf(0) }
    val view = rememberComputerView(computer, place.value.folder, attempt)
    val up = if (view is ComputerView.Folder) view.inside.up else upFrom(place.value.folder)
    val back = { if (up == null) onLeave() else place.value = up }
    BackHandler(onBack = back)
    when (view) {
        is ComputerView.Folder ->
            FolderOnScreen(view.inside, clips, computer.source, place, onVideo, R.string.go_back, back)
        is ComputerView.Trouble ->
            TroubleOnScreen(computer, view.problem, onRetry = { attempt++ }, onSignIn, back)
        ComputerView.Opening -> TvScreen(stringResource(R.string.computer_title)) {
            BodyText(stringResource(R.string.computer_opening, computer.address))
            Choices(R.string.phone_cancel to back)
        }
        // Most computers answer before there is anything to say.
        null -> TvScreen(stringResource(R.string.computer_title)) {}
    }
}

/** Looks again now and then, but never signs in twice with the same words: some computers then lock the user out. */
@Composable
private fun rememberComputerView(computer: OpenComputer, folder: File?, attempt: Int): ComputerView? {
    val owner = LocalLifecycleOwner.current
    var view by remember(computer) { mutableStateOf<ComputerView?>(null) }
    LaunchedEffect(owner, computer, folder, attempt) {
        if (view is ComputerView.Trouble) view = ComputerView.Opening
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (view?.needsUser != true) {
                val waiting = launch {
                    delay(SLOW_MILLIS)
                    if (view !is ComputerView.Trouble) view = ComputerView.Opening
                }
                view = withContext(Dispatchers.IO) { computer.look(folder) }
                waiting.cancel()
                delay(LOOK_AGAIN_MILLIS)
            }
        }
    }
    return view
}

/** Whether another look only helps after the user has done something. */
private val ComputerView.needsUser
    get() = this is ComputerView.Trouble && problem != ShareProblem.NO_ANSWER

/** Null at the start, which has an empty path. */
private fun upFrom(folder: File?) =
    folder?.takeIf { it.path.isNotEmpty() }?.let { DrivePlace(it.parentFile, focused = it) }

@Composable
private fun TroubleOnScreen(
    computer: OpenComputer,
    problem: ShareProblem,
    onRetry: () -> Unit,
    onSignIn: (SignIn) -> Unit,
    onBack: () -> Unit,
) {
    var asOther by remember { mutableStateOf(false) }
    val needed = stringResource(R.string.computer_sign_in_needed, computer.address)
    when {
        asOther -> SignInForm(needed, user = "", onSignIn, onBack = { asOther = false })
        problem == ShareProblem.SIGN_IN_NEEDED -> SignInForm(needed, computer.user, onSignIn, onBack)
        problem == ShareProblem.WRONG_SIGN_IN -> {
            val wrong = stringResource(R.string.computer_sign_in_wrong, computer.address)
            SignInForm(wrong, computer.user, onSignIn, onBack)
        }
        else -> TvScreen(stringResource(R.string.computer_title)) {
            val back = R.string.go_back to onBack
            when (problem) {
                ShareProblem.NOT_ALLOWED -> {
                    BodyText(stringResource(R.string.computer_not_allowed), ReadingWidth)
                    Choices(back, R.string.computer_sign_in_other to { asOther = true })
                }
                ShareProblem.NOT_AT_HOME -> {
                    BodyText(stringResource(R.string.computer_not_at_home, computer.address), ReadingWidth)
                    Choices(back)
                }
                else -> {
                    BodyText(stringResource(R.string.computer_no_answer, computer.address), ReadingWidth)
                    Choices(R.string.phone_try_again to onRetry, back)
                    HintText(stringResource(R.string.computer_no_answer_hint), ReadingWidth)
                }
            }
        }
    }
}

/** [text] says why. The fields are at the top, because the keyboard covers the lower half of the screen. */
@Composable
private fun SignInForm(text: String, user: String, onSignIn: (SignIn) -> Unit, onBack: () -> Unit) =
    TvScreen(stringResource(R.string.computer_title)) {
        val name = rememberTextFieldState(user)
        // Not saveable: that would hand the password to Android, unencrypted.
        val password = remember { TextFieldState() }
        var isShown by remember { mutableStateOf(false) }
        val first = Modifier.focusRequester(rememberFirstFocus())
        val done = {
            val typed = name.text.trim().toString()
            if (typed.isNotEmpty()) onSignIn(SignIn(typed, password.text.toString()))
        }
        BackHandler(onBack = onBack)
        BodyText(text)
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Box(Modifier.weight(1f)) {
                TvField(R.string.computer_user, name, if (user.isEmpty()) first else Modifier)
            }
            Box(Modifier.weight(1f)) {
                TvPasswordField(
                    R.string.computer_password,
                    password,
                    isShown,
                    if (user.isEmpty()) Modifier else first,
                    done,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            TvButton(stringResource(R.string.computer_sign_in), onClick = done)
            val show = if (isShown) R.string.computer_hide_password else R.string.computer_show_password
            TvButton(stringResource(show)) { isShown = !isShown }
            TvButton(stringResource(R.string.go_back), onClick = onBack)
        }
        HintText(stringResource(R.string.computer_sign_in_hint), ReadingWidth)
    }
