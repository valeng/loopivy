package io.github.valeng.loopivy.companion

import io.github.valeng.loopivy.core.DAYS_IN_WEEK
import io.github.valeng.loopivy.core.MINUTES_IN_DAY
import io.github.valeng.loopivy.core.MONTHS_IN_YEAR
import io.github.valeng.loopivy.core.Occasion
import io.github.valeng.loopivy.core.Schedule
import io.github.valeng.loopivy.core.on
import io.github.valeng.loopivy.core.toggle
import io.github.valeng.loopivy.core.toggleApp
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** An app that can be opened on the TV. */
data class TvApp(
    /** Its package name. */
    val id: String,
    /** What the user sees. */
    val name: String,
)

/** The schedules on the TV. What changes something throws an IOException when it cannot be saved. */
interface TvSchedules {
    val all: List<Schedule>

    /** The one that decides now. */
    val onId: String?

    /** What a schedule can wait for the remote to be on. Opens every app for its name, so it takes a moment. */
    val apps: List<TvApp>

    /** When it is on, in the words of the TV. */
    fun whenText(schedule: Schedule): String

    /** Changes the schedule with the id of [schedule] as it is now, or adds that one, changed. */
    fun edit(schedule: Schedule, change: Schedule.() -> Schedule)

    /** It then decides before the others when more than one fits. */
    fun putFirst(scheduleId: String)

    /** What it played stays. */
    fun delete(scheduleId: String)
}

/** What a package name consists of. */
private val AppId = Regex("[0-9a-zA-Z_.]{1,255}")

/** The schedules for the phone, which sends one change at a time, as with the playlists. */
internal class ScheduleDesk(private val schedules: TvSchedules) {
    fun list(): HttpResponse {
        val onId = schedules.onId
        val all = schedules.all.map {
            JSONObject().put("id", it.id).put("wallpapers", JSONArray(it.wallpaperIds))
                .put("start", it.startMinute).put("end", it.endMinute)
                .put("days", JSONArray(it.days)).put("months", JSONArray(it.months))
                .put("occasion", it.occasion.name).put("apps", JSONArray(it.apps))
                .put("when", schedules.whenText(it)).put("on", it.id == onId)
        }
        return jsonResponse(JSONObject().put("schedules", JSONArray(all)))
    }

    fun apps(): HttpResponse {
        val all = schedules.apps.map { JSONObject().put("id", it.id).put("name", it.name) }
        return jsonResponse(JSONObject().put("apps", JSONArray(all)))
    }

    /** Answers with an HTTP status. */
    fun order(text: String): Int = orderIn(text) { order ->
        val schedule = scheduleOf(order)
        if (schedule != null) carryOut(order.getString("do"), schedule, order)
        if (schedule != null) OK else NOT_FOUND
    }

    /** Null when it was deleted on the TV. For one that the phone has just made, it says so. */
    private fun scheduleOf(order: JSONObject): Schedule? {
        val id = order.newId("id")
        return schedules.all.find { it.id == id } ?: Schedule(id).takeIf { order.optBoolean("new") }
    }

    private fun carryOut(wanted: String, schedule: Schedule, order: JSONObject) = when (wanted) {
        "first" -> schedules.putFirst(schedule.id)
        "delete" -> schedules.delete(schedule.id)
        else -> schedules.edit(schedule) { changedBy(wanted, order) }
    }

    private fun Schedule.changedBy(wanted: String, order: JSONObject): Schedule = when (wanted) {
        "wallpaper" -> toggle(order.newId("wallpaper"))
        "start" -> copy(startMinute = order.numberIn(0 until MINUTES_IN_DAY, "minute"))
        "end" -> copy(endMinute = order.numberIn(0 until MINUTES_IN_DAY, "minute"))
        "day" -> copy(days = days.toggle(order.numberIn(1..DAYS_IN_WEEK, "day")))
        "month" -> copy(months = months.toggle(order.numberIn(1..MONTHS_IN_YEAR, "month")))
        "occasion" -> on(order.occasion())
        "app" -> toggleApp(order.appId())
        else -> throw JSONException("No order $wanted")
    }

    /** Without apps, a schedule for some of them would never be on. That is why each app comes by itself. */
    private fun JSONObject.occasion(): Occasion = getString("occasion").let { name ->
        Occasion.entries.find { it.name == name && it != Occasion.APP } ?: throw JSONException("No occasion $name")
    }

    private fun JSONObject.appId(): String =
        getString("app").also { if (!AppId.matches(it)) throw JSONException("Not an app") }

    private fun JSONObject.numberIn(range: IntRange, name: String): Int =
        getInt(name).also { if (it !in range) throw JSONException("$name $it") }
}
