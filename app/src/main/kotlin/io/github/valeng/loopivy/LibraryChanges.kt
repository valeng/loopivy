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
import io.github.valeng.loopivy.core.Library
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
fun questionAbout(doomed: List<Clip>, library: Library): Question {
    val withWallpaper = library.losesWallpaperWithout(doomed.map(Clip::id).toSet())
    val one = doomed.singleOrNull() ?: return questionAboutSeveral(doomed, withWallpaper)
    return Question(
        text = stringResource(R.string.delete_question, one.name),
        detail = stringResource(detailAbout(one.place, withWallpaper)),
        keep = stringResource(R.string.delete_keep),
        confirm = stringResource(R.string.library_delete),
    )
}

@StringRes
private fun detailAbout(place: Place?, isWallpaper: Boolean) = when (place) {
    null -> if (isWallpaper) R.string.delete_detail_playing else R.string.delete_detail
    is Place.OnDrive -> if (isWallpaper) R.string.delete_detail_drive_playing else R.string.delete_detail_drive
    is Place.OnComputer -> if (isWallpaper) R.string.delete_detail_computer_playing else R.string.delete_detail_computer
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
