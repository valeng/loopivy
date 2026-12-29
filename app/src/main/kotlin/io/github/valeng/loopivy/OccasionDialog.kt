package io.github.valeng.loopivy

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import io.github.valeng.loopivy.companion.TvApp
import io.github.valeng.loopivy.core.Occasion
import io.github.valeng.loopivy.core.Schedule
import io.github.valeng.loopivy.core.on
import io.github.valeng.loopivy.core.toggleApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What has to happen on the TV for the schedule. */
@Composable
fun OccasionRow(schedule: Schedule, onClick: () -> Unit) = TvRow(Modifier, onClick) {
    OneLine(
        LocalContext.current.occasionText(schedule) ?: stringResource(R.string.schedule_any_occasion),
        Modifier.weight(1f),
    )
}

/** A row of the dialog: an occasion, or one of the apps. */
private class OccasionChoice(
    val id: String,
    val name: String,
    val isChosen: Boolean,
    val change: Schedule.() -> Schedule,
)

/** The occasions, and below them the apps. Several apps can be chosen, so the dialog stays open. */
@Composable
fun OccasionDialog(schedule: Schedule, onClose: () -> Unit, onEdit: (Schedule.() -> Schedule) -> Unit) {
    val context = LocalContext.current
    val apps by produceState(emptyList<TvApp>()) { value = withContext(Dispatchers.IO) { context.tvApps() } }
    // They stay on top when the others appear, so that the row under the remote does not move away.
    val chosenBefore = remember { schedule.apps.map { TvApp(it, context.nameOfApp(it)) } }
    val choices = context.occasionsFor(schedule) + choicesOf((chosenBefore + apps).distinctBy(TvApp::id), schedule)
    PanelDialog(onClose) {
        Text(stringResource(R.string.schedule_occasion_title), style = Look.Question)
        Row(Modifier.height(ListHeight), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            TvList(choices, OccasionChoice::id, Modifier.weight(1f), choices.first { it.isChosen }) { choice, place ->
                ChoiceRow(choice, place) { onEdit(choice.change) }
            }
            Column(Modifier.width(ChoiceWidth), Arrangement.spacedBy(16.dp)) {
                HintText(stringResource(R.string.schedule_occasion_hint))
                WideTvButton(stringResource(R.string.playlist_done), onClick = onClose)
            }
        }
    }
}

@Composable
private fun ChoiceRow(choice: OccasionChoice, modifier: Modifier, onClick: () -> Unit) =
    TvRow(modifier.semantics { toggleableState = ToggleableState(choice.isChosen) }, onClick) {
        OneLine(choice.name, Modifier.weight(1f))
        MarkBox(if (choice.isChosen) ClipMark.Ticked else null)
    }

private fun Context.occasionsFor(schedule: Schedule): List<OccasionChoice> = listOf(
    Occasion.ANY to R.string.schedule_any_occasion,
    Occasion.IDLE to R.string.schedule_while_idle,
    Occasion.PLAYING to R.string.schedule_while_playing,
).map { (occasion, name) ->
    OccasionChoice(occasion.name, getString(name), schedule.occasion == occasion) { on(occasion) }
}

private fun choicesOf(apps: List<TvApp>, schedule: Schedule): List<OccasionChoice> =
    apps.map { (id, name) -> OccasionChoice(id, name, id in schedule.apps) { toggleApp(id) } }
