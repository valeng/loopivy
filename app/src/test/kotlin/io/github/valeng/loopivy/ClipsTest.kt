package io.github.valeng.loopivy

import android.content.pm.PackageInfo
import android.graphics.Color
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.companion.LinkException
import io.github.valeng.loopivy.companion.LinkProblem
import io.github.valeng.loopivy.companion.NotAVideoException
import io.github.valeng.loopivy.companion.Trim
import io.github.valeng.loopivy.companion.TvClip
import io.github.valeng.loopivy.core.ClipDraft
import io.github.valeng.loopivy.core.ClipSource
import io.github.valeng.loopivy.core.LibraryStore
import io.github.valeng.loopivy.core.NotEnoughSpaceException
import io.github.valeng.loopivy.core.Occasion.APP
import io.github.valeng.loopivy.core.Occasion.IDLE
import io.github.valeng.loopivy.core.Playlist
import io.github.valeng.loopivy.core.Schedule
import io.github.valeng.loopivy.core.WrongSizeException
import io.github.valeng.loopivy.core.edit
import io.github.valeng.loopivy.core.play
import io.github.valeng.loopivy.media.ClipCannotPlayException
import io.github.valeng.loopivy.media.ClipCutException
import io.github.valeng.loopivy.media.ClipProblem
import io.github.valeng.loopivy.media.Cut
import io.github.valeng.loopivy.media.RemakeException
import io.github.valeng.loopivy.media.Shrink
import io.github.valeng.loopivy.media.describe
import io.github.valeng.loopivy.provider.CLIPS_PATH
import io.github.valeng.loopivy.provider.PROJECTIVY_PACKAGE
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowBuild
import org.robolectric.shadows.util.DataSource

@RunWith(AndroidJUnit4::class)
class ClipsTest {
    private val app = ApplicationProvider.getApplicationContext<LoopivyApp>()
    private var changes = 0
    private var problem: IOException? = null
    private var version: Shrink? = null
    private var withoutDolby: String? = null
    private var repairs: (File) -> Boolean = { false }
    private val now = Calendar.getInstance()
    private val clips = Clips(
        app,
        LibraryStore.open(File(app.filesDir, "library")),
        verify = { problem?.let { throw it } },
        withoutDolby = { file -> withoutDolby.also { if (it != null) file.appendText("!") } },
        repair = { repairs(it) },
        findPlayable = { listOfNotNull(version) },
        now = { now },
        onChange = { changes++ },
    )

    @Test
    fun `every change shows on the screen and is announced`() {
        add("Sea")
        add("Forest")
        assertEquals(listOf("Sea", "Forest"), clips.library.clips.map { it.name })
        assertEquals("Sea", clips.next()!!.name)
        val (sea, forest) = clips.library.clips.map { it.id }
        val onPhone =
            listOf(TvClip(sea, "Sea", 3, isWallpaper = true, isChosen = true), TvClip(forest, "Forest", 3))
        assertEquals(onPhone, clips.clips)

        clips.choose(clips.library.clips.last())
        assertEquals("Forest", clips.next()!!.name)

        clips.delete(clips.library.clips.takeLast(1))
        assertEquals(listOf("Sea"), clips.library.clips.map { it.name })
        assertEquals("another clip takes over", "Sea", clips.next()!!.name)
        assertEquals(4, changes)
    }

    @Test
    fun `a playlist gives Projectivy one clip after the other, and goes on after a restart`() {
        listOf("Sea", "Forest", "Alps").forEach(::add)
        val (sea, forest, alps) = clips.library.clips.map { it.id }
        val evening = Playlist("evening", "Evening", listOf(alps, sea, forest))
        clips.change { edit(evening) { this } }
        assertEquals("not chosen yet", listOf("Sea", "Sea"), List(2) { clips.next()!!.name })

        clips.change { play(evening.id) }
        assertEquals(listOf("Alps", "Sea"), List(2) { clips.next()!!.name })
        assertEquals("all are the wallpaper", listOf(true, true, true), clips.clips.map { it.isWallpaper })

        val restarted = Clips(app, LibraryStore.open(File(app.filesDir, "library")), onChange = {})
        assertEquals(listOf("Forest", "Alps", "Sea"), List(3) { restarted.next()!!.name })
    }

