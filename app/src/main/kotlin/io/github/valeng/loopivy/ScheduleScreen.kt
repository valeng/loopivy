package io.github.valeng.loopivy

import androidx.annotation.ArrayRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import io.github.valeng.loopivy.core.MINUTES_IN_DAY
import io.github.valeng.loopivy.core.Playable
import io.github.valeng.loopivy.core.Schedule
import io.github.valeng.loopivy.core.deleteSchedule
import io.github.valeng.loopivy.core.edit
import io.github.valeng.loopivy.core.playables
import io.github.valeng.loopivy.core.playablesOf
import io.github.valeng.loopivy.core.putFirst
import io.github.valeng.loopivy.core.toggle

/** Between two times in the list. The phone can choose any minute. */
private const val STEP_MINUTES = 30

private const val DAYS_IN_ROW = 7
private const val MONTHS_IN_ROW = 6
private val ListHeight = 320.dp
private val ChoiceWidth = 200.dp

/** What is open in front of the screen. */
private enum class Open { WALLPAPER, START, END, DELETE }

/** One schedule: what plays, and when. */
@Composable
fun ScheduleScreen(clips: Clips, changes: LibraryChanges, schedule: Schedule, onLeave: () -> Unit) =
    TvScreen(stringResource(R.string.schedule_title)) {
        var open by remember { mutableStateOf<Open?>(null) }
        val pictures = rememberClipPictures(clips)
        val onEdit = { change: Schedule.() -> Schedule -> changes.save { clips.change { edit(schedule, change) } } }

        if (changes.failed) BodyText(stringResource(R.string.library_save_failed))
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            Column(
                // Room for the white line around what the remote is on.
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 4.dp),
                Arrangement.spacedBy(14.dp),
            ) {
                WallpaperRow(clips.library.playablesOf(schedule), pictures) { open = Open.WALLPAPER }
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    TimeRow(R.string.schedule_from, schedule.startMinute, Modifier.weight(1f)) { open = Open.START }
                    TimeRow(R.string.schedule_until, schedule.endMinute, Modifier.weight(1f)) { open = Open.END }
                }
                DaysAndMonths(schedule, onEdit)
            }
            SchedulePanel(clips, changes, schedule, onDelete = { open = Open.DELETE }, onLeave)
        }

        val close = { open = null }
        when (open) {
            null -> {}
            Open.WALLPAPER -> WallpaperDialog(clips, schedule, pictures, close) { onEdit { toggle(it) } }
            Open.START -> TimeDialog(R.string.schedule_from, schedule.startMinute, close) {
                onEdit { copy(startMinute = it) }
            }
            Open.END -> TimeDialog(R.string.schedule_until, schedule.endMinute, close) {
                onEdit { copy(endMinute = it) }
            }
            Open.DELETE -> ConfirmDialog(questionAboutSchedule()) { confirmed ->
                close()
                if (confirmed) {
                    changes.save { clips.change { deleteSchedule(schedule.id) } }
                    onLeave()
                }
            }
        }
    }

/** What plays, or a question for it. */
@Composable
private fun WallpaperRow(playables: List<Playable>, pictures: ClipPictures, onClick: () -> Unit) =
    TvRow(Modifier.focusRequester(rememberFirstFocus()), onClick, startSpace = 8.dp) {
        val first = playables.firstOrNull()?.firstClip
        ClipPicture(first?.let(pictures::small), Modifier.size(width = 96.dp, height = 54.dp))
        OneLine(playables.names() ?: stringResource(R.string.schedule_choose), Modifier.weight(1f))
    }

@Composable
private fun TimeRow(@StringRes label: Int, minute: Int, modifier: Modifier, onClick: () -> Unit) =
    TvRow(modifier, onClick) {
        HintText(stringResource(label), Modifier.weight(1f))
        Text(LocalContext.current.clockTime(minute), style = Look.Item)
    }

