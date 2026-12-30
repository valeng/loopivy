package io.github.valeng.loopivy

import android.content.Context
import io.github.valeng.loopivy.companion.TvApp
import io.github.valeng.loopivy.companion.TvSchedules
import io.github.valeng.loopivy.core.Schedule
import io.github.valeng.loopivy.core.deleteSchedule
import io.github.valeng.loopivy.core.edit
import io.github.valeng.loopivy.core.putFirst
import io.github.valeng.loopivy.core.scheduleAt

/** The same schedules as on the TV, for the phone page. */
class PhoneSchedules(private val clips: Clips, private val context: Context) : TvSchedules {
    override val all: List<Schedule> get() = clips.library.schedules

    override val onId: String? get() = clips.available.scheduleAt(clips.moment)?.id

    override val apps: List<TvApp> get() = context.tvApps()

    override fun whenText(schedule: Schedule): String = context.whenText(schedule)

    override fun edit(schedule: Schedule, change: Schedule.() -> Schedule) = clips.change { edit(schedule, change) }

    override fun putFirst(scheduleId: String) = clips.change { putFirst(scheduleId) }

    override fun delete(scheduleId: String) = clips.change { deleteSchedule(scheduleId) }
}
