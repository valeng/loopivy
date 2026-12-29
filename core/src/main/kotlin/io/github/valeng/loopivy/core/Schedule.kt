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
    /** A clip or a playlist, which may be gone by now. */
    val wallpaperId: String? = null,
    /** After midnight, on the clock of the TV. */
    val startMinute: Int = 0,
    /** The first minute after it. Not later than the start means on the next day. */
    val endMinute: Int = 0,
    /** From 1 for Monday to 7 for Sunday. None means every day. */
    val days: Set<Int> = emptySet(),
    /** From 1 for January to 12. None means all year. Months fit any season, also south of the equator. */
    val months: Set<Int> = emptySet(),
) {
    val isWholeDay: Boolean get() = startMinute == endMinute
}

/** After midnight, the day and the month are still those in which it began: Friday night ends on Saturday. */
public fun Schedule.isOn(now: Calendar): Boolean {
    val minute = now.get(Calendar.HOUR_OF_DAY) * MINUTES_IN_HOUR + now.get(Calendar.MINUTE)
    fun sinceStart(minute: Int) = (minute - startMinute + MINUTES_IN_DAY) % MINUTES_IN_DAY
    if (sinceStart(minute) > sinceStart(endMinute - 1)) return false

    val began = now.clone() as Calendar
    if (minute < startMinute) began.add(Calendar.DATE, -1)
    // Java counts the days from 1 for Sunday, and the months from 0.
    val day = (began.get(Calendar.DAY_OF_WEEK) - Calendar.MONDAY + DAYS_IN_WEEK) % DAYS_IN_WEEK + 1
    return (days.isEmpty() || day in days) && (months.isEmpty() || began.get(Calendar.MONTH) + 1 in months)
}

/** What a schedule can play: a clip, or a playlist that has some. */
public class Playable(
    public val id: String,
    /** What the user sees. */
    public val name: String,
    /** Its picture stands for all of them. */
    public val firstClip: Clip,
)

public val Library.playables: List<Playable>
    get() = playlists.mapNotNull { playlist ->
        clips.find { it.id == playlist.clipIds.firstOrNull() }?.let { Playable(playlist.id, playlist.name, it) }
    } + clips.map { Playable(it.id, it.name, it) }

/** The schedule that decides now, or null when the choice of the user does. One with nothing to play is left out. */
public fun Library.scheduleAt(now: Calendar): Schedule? =
    schedules.find { it.wallpaperId in playables.map(Playable::id) && it.isOn(now) }

/** The same library, with what plays at that time as if the user had chosen it. */
public fun Library.at(now: Calendar): Library {
    val id = scheduleAt(now)?.wallpaperId ?: return this
    val isPlaylist = id in playlists.map(Playlist::id)
    return if (isPlaylist) copy(chosenPlaylistId = id) else copy(chosenClipId = id, chosenPlaylistId = null)
}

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

public fun Set<Int>.toggle(number: Int): Set<Int> = if (number in this) this - number else this + number

/**
 * Changes the schedule with the id of [schedule], or adds that one, changed. A new one goes first, because it is most
 * likely an exception to the others. In one step, so quick changes after each other all count.
 */
public fun LibraryStore.edit(schedule: Schedule, change: Schedule.() -> Schedule): Unit = update {
    val all = if (schedule.id in schedules.map(Schedule::id)) schedules else listOf(schedule) + schedules
    copy(schedules = all.map { if (it.id == schedule.id) it.change() else it })
}

/** It then decides before the others when more than one fits. */
public fun LibraryStore.putFirst(scheduleId: String): Unit =
    update { copy(schedules = schedules.sortedByDescending { it.id == scheduleId }) }

/** What it played stays. */
public fun LibraryStore.deleteSchedule(scheduleId: String): Unit =
    update { copy(schedules = schedules.filter { it.id != scheduleId }) }