    @Test
    fun `a schedule decides at its time, and the choice of the user at all others`() {
        listOf("Sea", "Forest").forEach(::add)
        val (sea, forest) = clips.library.clips.map { it.id }
        clips.change { edit(Schedule("evening", listOf(forest), startMinute = 18 * 60)) { this } }

        now.set(Calendar.HOUR_OF_DAY, 17)
        assertEquals("Sea", clips.next()!!.name)
        assertEquals(listOf(sea), clips.clips.filter(TvClip::isWallpaper).map(TvClip::id))

        now.set(Calendar.HOUR_OF_DAY, 18)
        assertEquals("Forest", clips.next()!!.name)
        assertEquals(listOf(forest), clips.clips.filter(TvClip::isWallpaper).map(TvClip::id))
        assertEquals("the choice stays", listOf(sea), clips.clips.filter(TvClip::isChosen).map(TvClip::id))
    }

    @Test
    fun `several clips in a schedule take turns, and go on where they were the next evening`() {
        listOf("Sea", "Forest", "Alps", "City").forEach(::add)
        val (sea, forest, alps, city) = clips.library.clips.map { it.id }
        clips.change {
            edit(Playlist("both", "Both", listOf(alps, sea))) { this }
            play("both")
            edit(Schedule("evening", listOf(city, "both", forest), startMinute = 18 * 60)) { this }
        }
        fun namesAt(hour: Int, count: Int): List<String> {
            now.set(Calendar.HOUR_OF_DAY, hour)
            return List(count) { clips.next()!!.name }
        }

        assertEquals(listOf("City", "Alps"), namesAt(hour = 20, count = 2))
        assertEquals("the choice of the user", listOf("Alps", "Sea", "Alps"), namesAt(hour = 12, count = 3))
        assertEquals(listOf("Sea", "Forest", "City"), namesAt(hour = 20, count = 3))
        assertEquals("all are the wallpaper", 4, clips.clips.count(TvClip::isWallpaper))
    }

    @Test
    fun `the phone sees the playlist of a schedule that is on, and the one that plays otherwise`() {
        add("Sea")
        val sea = clips.library.clips.single().id
        clips.change {
            for (id in listOf("day", "night")) edit(Playlist(id, id, listOf(sea))) { this }
            play("day")
            edit(Schedule("evening", listOf("night", sea), startMinute = 18 * 60)) { this }
        }
        val onPhone = clips.playlists

        now.set(Calendar.HOUR_OF_DAY, 17)
        assertEquals(setOf("day") to "day", onPhone.playingIds to onPhone.chosenId)
        now.set(Calendar.HOUR_OF_DAY, 18)
        assertEquals(setOf("night") to "day", onPhone.playingIds to onPhone.chosenId)
    }

    @Test
    fun `the phone changes the same schedules as the TV, and sees which one is on`() {
        add("Sea")
        val sea = clips.library.clips.single().id
        val onPhone = clips.schedules
        now.set(Calendar.HOUR_OF_DAY, 18)
        val before = changes

        onPhone.edit(Schedule("winter")) { copy(wallpaperIds = listOf(sea), months = setOf(12, 1, 2)) }
        onPhone.edit(Schedule("evening")) { copy(wallpaperIds = listOf(sea), startMinute = 18 * 60) }
        assertEquals(clips.library.schedules, onPhone.all)
        assertEquals("a new one goes first", listOf("evening", "winter"), onPhone.all.map(Schedule::id))
        assertEquals("evening", onPhone.onId)
        assertEquals("Dec–Feb", onPhone.whenText(onPhone.all.last()))

        onPhone.putFirst("winter")
        assertEquals(listOf("winter", "evening"), clips.library.schedules.map(Schedule::id))
        onPhone.delete("winter")
        assertEquals(listOf("evening"), clips.library.schedules.map(Schedule::id))
        assertEquals("each one is announced", before + 4, changes)
    }

