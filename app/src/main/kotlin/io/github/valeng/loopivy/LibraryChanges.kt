package io.github.valeng.loopivy

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.github.valeng.loopivy.core.Clip
import io.github.valeng.loopivy.core.Place
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Changes the library away from the main thread, and knows whether the last change could be saved. */
class LibraryChanges(private val scope: CoroutineScope) {
    var failed by mutableStateOf(false)
        private set

    fun save(change: () -> Unit) {
        scope.launch { failed = !withContext(Dispatchers.IO) { succeeds(change) } }
    }
}

@Composable
fun rememberLibraryChanges(): LibraryChanges {
    val scope = rememberCoroutineScope()
    return remember(scope) { LibraryChanges(scope) }
}

private fun succeeds(change: () -> Unit): Boolean = try {
    change()
    true
} catch (_: IOException) {
    false
}

/** What to ask before [doomed] go. */
@Composable
fun questionAbout(doomed: List<Clip>, clips: Clips): Question {
    val withWallpaper = clips.library.losesWallpaperWithout(doomed.map(Clip::id).toSet())
    val one = doomed.singleOrNull() ?: return questionAboutSeveral(doomed, withWallpaper)
    return Question(
        text = stringResource(R.string.delete_question, one.name),
        detail = listOfNotNull(R.string.delete_wallpaper.takeIf { withWallpaper }, clips.detailAbout(one))
            .map { stringResource(it) }.joinToString(" "),
        keep = stringResource(R.string.delete_keep),
        confirm = stringResource(R.string.library_delete),
    )
}

@StringRes
private fun Clips.detailAbout(clip: Clip) = when (clip.place) {
    null -> R.string.delete_detail
    is Place.OnComputer -> R.string.delete_detail_computer
    is Place.OnPhone -> R.string.delete_detail_phone
    !in elsewhere.own -> R.string.delete_detail_drive
    else -> if (clip.id in elsewhere.away) R.string.delete_detail_own_away else R.string.delete_detail_own
}

@Composable
private fun questionAboutSeveral(doomed: List<Clip>, withWallpaper: Boolean) = Question(
    text = pluralStringResource(R.plurals.delete_several_question, doomed.size, doomed.size),
    detail = stringResource(
        if (withWallpaper) R.string.delete_several_detail_playing else R.string.delete_several_detail,
        shortSize(doomed.sumOf(Clip::sizeBytes)),
    ),
    keep = stringResource(R.string.delete_several_keep),
    confirm = stringResource(R.string.library_delete),
)
