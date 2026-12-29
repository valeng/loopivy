package io.github.valeng.loopivy.core

import java.util.Calendar
import kotlinx.serialization.Serializable

private const val MINUTES_IN_HOUR = 60

public const val MINUTES_IN_DAY: Int = 24 * MINUTES_IN_HOUR

public const val DAYS_IN_WEEK: Int = 7

public const val MONTHS_IN_YEAR: Int = 12

/** When a clip or a playlist is the wallpaper instead of the one that the user chose for all other times. */
@Serializable
public data class Schedule(
    val id: String,
    /** The clips and playlists that play, in the order that the user chose. */
    val wallpaperIds: List<String> = emptyList(),
    /** After midnight, on the clock of the TV. */
    val startMinute: Int = 0,
    /** The first minute after it. Not later than the start means on the next day. */
    val endMinute: Int = 0,
    /** From 1 for Monday to 7 for Sunday. None means every day. */
    val days: Set<Int> = emptySet(),
    /** From 1 for January to 12. None means all year. Months fit any season, also south of the equator. */
    val months: Set<Int> = emptySet(),
    val occasion: Occasion = Occasion.ANY,
    /** The package names of the apps for [Occasion.APP]. With none, it is never on. */
    val apps: Set<String> = emptySet(),
) {
    val isWholeDay: Boolean get() = startMinute == endMinute
}

public fun Schedule.isOn(now: Moment): Boolean = isOnDuring(now.launcher) && isOnAt(now.time)

private fun Schedule.isOnDuring(launcher: Launcher): Boolean = when (occasion) {
    Occasion.ANY -> true
    Occasion.IDLE -> launcher.isIdle
    Occasion.PLAYING -> launcher.isPlaying
    Occasion.APP -> launcher.focusedApp in apps
}

/** After midnight, the day and the month are still those in which it began: Friday night ends on Saturday. */
private fun Schedule.isOnAt(now: Calendar): Boolean {
    val minute = now.get(Calendar.HOUR_OF_DAY) * MINUTES_IN_HOUR + now.get(Calendar.MINUTE)
    fun sinceStart(minute: Int) = (minute - startMinute + MINUTES_IN_DAY) % MINUTES_IN_DAY
    if (sinceStart(minute) > sinceStart(endMinute - 1)) return false

    val began = now.clone() as Calendar
    if (minute < startMinute) began.add(Calendar.DATE, -1)
    // Java counts the days from 1 for Sunday, and the months from 0.
    val day = (began.get(Calendar.DAY_OF_WEEK) - Calendar.MONDAY + DAYS_IN_WEEK) % DAYS_IN_WEEK + 1
    return (days.isEmpty() || day in days) && (months.isEmpty() || began.get(Calendar.MONTH) + 1 in months)
}

/** Puts the clip or the playlist in at the end, or takes it out. */
public fun Schedule.toggle(wallpaperId: String): Schedule = copy(wallpaperIds = wallpaperIds.toggle(wallpaperId))

/**
 * The first and the last of all that are next to each other, out of 1 to [count]. After the last number comes the first
 * again, so the months 12, 1 and 2 are from 12 to 2.
 */
public fun runsOf(numbers: Set<Int>, count: Int): List<Pair<Int, Int>> {
    if (numbers.size == count) return listOf(1 to count)
    fun after(number: Int) = number % count + 1
    val ends = numbers.filter { after(it) !in numbers }
    val starts = numbers - numbers.map(::after).toSet()
    return starts.sorted().map { start -> start to generateSequence(start, ::after).first { it in ends } }
}

public fun <T> Set<T>.toggle(one: T): Set<T> = if (one in this) this - one else this + one

/**
 * Changes the schedule with the id of [schedule], or adds that one, changed. A new one goes first, because it is most
 * likely an exception to the others. In one step, so quick changes after each other all count. Clips and playlists that
 * are gone by now are left out.
 */
public fun LibraryStore.edit(schedule: Schedule, change: Schedule.() -> Schedule): Unit = update {
    val all = if (schedule.id in schedules.map(Schedule::id)) schedules else listOf(schedule) + schedules
    val here = clips.map(Clip::id) + playlists.map(Playlist::id)
    copy(
        schedules = all.map { old ->
            if (old.id != schedule.id) return@map old
            old.change().run { copy(wallpaperIds = wallpaperIds.filter { it in here }) }
        },
    )
}

/** It then decides before the others when more than one fits. */
public fun LibraryStore.putFirst(scheduleId: String): Unit =
    update { copy(schedules = schedules.sortedByDescending { it.id == scheduleId }) }

/** What it played stays. */
public fun LibraryStore.deleteSchedule(scheduleId: String): Unit =
    update { copy(schedules = schedules.filter { it.id != scheduleId }) }
