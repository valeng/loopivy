package io.github.valeng.loopivy

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleStartEffect
import io.github.valeng.loopivy.media.Shrink

private val WORDS = wordsFor(title = R.string.rescue_open, notSaved = R.string.library_save_failed)
private val DRIVE_WORDS = wordsFor(title = R.string.drive_make, notSaved = R.string.drive_not_saved)

private fun wordsFor(@StringRes title: Int, @StringRes notSaved: Int) = MakingWords(
    title = title,
    running = R.string.rescue_running,
    stopDetail = R.string.rescue_stop_detail,
    failed = R.string.rescue_failed,
    notSaved = notSaved,
    no = R.string.rescue_no,
    back = R.string.go_back,
)

/**
 * Shows [content] until it calls its `onRescue`, and then the work on that video. [onBack] follows when that ends,
 * whatever came of it.
 */
@Composable
fun WithRescues(
    clips: Clips,
    onShowClips: () -> Unit,
    onBack: () -> Unit = {},
    content: @Composable (onRescue: (Rescue) -> Unit) -> Unit,
) {
    var rescuing by remember { mutableStateOf<Rescue?>(null) }
    // Refused videos can be large, so they wait only while someone is here to answer.
    LifecycleStartEffect(clips) {
        onStopOrDispose {
            rescuing = null
            clips.rescues.run { dropLater(waiting) }
        }
    }
    val rescue = rescuing
    if (rescue == null) {
        content { rescuing = it }
    } else {
        val back = {
            rescuing = null
            onBack()
        }
        val drop = {
            if (rescue is Rescue.OnTv) clips.rescues.dropLater(listOf(rescue))
            back()
        }
        RescueScreen(clips, rescue, onBack = back, onDrop = drop, onShowClips = onShowClips)
    }
}

/** Makes a version that plays of a video that this TV refused. After [onBack] the video still waits, unless dropped. */
@Composable
private fun RescueScreen(
    clips: Clips,
    rescue: Rescue,
    onBack: () -> Unit,
    onDrop: () -> Unit,
    onShowClips: () -> Unit,
) {
    val isOnDrive = rescue is Rescue.OnDrive
    val making = remember {
        Making(rescue.name, rescue.sizeBytes, rescue.versions) { version, onProgress ->
            clips.rescue(rescue, version, onProgress)
        }
    }
    MakingScreen(
        clips = clips,
        making = making,
        words = if (isOnDrive) DRIVE_WORDS else WORDS,
        ways = MakingWays(onLeave = onBack, onNo = onDrop),
        offer = {
            Offer(rescue.versions)
            if (isOnDrive) HintText(stringResource(R.string.drive_make_detail), ReadingWidth)
        },
        result = { clip ->
            val added = if (isOnDrive) R.string.drive_linked else R.string.phone_added
            BodyText(stringResource(added, clip.name), ReadingWidth)
            Choices(R.string.phone_show_clips to onShowClips, R.string.go_back to onBack)
        },
    )
}

@Composable
private fun Offer(versions: List<Shrink>) {
    val usual = versions.first()
    val full = versions.last()
    val detail = if (full == usual) {
        stringResource(R.string.rescue_detail, usual.width, usual.height)
    } else {
        stringResource(R.string.rescue_detail_two)
    }
    BodyText(detail, ReadingWidth)
    fewerPictures(usual.keepsOneIn, full.keepsOneIn)?.let { HintText(it, ReadingWidth) }
}

/** Null when no version leaves any out. */
@Composable
private fun fewerPictures(usual: Int, full: Int): String? = when {
    full == 1 -> null
    full == usual -> stringResource(R.string.rescue_fewer, usual)
    usual == 1 -> stringResource(R.string.rescue_fewer_full, full)
    else -> stringResource(R.string.rescue_fewer_each, usual, full)
}

/** Which videos wait for an answer, if any. */
@Composable
fun Waiting(rescues: List<Rescue>) {
    val first = rescues.firstOrNull() ?: return
    HintText(pluralStringResource(R.plurals.rescue_waiting, rescues.size, rescues.size, first.name), ReadingWidth)
}
