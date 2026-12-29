package io.github.valeng.loopivy.companion

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.core.Schedule
import io.github.valeng.loopivy.core.toggle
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
        schedules.all = listOf(weekend.toggle("all"), Schedule("b-2"))
        schedules.onId = "a-1"

        val expected = """{"schedules":[
            {"id":"a-1","wallpapers":["sea","all"],"start":1110,"end":65,"days":[6,7],"months":[12,1],
            "when":"1110 to 65","on":true},
            {"id":"b-2","wallpapers":[],"start":0,"end":0,"days":[],"months":[],"when":"0 to 0","on":false}]}"""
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