    @Test
    fun `an event brings the clip of its schedule, and the end of it brings the wallpaper of the user back`() {
        listOf("Sea", "Forest", "Alps").forEach(::add)
        val (_, forest, alps) = clips.library.clips.map { it.id }
        clips.change { edit(Schedule("films", listOf(forest), occasion = APP, apps = setOf("tv.films"))) { this } }
        clips.change { edit(Schedule("idle", listOf(alps), occasion = IDLE)) { this } }
        assertEquals("Sea", clips.next()!!.name)

        assertEquals("Forest", clips.clipAfter { copy(focusedApp = "tv.films") }!!.name)
        assertEquals("the timer stays with it", "Forest", clips.next()!!.name)
        assertEquals("films", clips.schedules.onId)
        assertEquals("Alps", clips.clipAfter { copy(isIdle = true) }!!.name)
        assertEquals("Forest", clips.clipAfter { copy(isIdle = false) }!!.name)
        assertEquals("Sea", clips.clipAfter { copy(focusedApp = null) }!!.name)
        assertNull(clips.schedules.onId)
    }

    @Test
    fun `an event without a schedule of its own leaves the wallpaper alone, and the playlist where it is`() {
        listOf("Sea", "Forest", "Alps").forEach(::add)
        val (sea, forest, alps) = clips.library.clips.map { it.id }
        clips.change {
            edit(Playlist("all", "All", listOf(sea, forest))) { this }
            play("all")
            edit(Schedule("films", listOf(alps), occasion = APP, apps = setOf("tv.films", "tv.series"))) { this }
        }
        assertEquals("Sea", clips.next()!!.name)

        assertNull(clips.clipAfter { copy(isIdle = true) })
        assertNull(clips.clipAfter { copy(focusedApp = "tv.music") })
        assertNull("nothing new", clips.clipAfter { this })
        assertEquals("Forest", clips.next()!!.name)

        assertEquals("Alps", clips.clipAfter { copy(focusedApp = "tv.films") }!!.name)
        assertNull("an app of the same schedule", clips.clipAfter { copy(focusedApp = "tv.series") })
    }

    /** Coming out of idle as its home opens, Projectivy only tells that, and does not ask as it does otherwise. */
    @Test
    fun `an event brings a clip when Projectivy has not asked since the last change`() {
        listOf("Sea", "Forest").forEach(::add)
        assertEquals("Sea", clips.next()!!.name)
        assertNull(clips.clipAfter { copy(isIdle = true) })

        clips.choose(clips.library.clips.last())
        assertEquals("Forest", clips.clipAfter { copy(isIdle = false) }!!.name)
        assertNull("only once", clips.clipAfter { copy(isIdle = true) })
    }

    @Test
    fun `an event brings a clip after a restart, because an update takes away what Projectivy may read`() {
        add("Sea")
        clips.next()
        val restarted = Clips(app, LibraryStore.open(File(app.filesDir, "library")), onChange = {})
        assertEquals("Sea", restarted.clipAfter { copy(isIdle = false) }!!.name)
        assertNull(restarted.clipAfter { copy(focusedApp = "tv.films") })
    }

