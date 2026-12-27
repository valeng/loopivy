package io.github.valeng.loopivy

import io.github.valeng.loopivy.companion.YouTubeException
import io.github.valeng.loopivy.companion.YouTubeProblem
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private const val VIDEO = "https://www.youtube.com/watch?v=aqz-KE-bpKQ"
private const val OTHER_VIDEO = "https://www.youtube.com/watch?v=eRsGyueVLvQ"
private const val ELF = "ELF, and much more than the name of another file"

/** With a small script in the place of Python. */
class YtDlpTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val programs by lazy { folder.newFolder("programs") }
    private val home by lazy { File(folder.root, "home") }
    private val asked by lazy { File(folder.root, "asked.txt") }

    /** The links that the program got while it ran, and how often one was started. */
    private val links by lazy { File(folder.root, "links.txt") }
    private val starts by lazy { File(folder.root, "starts.txt") }
    private val ready = ReadyYtDlp()

    @Before
    fun setUp() {
        zip("libpython.zip.so", "usr/lib/libz.so.1.3" to ELF, "usr/lib/libz.so" to "libz.so.1.3")
        zip("libytdlp.zip.so", "yt_dlp/__main__.py" to "print()")
        answers("""={"title":"Sea"}""")
    }

    @After
    fun tearDown() = ready.close()

    @Test
    fun `a look at a video gives what yt-dlp knows about it`() {
        val about = ytDlp().lookUp(VIDEO)

        assertEquals("""{"title":"Sea"}""", about.readText().trim())
        assertEquals(listOf(VIDEO), links.readLines())
        assertTrue("it ends without a guess", asked.readText().contains("--abort-on-error"))
    }

    @Test
    fun `one program looks for all videos, and only needs to warm up once`() {
        ytDlp().prepare()
        ytDlp().prepare()
        ytDlp().lookUp(VIDEO)
        ytDlp().lookUp(OTHER_VIDEO)

        assertEquals(1, starts.readLines().size)
        assertEquals(listOf(VIDEO, OTHER_VIDEO), links.readLines())
        assertTrue("on a free film", asked.readText().trim().endsWith(" -- $FREE_FILM"))
    }

    @Test
    fun `a video that is done with leaves the program to the next`() {
        ytDlp().run {
            lookUp(VIDEO)
            close()
        }
        ytDlp().lookUp(OTHER_VIDEO)

        assertEquals(1, starts.readLines().size)
    }

    @Test(timeout = 20_000)
    fun `other words of the program are no answer, however many`() {
        val words = "yes WARNING | head -n 100000 >&2"
        python("""read -r link; $words; echo 'More'; echo; echo '={"title":"Sea"}'; read -r link""")

        assertEquals("""{"title":"Sea"}""", ytDlp().lookUp(VIDEO).readText())
    }

    @Test
    fun `a program that ended while it waited is replaced`() {
        python("[ $(wc -l < '$starts') = 1 ] && exit; read -r link; echo '={}'; read -r link")
        ytDlp().prepare()

        assertEquals("{}", ytDlp().lookUp(VIDEO).readText())
        assertEquals(2, starts.readLines().size)
    }

    @Test
    fun `a program that never answers is not started for ever`() {
        python("exit")

        val problem = assertThrows(YouTubeException::class.java) { ytDlp().lookUp(VIDEO) }

        assertEquals(YouTubeProblem.BROKEN, problem.problem)
        assertTrue(starts.readLines().size <= 3)
    }

    @Test(timeout = 20_000)
    fun `the program ends with the phone page, and none comes after it`() {
        python("echo $$ > '$links'; exec sleep 60")
        ytDlp().prepare()
        while (!links.exists() || links.length() == 0L) Thread.sleep(10)
        val process = File("/proc", links.readText().trim())
        assertTrue(process.exists())

        ready.close()
        while (process.exists()) Thread.sleep(10)
        ytDlp().prepare()

        assertEquals(1, starts.readLines().size)
    }

    @Test
    fun `no way round a limit of YouTube is tried`() {
        ytDlp().lookUp(VIDEO)

        assertTrue(asked.readText().contains("--xff never"))
        assertTrue(asked.readText().contains("youtube:player_client=default,-web_embedded,-ios_producer"))
    }

    @Test
    fun `the slow step is kept for the next videos, but not for ever`() {
        val kept = File(home, "cache/challenge-solver").apply { mkdirs() }
        for (age in 1..5L) {
            File(kept, "player-$age.json").apply { createNewFile() }.setLastModified(1_000_000 - age * 10_000)
        }

        ytDlp().lookUp(VIDEO)

        assertTrue(asked.readText().contains("_ENABLE_PREPROCESSED_PLAYER_CACHE = True"))
        assertEquals(setOf("player-1.json", "player-2.json", "player-3.json"), kept.list()?.toSet())
    }

    @Test
    fun `the programs are unpacked once, with their links`() {
        ytDlp().lookUp(VIDEO)
        val library = home.walk().single { it.name == "libz.so" }
        assertEquals("libz.so.1.3", Files.readSymbolicLink(library.toPath()).toString())
        assertEquals(ELF, library.readText())
        assertTrue(home.walk().any { it.path.endsWith("site-packages/yt_dlp/__main__.py") })

        val mark = File(library.parentFile, "mark").apply { createNewFile() }
        ready.close()
        ReadyYtDlp().use { ytDlp(ready = it).lookUp(VIDEO) }
        assertTrue(mark.exists())
    }

    @Test
    fun `newer programs replace the older ones`() {
        for (version in listOf("1", "2")) ReadyYtDlp().use { ytDlp(version, it).lookUp(VIDEO) }

        assertEquals(1, home.walk().count { it.name == "libz.so" })
    }

    @Test
    fun `half unpacked programs are unpacked again`() {
        File(home, "programs-1.part/usr/lib").mkdirs()
        File(home, "programs-1.part/usr/lib/libz.so").writeText("half")

        ytDlp().lookUp(VIDEO)

        assertEquals(ELF, home.walk().single { it.name == "libz.so" }.readText())
    }

    @Test
    fun `a download uses what is known already, and comes as it arrives`() {
        val about = ytDlp().lookUp(VIDEO)
        python("echo '[download] 12%' >&2; printf video")

        val video = ytDlp().download(about, "136").use { it.readBytes() }

        assertEquals("video", video.decodeToString())
        assertTrue(asked.readText().contains("--load-info-json $about --format 136 --output -"))
        assertTrue(asked.readText().contains("yt_dlp.main() --ignore-config"))
        assertFalse(asked.readText().contains("youtube.com"))
    }

    @Test
    fun `a download that breaks off does not look like a whole video`() {
        val about = ytDlp().lookUp(VIDEO)
        python("printf vid; echo 'ERROR: unable to download video data: HTTP Error 403: Forbidden' >&2; exit 1")

        val download = ytDlp().download(about, "136")

        val problem = assertThrows(YouTubeException::class.java) { assertNull(download.readBytes()) }
        assertEquals(YouTubeProblem.BROKEN, problem.problem)
    }

    @Test
    fun `each refusal has its reason`() {
        for ((words, expected) in listOf(
            "[youtube] x: Private video. Sign in if you've been granted access" to YouTubeProblem.LIMITED,
            "[youtube] x: Sign in to confirm your age. This video may be" to YouTubeProblem.LIMITED,
            "[youtube] x: Join this channel to get access to members-only content" to YouTubeProblem.LIMITED,
            "[youtube] x: The uploader has not made this video available in your country" to YouTubeProblem.LIMITED,
            "[youtube] x: Sign in to confirm you’re not a bot. Use --cookies" to YouTubeProblem.BROKEN,
            "[youtube] x: Unable to download API page: [Errno 7] No address associated with hostname " +
                "(caused by TransportError(1))" to YouTubeProblem.NO_CONNECTION,
            "[youtube] x: Unable to download webpage: The read operation timed out" to YouTubeProblem.NO_CONNECTION,
            "[youtube] x: Unable to download API page: HTTP Error 400: Bad Request (caused by <HTTPError 400>)" to
                YouTubeProblem.BROKEN,
            "[youtube] x: This video is unavailable" to YouTubeProblem.GONE,
            "[youtube] x: Video unavailable" to YouTubeProblem.GONE,
            "[youtube] x: Video unavailable. The uploader has not made this video available in your country" to
                YouTubeProblem.LIMITED,
            "[youtube] x: This video has been removed by the uploader" to YouTubeProblem.GONE,
            "[youtube] x: This live event will begin in 3 hours." to YouTubeProblem.NO_FORMAT,
            "[youtube] x: nsig extraction failed" to YouTubeProblem.BROKEN,
        )) {
            answers("!ERROR: $words")
            val problem = ReadyYtDlp().use {
                assertThrows(YouTubeException::class.java) { ytDlp(ready = it).lookUp(VIDEO) }
            }
            assertEquals(words, expected, problem.problem)
        }
    }

    @Test(timeout = 20_000)
    fun `closing it ends a program that runs`() {
        python("exec sleep 60")
        val ytDlp = ytDlp()
        thread {
            while (!asked.exists()) Thread.sleep(10)
            ytDlp.close()
        }

        assertThrows(IOException::class.java) { ytDlp.lookUp(VIDEO) }
        assertThrows(IOException::class.java) { ytDlp.lookUp(VIDEO) }
    }

    @Test(timeout = 20_000)
    fun `after a look that was stopped, another program gets ready for the next`() {
        python("[ $(wc -l < '$starts') = 1 ] && exec sleep 60; read -r link; echo '={}'; read -r link")
        val stopped = ytDlp()
        thread {
            while (!asked.exists()) Thread.sleep(10)
            stopped.close()
        }
        assertThrows(IOException::class.java) { stopped.lookUp(VIDEO) }
        while (starts.readLines().size < 2) Thread.sleep(10)

        ytDlp().lookUp(VIDEO)
        assertEquals(2, starts.readLines().size)
    }

    private fun ytDlp(version: String = "1", ready: ReadyYtDlp = this.ready) =
        YtDlp(programs, home, version, ready) { target, link ->
            Files.createSymbolicLink(File(link).toPath(), File(target).toPath())
        }

    /** Until nobody asks any more. */
    private fun answers(line: String) {
        val answer = File(folder.root, "answer.txt").apply { writeText(line + "\n") }
        python("while read -r link; do echo \"${'$'}link\" >> '$links'; cat '$answer'; done")
    }

    private fun python(does: String) = File(programs, "libpython.so").run {
        writeText(listOf("#!/bin/sh", "echo x >> '$starts'", """echo "$@" > '$asked'""", does).joinToString("\n"))
        setExecutable(true)
        Unit
    }

    private fun zip(name: String, vararg files: Pair<String, String>) =
        ZipOutputStream(File(programs, name).outputStream()).use { zip ->
            for ((path, text) in files) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(text.toByteArray())
            }
        }
}
