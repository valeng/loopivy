package io.github.valeng.loopivy.companion

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import io.github.valeng.loopivy.core.ClipDraft
import io.github.valeng.loopivy.core.ClipSource
import io.github.valeng.loopivy.core.DriveFolder
import io.github.valeng.loopivy.core.DriveVideo
import io.github.valeng.loopivy.core.Playlist
import io.github.valeng.loopivy.core.Schedule
import io.github.valeng.loopivy.core.Storage
import io.github.valeng.loopivy.phonelink.SealKey
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

/** An open phone page, and what a phone does with it. */
internal abstract class PhonePageFixture {
    protected val website = FakeWebsite()
    protected val resources = ApplicationProvider.getApplicationContext<Application>().resources
    protected val states = CopyOnWriteArrayList<PhonePageState>()
    protected val library = FakeLibrary()
    protected val memory = FakeMemory()
    protected val youTube = FakeYouTube()
    protected val computers = FakeComputers()
    protected val app = FakeApp()
    protected val page = pageFor(states::add)

    protected fun pageFor(onChange: (PhonePageState) -> Unit): PhonePage {
        val here = InetAddress.getLoopbackAddress()
        return PhonePage(resources, here, library, memory, youTube, computers, app, website::open, onChange)
    }

    @After
    fun tearDown() {
        page.close()
        website.close()
    }

    class Answer(val status: Int, val text: String, private val connection: HttpURLConnection) {
        fun header(name: String): String = connection.getHeaderField(name).orEmpty()
    }

    protected fun request(
        method: String,
        path: String,
        session: String = "",
        headers: Map<String, String> = emptyMap(),
        body: ByteArray? = null,
    ): Answer {
        val connection = URL(page.url + path).openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.setRequestProperty("X-Loopivy-Session", session)
        headers.forEach(connection::setRequestProperty)
        if (body != null) {
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(body.size)
            connection.outputStream.use { it.write(body) }
        }
        val status = connection.responseCode
        val stream = if (status < 400) connection.inputStream else connection.errorStream
        return Answer(status, stream?.use { String(it.readBytes()) }.orEmpty(), connection)
    }

    protected fun claim(code: String) =
        request("POST", "session", headers = mapOf("X-Loopivy-Code" to code), body = ByteArray(0))

    protected fun connect(): String = claim(page.state.code!!).text

    /** One change to a list on the TV. */
    protected fun order(path: String, session: String, text: String): Int =
        request("POST", path, session = session, body = text.toByteArray()).status

    /** Nothing that is not from our page or our phone gets through. */
    protected fun assertRefused(path: String, wrong: List<String>) {
        val session = connect()
        for (text in wrong + listOf("nonsense", "{}", """{"id":"a-1"}""", """{"id":"a-1","do":"other"}""")) {
            assertEquals(text, 400, order(path, session, text))
        }
        assertEquals("another phone", 403, order(path, "wrong", """{"id":"a-1","do":"delete"}"""))
        assertEquals(403, request("GET", "${path}s", session = "wrong").status)
    }

    protected fun transferSeenBy(session: String) = JSONObject(request("GET", "transfer", session = session).text)

    protected fun httpHead(vararg lines: String): ByteArray =
        (lines.toList() + listOf("", "")).joinToString("\r\n").toByteArray()

