package io.github.valeng.loopivy

import android.content.Context
import android.text.format.DateFormat
import androidx.annotation.ArrayRes
import io.github.valeng.loopivy.core.DAYS_IN_WEEK
import io.github.valeng.loopivy.core.MONTHS_IN_YEAR
import io.github.valeng.loopivy.core.Occasion
import io.github.valeng.loopivy.core.Schedule
import io.github.valeng.loopivy.core.runsOf
import java.util.Date
import java.util.TimeZone

private const val MILLIS_IN_MINUTE = 60_000L

/** Such as "While idle · 18:00–23:00 · Fri–Sat · Dec–Feb". What does not limit the schedule is left out. */
fun Context.whenText(schedule: Schedule): String {
    val time = schedule.run {
        if (isWholeDay) null else getString(R.string.schedule_range, clockTime(startMinute), clockTime(endMinute))
    }
    val limits = listOfNotNull(occasionText(schedule), time, daysText(schedule.days), monthsText(schedule.months))
    return if (limits.isEmpty()) getString(R.string.schedule_always) else limits.joinToString(" · ")
}

/** Null when that is on any occasion. */
fun Context.occasionText(schedule: Schedule): String? = when (schedule.occasion) {
    Occasion.ANY -> null
    Occasion.IDLE -> getString(R.string.schedule_while_idle)
    Occasion.PLAYING -> getString(R.string.schedule_while_playing)
    Occasion.APP -> getString(R.string.schedule_on_app, schedule.apps.joinToString(transform = ::nameOfApp))
}

/** Null when that is every day. */
private fun Context.daysText(days: Set<Int>): String? = namesOf(days, DAYS_IN_WEEK, R.array.weekdays)

/** Null when that is all year. */
private fun Context.monthsText(months: Set<Int>): String? = namesOf(months, MONTHS_IN_YEAR, R.array.months)

private fun Context.namesOf(numbers: Set<Int>, count: Int, @ArrayRes allNames: Int): String? {
    if (numbers.isEmpty() || numbers.size == count) return null
    val names = resources.getStringArray(allNames)
    return runsOf(numbers, count).joinToString { (first, last) ->
        if (first == last) names[first - 1] else getString(R.string.schedule_range, names[first - 1], names[last - 1])
    }
}

/** With 12 or 24 hours, as the TV has it. In UTC, because there no time is left out when the clocks change. */
fun Context.clockTime(minute: Int): String = DateFormat.getTimeFormat(this).run {
    timeZone = TimeZone.getTimeZone("UTC")
    format(Date(minute * MILLIS_IN_MINUTE))
}
