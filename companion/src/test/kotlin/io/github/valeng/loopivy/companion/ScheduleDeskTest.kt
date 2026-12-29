package io.github.valeng.loopivy.companion

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.core.Occasion
import io.github.valeng.loopivy.core.Schedule
import io.github.valeng.loopivy.core.on
import io.github.valeng.loopivy.core.toggle
import io.github.valeng.loopivy.core.toggleApp
import java.io.IOException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
internal class ScheduleDeskTest : PhonePageFixture() {
    private val weekend =
        Schedule("a-1", listOf("sea"), startMinute = 1110, endMinute = 65, days = setOf(6, 7), months = setOf(12, 1))
    private val schedules get() = library.schedules

    @Test
    fun `the phone sees the schedules, in the words of the TV, and which one is on`() {
        schedules.all = listOf(weekend.toggle("all").toggleApp("tv.films"), Schedule("b-2", occasion = Occasion.IDLE))
        schedules.onId = "a-1"

        val expected = """{"schedules":[
            {"id":"a-1","wallpapers":["sea","all"],"start":1110,"end":65,"days":[6,7],"months":[12,1],
            "occasion":"APP","apps":["tv.films"],"when":"1110 to 65","on":true},
            {"id":"b-2","wallpapers":[],"start":0,"end":0,"days":[],"months":[],"occasion":"IDLE","apps":[],
            "when":"0 to 0","on":false}]}"""
        val answer = request("GET", "schedules", session = connect())
        assertEquals(JSONObject(expected).toString(), JSONObject(answer.text).toString())
    }

    @Test
    fun `a new schedule is saved with its first change, whatever that is`() {
        val session = connect()
        assertEquals(200, order(session, """{"id":"c-3","new":true,"do":"start","minute":1111}"""))
        assertEquals("a quick second tap", 200, order(session, """{"id":"c-3","new":true,"do":"day","day":5}"""))
        assertEquals(listOf(Schedule("c-3", startMinute = 1111, days = setOf(5))), schedules.all)
    }

    @Test
    fun `the phone changes what plays and when`() {
        schedules.all = listOf(weekend)
        val session = connect()
        for (change in listOf(
            """"do":"wallpaper","wallpaper":"alps"""", """"do":"wallpaper","wallpaper":"all"""",
            """"do":"wallpaper","wallpaper":"sea"""", """"do":"start","minute":0""", """"do":"end","minute":1439""",
            """"do":"day","day":7""", """"do":"day","day":1""",
            """"do":"month","month":1""", """"do":"month","month":11""",
        )) {
            assertEquals(change, 200, order(session, """{"id":"a-1",$change}"""))
        }
        assertEquals(listOf(Schedule("a-1", listOf("alps", "all"), 0, 1439, setOf(6, 1), setOf(12, 11))), schedules.all)
    }

    @Test
    fun `the phone changes what has to happen on the TV`() {
        schedules.all = listOf(weekend)
        val session = connect()
        fun after(change: String): Schedule {
            assertEquals(change, 200, order(session, """{"id":"a-1",$change}"""))
            return schedules.all.single()
        }

        assertEquals(weekend.on(Occasion.IDLE), after(""""do":"occasion","occasion":"IDLE""""))
        assertEquals(weekend.toggleApp("tv.films_2"), after(""""do":"app","app":"tv.films_2""""))
        assertEquals(weekend.on(Occasion.PLAYING), after(""""do":"occasion","occasion":"PLAYING""""))
        assertEquals(weekend, after(""""do":"occasion","occasion":"ANY""""))
    }

    @Test
    fun `the phone gets the names of the apps on the TV`() {
        schedules.apps = listOf(TvApp("tv.films", "Films \"HD\""), TvApp("tv.games", "Games"))
        val expected = """{"apps":[{"id":"tv.films","name":"Films \"HD\""},{"id":"tv.games","name":"Games"}]}"""
        val answer = request("GET", "apps", session = connect())
        assertEquals(JSONObject(expected).toString(), JSONObject(answer.text).toString())
        assertEquals("not for a stranger", 403, request("GET", "apps", session = "x").status)
    }

    @Test
    fun `the phone puts a schedule first and deletes it`() {
        val other = Schedule("b-2")
        schedules.all = listOf(other, weekend)
        val session = connect()

        assertEquals(200, order(session, """{"id":"a-1","do":"first"}"""))
        assertEquals(listOf(weekend, other), schedules.all)

        assertEquals(200, order(session, """{"id":"a-1","do":"delete"}"""))
        assertEquals(listOf(other), schedules.all)
    }

    @Test
    fun `a schedule that was deleted on the TV does not come back`() {
        val session = connect()
        val late = listOf(""""do":"start","minute":5""", """"do":"wallpaper","wallpaper":"sea"""", """"do":"first"""")
        for (change in late) {
            assertEquals(change, 404, order(session, """{"id":"a-1",$change}"""))
        }
        assertEquals(emptyList<Schedule>(), schedules.all)
    }

    @Test
    fun `what does not come from our page changes nothing`() {
        schedules.all = listOf(weekend)
        val wrong = listOf(
            """{"id":"a-1","do":"start"}""", """{"id":"a-1","do":"start","minute":-1}""",
            """{"id":"a-1","do":"end","minute":1440}""",
            """{"id":"a-1","do":"day","day":0}""", """{"id":"a-1","do":"day","day":8}""",
            """{"id":"a-1","do":"month","month":0}""", """{"id":"a-1","do":"month","month":13}""",
            """{"id":"a-1","do":"wallpaper","wallpaper":"../x"}""",
            """{"id":"a-1","do":"occasion","occasion":"LATER"}""", """{"id":"a-1","do":"occasion"}""",
            """{"id":"a-1","do":"occasion","occasion":"APP"}""",
            """{"id":"a-1","do":"app","app":""}""", """{"id":"a-1","do":"app","app":"tv films"}""",
            """{"id":"../x","new":true,"do":"start","minute":5}""",
        )
        assertRefused("schedule", wrong)
        assertEquals(listOf(weekend), schedules.all)
    }

    @Test
    fun `the phone hears when the TV cannot save a change`() {
        schedules.refuse = IOException("full")
        assertEquals(507, order(connect(), """{"id":"c-3","new":true,"do":"start","minute":5}"""))
    }

    private fun order(session: String, text: String) = order("schedule", session, text)
}