@Composable
private fun DaysAndMonths(schedule: Schedule, onEdit: (Schedule.() -> Schedule) -> Unit) {
    val context = LocalContext.current
    val days = context.daysText(schedule.days) ?: stringResource(R.string.schedule_every_day)
    Chips(stringResource(R.string.schedule_days, days), R.array.weekdays, DAYS_IN_ROW, schedule.days) {
        onEdit { copy(days = this.days.toggle(it)) }
    }
    val months = context.monthsText(schedule.months) ?: stringResource(R.string.schedule_all_year)
    Chips(stringResource(R.string.schedule_months, months), R.array.months, MONTHS_IN_ROW, schedule.months) {
        onEdit { copy(months = this.months.toggle(it)) }
    }
}

/** Numbered from 1. */
@Composable
private fun Chips(label: String, @ArrayRes names: Int, inRow: Int, chosen: Set<Int>, onToggle: (Int) -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HintText(label)
        stringArrayResource(names).withIndex().chunked(inRow).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((index, name) in row) {
                    TvChip(name, index + 1 in chosen, Modifier.weight(1f)) { onToggle(index + 1) }
                }
            }
        }
    }

@Composable
private fun SchedulePanel(
    clips: Clips,
    changes: LibraryChanges,
    schedule: Schedule,
    onDelete: () -> Unit,
    onLeave: () -> Unit,
) = Column(Modifier.width(PanelWidth), Arrangement.spacedBy(16.dp)) {
    val doneButton = remember { FocusRequester() }
    val place = clips.library.schedules.indexOfFirst { it.id == schedule.id }
    if (clips.isOn(schedule)) OnNowSign()
    Text(LocalContext.current.whenText(schedule), style = Look.Item)
    HintText(stringResource(R.string.schedule_hint))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (place > 0) {
            WideTvButton(stringResource(R.string.schedule_put_first)) {
                // This button goes away.
                doneButton.requestFocus()
                changes.save { clips.change { putFirst(schedule.id) } }
            }
        }
        if (place >= 0) WideTvButton(stringResource(R.string.schedule_delete), onClick = onDelete)
        WideTvButton(stringResource(R.string.playlist_done), Modifier.focusRequester(doneButton), onClick = onLeave)
    }
}

/** Every playlist with clips, and every clip. The number is its turn. */
@Composable
private fun WallpaperDialog(
    clips: Clips,
    schedule: Schedule,
    pictures: ClipPictures,
    onClose: () -> Unit,
    onToggle: (id: String) -> Unit,
) {
    val playables = clips.library.playables
    val chosen = clips.library.playablesOf(schedule).map(Playable::id)
    PanelDialog(onClose) {
        Text(stringResource(R.string.schedule_choose), style = Look.Question)
        Row(Modifier.height(ListHeight), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            val first = playables.find { it.id == chosen.firstOrNull() } ?: playables.firstOrNull()
            TvList(playables, Playable::id, Modifier.weight(1f), first) { playable, place ->
                val index = chosen.indexOf(playable.id)
                val mark = if (index < 0) null else ClipMark.Place(index + 1)
                RowToMark(playable.name, pictures.small(playable.firstClip), mark, place) { onToggle(playable.id) }
            }
            Column(Modifier.width(ChoiceWidth), Arrangement.spacedBy(16.dp)) {
                HintText(stringResource(R.string.schedule_choose_hint))
                WideTvButton(stringResource(R.string.playlist_done), onClick = onClose)
            }
        }
    }
}

@Composable
private fun TimeDialog(@StringRes title: Int, chosen: Int, onClose: () -> Unit, onChoose: (minute: Int) -> Unit) {
    val context = LocalContext.current
    val times = remember(chosen) { (0 until MINUTES_IN_DAY step STEP_MINUTES).plus(chosen).distinct().sorted() }
    PanelDialog(onClose) {
        Text(stringResource(title), style = Look.Question)
        TvList(times, Int::toString, Modifier.height(ListHeight), chosen) { minute, place ->
            val onClick = {
                onChoose(minute)
                onClose()
            }
            TvRow(place, onClick) { Text(context.clockTime(minute), style = Look.Item) }
        }
    }
}

@Composable
private fun questionAboutSchedule() = Question(
    text = stringResource(R.string.schedule_delete_question),
    detail = stringResource(R.string.schedule_delete_detail),
    keep = stringResource(R.string.delete_keep),
    confirm = stringResource(R.string.library_delete),
)