    @Test
    fun `a playlist goes on where it was after a schedule has played another one`() {
        listOf("Sea", "Forest", "Alps").forEach(::add)
        val all = clips.library.clips.map { it.id }
        val day = Playlist("day", "Day", all)
        val evening = Playlist("evening", "Evening", all.reversed())
        for (playlist in listOf(day, evening)) clips.change { edit(playlist) { this } }
        clips.change { play(day.id) }
        clips.change { edit(Schedule("s", listOf(evening.id), startMinute = 18 * 60)) { this } }

        fun namesAt(hour: Int): List<String> {
            now.set(Calendar.HOUR_OF_DAY, hour)
            return List(2) { clips.next()!!.name }
        }
        assertEquals(listOf("Sea", "Forest"), namesAt(12))
        assertEquals(listOf("Alps", "Forest"), namesAt(20))
        assertEquals(listOf("Alps", "Sea"), namesAt(12))
        assertEquals(listOf("Sea", "Alps"), namesAt(20))
    }

    @Test
    fun `a clip that is deleted while its playlist plays never comes back`() {
        listOf("Sea", "Forest", "Alps").forEach(::add)
        val evening = Playlist("evening", "Evening", clips.library.clips.map { it.id })
        clips.change { edit(evening) { this } }
        clips.change { play(evening.id) }
        assertEquals("Sea", clips.next()!!.name)

        clips.delete(clips.library.clips.take(2))
        assertEquals(listOf("Alps", "Alps"), List(2) { clips.next()!!.name })

        clips.delete(clips.library.clips)
        assertNull(clips.next())
    }

    @Test
    fun `a report of a problem names the versions and the TV, and nothing of the user`() {
        ShadowBuild.setManufacturer("Acme")
        ShadowBuild.setModel("Box 4K")
        ShadowBuild.setDevice("boxy")
        ShadowBuild.setVersionRelease("14")
        ShadowBuild.setSupportedAbis(arrayOf("armeabi-v7a", "armeabi"))
        add("Sea")
        val loopivy = app.packageManager.getPackageInfo(app.packageName, 0).versionName
        val api = Build.VERSION.SDK_INT
        fun facts(projectivy: String) = """
            Loopivy $loopivy
            Projectivy $projectivy
            TV: Acme Box 4K (boxy)
            Android 14 (API $api), armeabi-v7a
            Plays: ?
        """.trimIndent()
        assertEquals(facts(projectivy = "not installed"), clips.facts)

        val projectivy = PackageInfo().apply { packageName = PROJECTIVY_PACKAGE; versionName = "4.74" }
        shadowOf(app.packageManager).installPackage(projectivy)
        assertEquals(facts(projectivy = "4.74"), clips.facts)
    }

    @Test
    fun `the phone gets a small JPEG of a clip, or nothing`() {
        add("Sea")
        val sea = clips.library.clips.single()
        assertNull("Android cannot read it", clips.pictureOf(sea.id))
        assertNull(clips.pictureOf("gone"))

        addPicture(DataSource.toDataSource(clips.fileOf(sea)!!.path), Color.GREEN)
        val picture = clips.pictureOf(sea.id)!!
        assertEquals("the start of a JPEG", listOf(0xFF, 0xD8), picture.take(2).map { it.toInt() and 0xFF })
    }

    @Test
    fun `a clip that plays without its Dolby Vision is added, and the user hears it`() {
        assertNull(clips.add(source("Sea")) {})
        withoutDolby = "HLG"

        assertEquals(string(R.string.phone_without_dolby, "HLG"), clips.add(source("Sunset")) {})

        val (sea, sunset) = clips.library.clips
        assertEquals(listOf(3L, 4L), listOf(sea, sunset).map { clips.fileOf(it)!!.length() })
        problem = ClipCannotPlayException(ClipProblem.Codec("HEVC"))
        assertThrows("checked afterwards", ClipCannotPlayException::class.java) { add("Dunes") }
    }

    @Test
    fun `a clip that this TV cannot play is not added or announced`() {
        problem = ClipCannotPlayException(ClipProblem.Hdr("HLG"))

        assertThrows(ClipCannotPlayException::class.java) { add("Sunset") }
        assertTrue(clips.library.clips.isEmpty())
        assertEquals(0, changes)
    }

