package io.github.valeng.loopivy

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import io.github.valeng.loopivy.core.Playable
import io.github.valeng.loopivy.core.Schedule
import io.github.valeng.loopivy.core.playablesOf
import io.github.valeng.loopivy.core.scheduleAt

private val ScheduleTexts = AllTexts(
    title = R.string.schedules_title,
    about = R.string.schedules_about,
    hint = R.string.schedules_hint,
    new = R.string.schedules_new,
)

@Composable
fun SchedulesScreen(clips: Clips, onLeave: () -> Unit) {
    val library = clips.library
    AllOrOne(
        clips = clips,
        texts = ScheduleTexts,
        things = library.schedules,
        idOf = Schedule::id,
        onLeave = onLeave,
        row = { schedule, pictures, place, onOpen -> ScheduleRow(schedule, clips, pictures, place, onOpen) },
    ) { id, changes, onClose ->
        ScheduleScreen(clips, changes, library.schedules.find { it.id == id } ?: Schedule(id), onClose)
    }
}

@Composable
private fun ScheduleRow(
    schedule: Schedule,
    clips: Clips,
    pictures: ClipPictures,
    modifier: Modifier,
    onClick: () -> Unit,
) = TvRow(modifier, onClick, startSpace = 8.dp) {
    val playables = clips.library.playablesOf(schedule)
    ClipPicture(playables.firstOrNull()?.firstClip?.let(pictures::small), Modifier.size(width = 96.dp, height = 54.dp))
    Column(Modifier.weight(1f)) {
        OneLine(LocalContext.current.whenText(schedule))
        Text(
            text = playables.names() ?: stringResource(R.string.schedule_nothing),
            style = Look.Hint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    if (clips.isOn(schedule)) OnNowSign()
}

/** In the order in which they play. Null when there is nothing to play. */
fun List<Playable>.names(): String? = if (isEmpty()) null else joinToString { it.name }

/** Whether this is the one schedule that decides now. */
fun Clips.isOn(schedule: Schedule): Boolean = available.scheduleAt(moment)?.id == schedule.id

@Composable
fun OnNowSign() = ColorSign(Look.Mint, stringResource(R.string.schedule_on), Look.Mint)
