package io.github.valeng.loopivy

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.util.UUID

/**
 * All playlists or all schedules, or the one that is open. Every change is saved at once, so Back never discards
 * anything. A new one is saved with its first change, so opening it and going back leaves nothing behind.
 */
@Composable
fun <T : Any> AllOrOne(
    clips: Clips,
    texts: AllTexts,
    things: List<T>,
    idOf: (T) -> String,
    onLeave: () -> Unit,
    row: @Composable (thing: T, pictures: ClipPictures, place: Modifier, onOpen: () -> Unit) -> Unit,
    one: @Composable (id: String, changes: LibraryChanges, onClose: () -> Unit) -> Unit,
) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    var lastId by rememberSaveable { mutableStateOf<String?>(null) }
    val changes = rememberLibraryChanges()
    val id = lastId
    val onOpen = { chosen: String ->
        lastId = chosen
        isOpen = true
    }

    if (isOpen && id != null) {
        BackHandler { isOpen = false }
        one(id, changes) { isOpen = false }
        return
    }
    TvScreen(stringResource(texts.title)) {
        val onNew = { onOpen(UUID.randomUUID().toString()) }
        if (changes.failed) BodyText(stringResource(R.string.library_save_failed))
        if (things.isEmpty()) {
            BodyText(stringResource(texts.about), ReadingWidth)
            HintText(stringResource(texts.hint), ReadingWidth)
            Choices(texts.new to onNew, R.string.close to onLeave)
        } else {
            val pictures = rememberClipPictures(clips)
            val last = things.find { idOf(it) == id } ?: things.first()
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                TvList(things, idOf, Modifier.weight(1f), last) { thing, place ->
                    row(thing, pictures, place) { onOpen(idOf(thing)) }
                }
                Column(Modifier.width(PanelWidth), Arrangement.spacedBy(22.dp)) {
                    HintText(stringResource(texts.hint))
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        WideTvButton(stringResource(texts.new), onClick = onNew)
                        WideTvButton(stringResource(R.string.close), onClick = onLeave)
                    }
                }
            }
        }
    }
}

/** What the screen says around the list. */
class AllTexts(
    @param:StringRes val title: Int,
    /** What such a thing is, for who has none yet. */
    @param:StringRes val about: Int,
    @param:StringRes val hint: Int,
    @param:StringRes val new: Int,
)