    @Test
    fun `a refused video waits when Loopivy can make a version that plays`() {
        problem = ClipCannotPlayException(ClipProblem.FrameRate(3840, 2160, 120))
        version = Shrink(1920, 1080, FixedCut(byteArrayOf(7)))
        val refusal = assertThrows(RescueException::class.java) { add("Sea") }
        val text = "The frame rate of this clip, 120, is too high for this TV at 3840 × 2160. " +
            "Loopivy can make a version that plays: choose “Make it play here” on the TV."
        assertEquals(text, clips.explain(refusal))
        assertThrows(RescueException::class.java) { add("Forest") }
        assertEquals(listOf("Sea", "Forest"), clips.rescues.waiting.map { it.video.name })
        assertEquals("nothing to announce", 0, changes)

        problem = null
        val sea = clips.rescues.waiting.first()
        assertEquals("Sea", clips.rescue(sea, version!!) {}.name)
        assertEquals(1L, clips.library.clips.single().sizeBytes)
        assertFalse(sea.video.file.exists())
        assertEquals(listOf("Forest"), clips.rescues.waiting.map { it.video.name })

        clips.rescues.run { drop(waiting) }
        assertEquals(emptyList<Rescue>(), clips.rescues.waiting)
        assertEquals(0, File(app.filesDir, "library/incoming").list()!!.size)
    }

    @Test
    fun `a clip that comes ready to be written is checked, and added when it plays`() {
        val sea = ClipDraft(3) { it.write(byteArrayOf(1, 2, 3)) }
        clips.add("Sea") { makeRoom -> sea.also { makeRoom(3) } }
        assertEquals("Sea", clips.library.clips.single().name)

        val tooLarge = Long.MAX_VALUE / 2
        assertThrows(NotEnoughSpaceException::class.java) {
            clips.add("Film") { makeRoom -> sea.also { makeRoom(tooLarge) } }
        }

        problem = ClipCannotPlayException(ClipProblem.NoVideo)
        assertThrows(ClipCannotPlayException::class.java) { clips.add("Rain") { sea } }
        assertEquals(1, clips.library.clips.size)
    }

    @Test
    fun `a version that does not work out leaves the video waiting`() {
        problem = ClipCannotPlayException(ClipProblem.Codec("AV1"))
        version = Shrink(1920, 1080, FixedCut(byteArrayOf(7)))
        assertThrows(RescueException::class.java) { add("Sea") }
        // The TV does not play the result either.
        assertThrows(ClipCannotPlayException::class.java) { clips.rescue(clips.rescues.waiting.single(), version!!) {} }
        assertTrue(clips.rescues.waiting.single().video.file.exists())
        assertEquals(emptyList<TvClip>(), clips.clips)
    }

    @Test
    fun `a clip that is already here is repaired in its place`() {
        listOf("Sea", "Forest").forEach(::add)
        val before = clips.library
        val forest = clips.fileOf(before.clips.last())
        changes = 0

        clips.repair()
        assertEquals("nothing to repair, nothing to announce", 0, changes)

        repairs = { it == forest }
        clips.repair()

        assertEquals(1, changes)
        assertEquals(before, clips.library)
    }

    @Test
    fun `a part of a clip becomes a clip of its own, and the whole one stays`() {
        val video = File(javaClass.classLoader!!.getResource("h264-turned.mp4")!!.toURI())
        clips.add(ClipSource("Wave", video.length(), video.inputStream())) {}
        val whole = clips.library.clips.single()
        assertEquals(listOf(0L, 2_000_000L, 4_000_000L), clips.trimPointsOf(whole.id).startsMicros)

        val progress = mutableListOf<Int>()
        clips.trim(Trim(whole.id, "Part", 2_000_000, 4_000_000), progress::add)

        val part = clips.library.clips.last()
        assertEquals("Part", part.name)
        assertEquals(2_000_000L, clips.trimPointsOf(part.id).durationMicros)
        assertEquals(part.sizeBytes, clips.fileOf(part)!!.length())
        assertEquals("Wave", clips.next()!!.name)
        assertEquals(video.length(), clips.fileOf(whole)!!.length())
        assertEquals(100, progress.last())
        assertEquals(2, changes)
    }

