package io.github.valeng.loopivy.core

import java.util.GregorianCalendar
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ScheduleTest {
    private val always = Schedule("s", listOf("sea"))

    @Test
    fun `without times, days and months it is always on`() {
        for (hour in 0..23) assertTrue("$hour", always.isOn(at("2026-12-29", hour)))
    }

    @Test
    fun `it is on from the first minute until just before the last`() {
        val evening = always.copy(startMinute = 18 * 60, endMinute = 22 * 60 + 30)
        val times = listOf(17 to 59, 18 to 0, 22 to 29, 22 to 30, 0 to 0)
        val isOn = times.map { (hour, minute) -> evening.isOn(at("2026-12-29", hour, minute)) }
        assertEquals(listOf(false, true, true, false, false), isOn)
    }

    @Test
    fun `it is on only on its weekdays`() {
        val datesFromMonday = 21..27
        for (day in 1..7) {
            val on = datesFromMonday.filter { always.copy(days = setOf(day)).isOn(at("2026-12-$it")) }
            assertEquals("Monday is 1 and Sunday is 7", listOf(20 + day), on)
        }
    }

    @Test
    fun `it is on only in its months`() {
        for (month in 1..12) {
            val on = (1..12).filter { always.copy(months = setOf(month)).isOn(at("2026-%02d-15".format(it))) }
            assertEquals(listOf(month), on)
        }
    }

    @Test
    fun `after midnight it still counts as the day on which it began`() {
        val fridayNight = always.copy(startMinute = 22 * 60, endMinute = 6 * 60, days = setOf(5))
        assertFalse("the night from Thursday", fridayNight.isOn(at("2026-12-25", 2)))
        assertFalse(fridayNight.isOn(at("2026-12-25", 21, 59)))
        assertTrue(fridayNight.isOn(at("2026-12-25", 22)))
        assertTrue("already Saturday", fridayNight.isOn(at("2026-12-26", 5, 59)))
        assertFalse(fridayNight.isOn(at("2026-12-26", 6)))
        assertFalse(fridayNight.isOn(at("2026-12-26", 22)))
    }

    @Test
    fun `after midnight it still counts as the month in which it began`() {
        val decemberNights = always.copy(startMinute = 22 * 60, endMinute = 6 * 60, months = setOf(12))
        assertFalse("the last night of November", decemberNights.isOn(at("2026-12-01", 2)))
        assertTrue("the last night of December", decemberNights.isOn(at("2027-01-01", 2)))
        assertFalse(decemberNights.isOn(at("2027-01-02", 2)))
    }

    @Test
    fun `until the time at which it begins is a whole day from then on`() {
        val friday = always.copy(startMinute = 18 * 60, endMinute = 18 * 60, days = setOf(5))
        assertTrue(friday.isWholeDay)
        assertFalse("until midnight", friday.copy(endMinute = 0).isWholeDay)
        assertFalse(friday.isOn(at("2026-12-25", 17, 59)))
        assertTrue(friday.isOn(at("2026-12-25", 18)))
        assertTrue(friday.isOn(at("2026-12-26", 17, 59)))
        assertFalse(friday.isOn(at("2026-12-26", 18)))
    }

    @Test
    fun `asking does not change the time that was given`() {
        val now = at("2026-12-26", 2)
        val before = now.time.timeInMillis
        always.copy(startMinute = 22 * 60, endMinute = 6 * 60).isOn(now)
        assertEquals(before, now.time.timeInMillis)
    }

    @Test
    fun `a schedule for an occasion is on only while the TV says so`() {
        val occasions = listOf(
            always.copy(occasion = Occasion.IDLE),
            always.copy(occasion = Occasion.PLAYING),
            always.copy(occasion = Occasion.APP, apps = setOf("tv.films", "tv.series")),
        )
        fun onDuring(launcher: Launcher) = occasions.map { it.isOn(at("2026-12-29").copy(launcher = launcher)) }

        assertEquals(listOf(false, false, false), onDuring(Launcher()))
        assertEquals(listOf(true, false, false), onDuring(Launcher(isIdle = true)))
        assertEquals(listOf(false, true, false), onDuring(Launcher(isPlaying = true)))
        assertEquals(listOf(false, false, true), onDuring(Launcher(focusedApp = "tv.films")))
        assertEquals(listOf(false, false, true), onDuring(Launcher(focusedApp = "tv.series")))
        assertEquals(listOf(false, false, false), onDuring(Launcher(focusedApp = "tv.music")))
        assertTrue("any occasion", always.isOn(at("2026-12-29").copy(launcher = Launcher(true, true, "tv.films"))))
    }

    @Test
    fun `a schedule for an occasion keeps to its times too`() {
        val idleEvening = always.copy(startMinute = 18 * 60, occasion = Occasion.IDLE)
        val idle = Launcher(isIdle = true)
        assertFalse(idleEvening.isOn(at("2026-12-29", 17, 59).copy(launcher = idle)))
        assertTrue(idleEvening.isOn(at("2026-12-29", 18).copy(launcher = idle)))
        assertFalse(idleEvening.isOn(at("2026-12-29", 18)))
    }

    @Test
    fun `an occasion decides like a time, by its place in the list`() {
        val idle = always.copy(id = "idle", wallpaperIds = listOf("alps"), occasion = Occasion.IDLE)
        val evening = always.copy(id = "evening", wallpaperIds = listOf("forest"), startMinute = 18 * 60)
        val now = at("2026-12-29", 20)
        val idleNow = now.copy(launcher = Launcher(isIdle = true))

        assertEquals(setOf("alps"), library(idle, evening).at(idleNow).wallpaperIds)
        assertEquals(setOf("forest"), library(idle, evening).at(now).wallpaperIds)
        assertEquals(setOf("forest"), library(evening, idle).at(idleNow).wallpaperIds)
    }

    @Test
    fun `an app that is pressed goes in, or out again, and without any the occasion is over too`() {
        val films = always.toggleApp("tv.films")
        assertEquals(always.copy(occasion = Occasion.APP, apps = setOf("tv.films")), films)
        assertEquals(setOf("tv.films", "tv.series"), films.toggleApp("tv.series").apps)
        assertEquals(films, films.toggleApp("tv.series").toggleApp("tv.series"))
        assertEquals(always, films.toggleApp("tv.films"))
        assertEquals("the first app ends another occasion", films, always.on(Occasion.IDLE).toggleApp("tv.films"))
    }

    @Test
    fun `another occasion takes the place of the apps`() {
        assertEquals(always.copy(occasion = Occasion.IDLE), always.toggleApp("tv.films").on(Occasion.IDLE))
    }

    @Test
    fun `the first schedule that fits decides, and otherwise the choice of the user`() {
        val evening = always.copy(id = "evening", wallpaperIds = listOf("forest"), startMinute = 18 * 60)
        val winter = always.copy(id = "winter", wallpaperIds = listOf("all"), months = setOf(12, 1, 2))
        val library = library(evening, winter)

        val now = library.at(at("2026-12-29", 20))
        assertEquals(evening, library.scheduleAt(at("2026-12-29", 20)))
        assertEquals(setOf("forest"), now.wallpaperIds)
        assertNull("no playlist, although one was chosen", now.playingPlaylist)

        assertEquals("all", library.at(at("2026-12-29", 12)).playingPlaylist?.id)
        assertSame(library, library.at(at("2026-06-29", 12)))
        assertNull(library.scheduleAt(at("2026-06-29", 12)))
    }

    @Test
    fun `a schedule with nothing to play leaves its time to the next one`() {
        val nothing = listOf(emptyList(), listOf("gone"), listOf("empty", "gone"))
            .map { always.copy(wallpaperIds = it) }
        val sea = always.copy(id = "sea")
        assertEquals(sea, library(*nothing.toTypedArray(), sea).scheduleAt(at("2026-12-29")))
        assertNull(library(*nothing.toTypedArray()).scheduleAt(at("2026-12-29")))
    }

    @Test
    fun `a schedule plays its clips and playlists in the order that the user chose`() {
        val mixed = always.copy(wallpaperIds = listOf("alps", "empty", "all", "gone"))
        val library = library(mixed)
        assertEquals(listOf("Alps", "All"), library.playablesOf(mixed).map(Playable::name))

        val now = library.at(at("2026-12-29"))
        assertEquals(listOf("alps", "sea", "forest"), now.playingPlaylist?.clipIds)
        assertEquals("one round for each schedule", mixed.id, now.playingPlaylist?.id)
        assertEquals("the playlists stay as they are", library.playlists, now.playlists.dropLast(1))
    }

    @Test
    fun `a clip that is also in a playlist of the schedule plays once, in its first place`() {
        val mixed = always.copy(wallpaperIds = listOf("forest", "all"))
        assertEquals(listOf("forest", "sea"), library(mixed).at(at("2026-12-29")).playingPlaylist?.clipIds)
    }

    @Test
    fun `a random playlist in a schedule is mixed, but keeps its place between the others`() {
        val many = (1..9).map { "c$it" }
        val library = Library(
            clips = (many + "first" + "last").map { Clip(it, it, 1, 0) },
            playlists = listOf(Playlist("random", "Random", many, isRandom = true)),
            schedules = listOf(always.copy(wallpaperIds = listOf("first", "random", "last"))),
        )
        val orders = (1..20).map { library.at(at("2026-12-29"), Random(it)).playingPlaylist!!.clipIds }
        for (order in orders) {
            assertEquals("first" to "last", order.first() to order.last())
            assertEquals(many, order.drop(1).dropLast(1).sorted())
        }
        assertTrue("$orders", orders.distinct().size > 1)
    }

    @Test
    fun `the playlists of a schedule play, and otherwise the one that the user chose`() {
        val evening = always.copy(wallpaperIds = listOf("sea", "other", "more"), startMinute = 18 * 60)
        val library = library(evening)
        assertEquals(setOf("all"), library.playlistIdsAt(at("2026-12-29", 12)))
        assertEquals(setOf("other", "more"), library.playlistIdsAt(at("2026-12-29", 20)))
        assertEquals(emptySet<String>(), library.copy(chosenPlaylistId = null).playlistIdsAt(at("2026-12-29", 12)))
    }

    @Test
    fun `what is chosen for a schedule goes to the end, or out again`() {
        val both = always.toggle("all")
        assertEquals(listOf("sea", "all"), both.wallpaperIds)
        assertEquals(listOf("all"), both.toggle("sea").wallpaperIds)
        assertEquals(listOf("all", "sea"), both.toggle("sea").toggle("sea").wallpaperIds)
    }

    @Test
    fun `playlists and clips can be chosen for a schedule, but no empty playlist`() {
        val playables = library().playables.map { Triple(it.id, it.name, it.firstClip.id) }
        assertEquals(
            listOf(
                Triple("all", "All", "sea"),
                Triple("other", "Other", "alps"),
                Triple("more", "More", "forest"),
                Triple("sea", "Sea", "sea"),
                Triple("forest", "Forest", "forest"),
                Triple("alps", "Alps", "alps"),
            ),
            playables,
        )
    }

    @Test
    fun `days and months next to each other are named together`() {
        assertEquals(emptyList<Pair<Int, Int>>(), runsOf(emptySet(), 7))
        assertEquals(listOf(3 to 3), runsOf(setOf(3), 7))
        assertEquals(listOf(1 to 5), runsOf(setOf(5, 4, 3, 2, 1), 7))
        assertEquals(listOf(2 to 3, 5 to 6), runsOf(setOf(6, 2, 5, 3), 7))
        assertEquals("from December to January", listOf(6 to 6, 12 to 2), runsOf(setOf(1, 2, 6, 12), 12))
        assertEquals("all of them", listOf(1 to 7), runsOf((1..7).toSet(), 7))
    }

    @Test
    fun `what is pressed goes in, or out again`() {
        assertEquals(setOf(1, 3), setOf(1).toggle(3))
        assertEquals(setOf(1), setOf(1, 3).toggle(3))
    }

    private fun library(vararg schedules: Schedule) = Library(
        clips = listOf(Clip("sea", "Sea", 1, 0), Clip("forest", "Forest", 1, 0), Clip("alps", "Alps", 1, 0)),
        chosenClipId = "sea",
        playlists = listOf(
            Playlist("all", "All", listOf("sea", "forest")),
            Playlist("other", "Other", listOf("alps")),
            Playlist("more", "More", listOf("forest")),
            Playlist("empty", "Empty", emptyList()),
        ),
        chosenPlaylistId = "all",
        schedules = schedules.toList(),
    )

    private fun at(date: String, hour: Int = 12, minute: Int = 0): Moment {
        val (year, month, day) = date.split("-").map(String::toInt)
        return Moment(GregorianCalendar(year, month - 1, day, hour, minute))
    }
}