    protected fun waitFor(condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!condition()) {
            assertTrue("Still ${page.state} after 5 seconds", System.nanoTime() < deadline)
            Thread.sleep(5)
        }
    }

    class FakeLibrary : ClipTarget {
        @Volatile var received: ByteArray? = null

        @Volatile var receivedName: String? = null

        @Volatile var refuse: IOException? = null

        override var clips: List<TvClip> = emptyList()

        override var bestVideo = ""

        override var facts = ""

        override var roomBytes = Long.MAX_VALUE

        override var storage = Storage(clipsBytes = 0, freeBytes = 0, totalBytes = 0)

        override val playlists = FakePlaylists()

        override val schedules = FakeSchedules()

        val files = mutableMapOf<String, File>()

        val pictures = mutableMapOf<String, ByteArray>()

        @Volatile var trimmed: Trim? = null

        /** Runs between the two halves of a cut. */
        @Volatile var duringTrim: () -> Unit = {}

        @Volatile var change: String? = null

        override fun add(source: ClipSource, onProgress: (Long) -> Unit): String? {
            refuse?.let { throw it }
            val file = ByteArray(source.sizeBytes.toInt())
            var count = 0
            while (count < file.size) {
                val next = source.stream.read(file, count, minOf(8_192, file.size - count))
                if (next == -1) throw IOException("Cut off")
                count += next
                onProgress(count.toLong())
            }
            assertEquals("the stream ends with the clip", -1, source.stream.read())
            receivedName = source.name
            received = file
            return change
        }

        override fun add(name: String, draft: (makeRoom: (Long) -> Unit) -> ClipDraft) {
            refuse?.let { throw it }
            val ready = draft { if (it > roomBytes) throw IOException("No room for $it") }
            val file = File.createTempFile("draft", null)
            FileOutputStream(file).use(ready.writer::write)
            receivedName = name
            received = file.readBytes()
        }

        override fun fileOf(clipId: String): File? = files[clipId]

        override fun pictureOf(clipId: String): ByteArray? = pictures[clipId]

        override fun trimPointsOf(clipId: String): TrimPoints {
            refuse?.let { throw it }
            return TrimPoints(6_000_000, listOf(0, 2_000_000), canBeExact = true)
        }

        override fun trim(trim: Trim, onProgress: (Int) -> Unit) {
            refuse?.let { throw it }
            onProgress(50)
            duringTrim()
            onProgress(100)
            trimmed = trim
        }

        override fun explain(problem: IOException): String =
            (problem as? LinkException)?.problem?.name ?: (problem as? ComputerException)?.problem?.name
                ?: problem.javaClass.simpleName
    }

    class FakePlaylists : TvPlaylists {
        override var all: List<Playlist> = emptyList()

        override var playingIds: Set<String> = emptySet()

        override var chosenId: String? = null

        override val newName = "Playlist 1"

        var refuse: IOException? = null

        override fun edit(playlist: Playlist, change: Playlist.() -> Playlist) {
            refuse?.let { throw it }
            all = all.filter { it.id != playlist.id } + (all.find { it.id == playlist.id } ?: playlist).change()
        }

        override fun play(playlistId: String) {
            chosenId = playlistId
        }

        override fun delete(playlistId: String) {
            all = all.filter { it.id != playlistId }
        }
    }

    class FakeSchedules : TvSchedules {
        override var all: List<Schedule> = emptyList()

        override var onId: String? = null

        override var apps: List<TvApp> = emptyList()

        var refuse: IOException? = null

        override fun whenText(schedule: Schedule) = "${schedule.startMinute} to ${schedule.endMinute}"

        override fun edit(schedule: Schedule, change: Schedule.() -> Schedule) {
            refuse?.let { throw it }
            all = all.filter { it.id != schedule.id } + (all.find { it.id == schedule.id } ?: schedule).change()
        }

        override fun putFirst(scheduleId: String) {
            all = all.sortedByDescending { it.id == scheduleId }
        }

        override fun delete(scheduleId: String) {
            all = all.filter { it.id != scheduleId }
        }
    }

    class FakeApp : StreamingPhone {
        override val id = "io.github.valeng.loopivy.phone"
        override var state = PhoneState.NONE

        /** The key and the address of each phone. */
        val links = CopyOnWriteArrayList<Pair<String, String>>()

        override fun link(key: SealKey, host: String) {
            links += key.letters to host
        }
    }

    class FakeComputers : HomeComputers {
        override var listed: Map<String, String> = emptyMap()

        /** Who turns up when the TV looks for computers. */
        var neighbours: Map<String, String> = emptyMap()

        override fun find() {
            listed += neighbours
        }

        val folders = mutableMapOf<File, DriveFolder>()

        val videos = mutableMapOf<File, ByteArray>()

        @Volatile var problem: ComputerProblem? = null

        @Volatile var beforeOpen: () -> Unit = {}

        @Volatile var onStop: () -> Unit = {}

        /** The computers that were opened. */
        val asked = CopyOnWriteArrayList<String>()

        /** As "address user password". */
        val signIns = CopyOnWriteArrayList<String>()

        override fun signIn(computer: String, user: String, password: String) {
            signIns += "$computer $user $password"
        }

        override fun look(computer: String, folder: File): ComputerFolder {
            asked += computer
            problem?.let { throw ComputerException(it) }
            val closest = if (folder in folders) folder else File("")
            return ComputerFolder(closest, folders[closest] ?: DriveFolder(emptyList(), emptyList()))
        }

        override fun open(computer: String, video: File): InputStream {
            beforeOpen()
            return videos.getValue(video).inputStream()
        }

        /** The computers and the paths there. */
        val played = CopyOnWriteArrayList<String>()

        @Volatile var refuse: IOException? = null

        override fun play(computer: String, video: DriveVideo) {
            refuse?.let { throw it }
            played += "$computer/${video.file}"
        }

        override fun stop(computer: String) = onStop()
    }

    class FakeYouTube : YouTube {
        @Volatile override var need: YouTubeNeed? = null

        @Volatile var offers = 0

        @Volatile var asked: String? = null

        @Volatile var closed = false

        /** What a look at the video gives. */
        @Volatile var look: () -> FoundVideo = { throw YouTubeException(YouTubeProblem.BROKEN) }

        @Volatile var fetch: () -> InputStream = { throw YouTubeException(YouTubeProblem.BROKEN) }

        @Volatile var fetched: VideoVersion? = null

        @Volatile var excerpt: Excerpt? = null

        /** What is asked for on the way to an excerpt, in bytes. */
        @Volatile var steps: List<Long> = emptyList()

        val sheets = mutableMapOf<Int, ByteArray>()

        override fun agree() {
            need = null
        }

        override fun offerPart() {
            offers++
        }

        override fun video(address: String) = object : YouTubeVideo {
            override fun lookUp(): FoundVideo {
                asked = address
                return look()
            }

            override fun open(version: VideoVersion): InputStream {
                fetched = version
                return fetch()
            }

            override fun excerpt(version: VideoVersion, excerpt: Excerpt, onFetch: (Long) -> Unit): ClipDraft {
                fetched = version
                this@FakeYouTube.excerpt = excerpt
                steps.forEach(onFetch)
                val video = fetch().use { it.readBytes() }
                return ClipDraft(video.size.toLong()) { it.write(video) }
            }

            override fun sheet(number: Int): ByteArray =
                sheets[number] ?: throw YouTubeException(YouTubeProblem.NO_CONNECTION)

            override fun close() {
                closed = true
            }
        }
    }
}