    @Test
    fun `a TV that cannot make an exact start says so, and the library stays as it was`() {
        val video = File(javaClass.classLoader!!.getResource("h264-turned.mp4")!!.toURI())
        clips.add(ClipSource("Wave", video.length(), video.inputStream())) {}
        val before = clips.library
        val part = Trim(before.clips.single().id, "Part", 3_000_000, 4_000_000, isExact = true)

        // The JVM has no video chip.
        val problem = assertThrows(RemakeException::class.java) { clips.trim(part) {} }

        val text = app.getString(io.github.valeng.loopivy.media.R.string.clip_cannot_cut_exactly, problem.code)
        assertEquals(text, clips.explain(problem))
        assertTrue(text, problem.code in text)
        assertEquals(before, clips.library)

        clips.trim(part.copy(startMicros = 2_000_000)) {}
        assertEquals("a copy will do", 2, clips.library.clips.size)
    }

    @Test
    fun `a part that cannot be made leaves the library as it was`() {
        add("Sea")
        val sea = clips.library.clips.single()
        val cannotCut = app.getString(io.github.valeng.loopivy.media.R.string.clip_cannot_cut)

        for (clip in listOf(sea.id, "gone")) {
            val points = assertThrows(IOException::class.java) { clips.trimPointsOf(clip) }
            assertEquals(cannotCut, clips.explain(points))
            assertThrows(ClipCutException::class.java) { clips.trim(Trim(clip, "Part", 0, 1)) {} }
        }
        assertNull(clips.fileOf("../library.json"))
        assertEquals(listOf(sea), clips.library.clips)
        assertEquals(1, changes)
    }

    @Test
    fun `each problem says what to do`() {
        val hdr = ClipProblem.Hdr("HLG").describe(app.resources)
        val noVideo = ClipProblem.NoVideo.describe(app.resources)

        assertEquals(hdr, clips.explain(ClipCannotPlayException(ClipProblem.Hdr("HLG"))))
        assertEquals(noVideo, clips.explain(NotAVideoException()))
        assertEquals(string(R.string.transfer_cut_off), clips.explain(WrongSizeException(2, 1)))
        LinkProblem.entries.forEach {
            assertEquals(app.getString(it.text), clips.explain(LinkException(it)))
        }
        val space = clips.explain(NotEnoughSpaceException(200_000_000, 50_000_000))
        assertTrue(space, "200 MB" in space && "50 MB" in space)
    }

    @Test
    fun `Projectivy gets the chosen clip from the place it may read, and hears about a change`() {
        LibraryStore.open(File(app.filesDir, "library")).import(source("Sea"), {}, {})

        val playing = app.nextClip()!!
        assertEquals("Sea", playing.name)
        assertEquals(File(app.filesDir, CLIPS_PATH), playing.file!!.parentFile)
        assertTrue(playing.file!!.exists())

        app.clips.delete(app.clips.library.clips)
        assertNull(app.nextClip())
        assertEquals(1, shadowOf(app).broadcastIntents.size)
    }

    @Test
    fun `an unreadable library keeps Projectivy's wallpaper`() {
        File(app.filesDir, "library/library.json").writeText("nonsense")
        assertNull(app.nextClip())
    }

    private fun add(name: String) = clips.add(source(name)) {}

    private fun source(name: String) = ClipSource(name, 3, byteArrayOf(1, 2, 3).inputStream())
}

private class FixedCut(private val content: ByteArray) : Cut {
    override val sizeBytes = content.size.toLong()

    override fun writeTo(output: FileOutputStream, onProgress: (Long) -> Unit) = output.write(content)
}
