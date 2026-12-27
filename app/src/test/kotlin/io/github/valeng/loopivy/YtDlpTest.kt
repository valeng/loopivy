package io.github.valeng.loopivy

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private const val VIDEO = "https://www.youtube.com/watch?v=aqz-KE-bpKQ"
private const val ELF = "ELF, and much more than the name of another file"

/** With a small script in the place of Python. */
class YtDlpTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val programs by lazy { folder.newFolder("programs") }
    private val home by lazy { File(folder.root, "home") }
    private val asked by lazy { File(folder.root, "asked.txt") }

    @Before
    fun setUp() {
        zip("libpython.zip.so", "usr/lib/libz.so.1.3" to ELF, "usr/lib/libz.so" to "libz.so.1.3")
        zip("libytdlp.zip.so", "yt_dlp/__main__.py" to "print()")
        python("""echo '{"title":"Sea"}'""")
    }

    @Test
    fun `a look at a video gives what yt-dlp knows about it`() {
        val about = ytDlp().lookUp(VIDEO)

        assertEquals("""{"title":"Sea"}""", about.readText().trim())
        assertTrue(asked.readText().contains("yt_dlp.main() --ignore-config"))
        assertTrue(asked.readText().trim().endsWith("--dump-single-json -- $VIDEO"))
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
        ytDlp().lookUp(VIDEO)
        assertTrue(mark.exists())
    }

    @Test
    fun `newer programs replace the older ones`() {
        ytDlp("1").lookUp(VIDEO)
        ytDlp("2").lookUp(VIDEO)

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
    fun `a download uses what is known already, and tells how far it is`() {
        val about = ytDlp().lookUp(VIDEO)
        val target = File(folder.root, "video.mp4")
        python("echo '[download] Destination: x'; echo 'loopivy  12.5%'; echo 'loopivy 100.0%'; echo v > '$target'")
        val seen = mutableListOf<Int>()

        ytDlp().download(about, "136", target, seen::add)

        assertEquals(listOf(12, 100), seen)
        assertEquals("v", target.readText().trim())
        assertTrue(asked.readText().contains("--load-info-json $about --format 136 --output $target"))
        assertFalse(asked.readText().contains("youtube.com"))
    }

    @Test
    fun `a refusal comes with the reason that yt-dlp gives`() {
        python("echo 'WARNING: slow' >&2; echo 'ERROR: [youtube] x: Private video' >&2; exit 1")

        val problem = assertThrows(YtDlpException::class.java) { ytDlp().lookUp(VIDEO) }

        assertEquals("[youtube] x: Private video", problem.message)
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

    private fun ytDlp(version: String = "1") =
        YtDlp(programs, home, version) { target, link ->
            Files.createSymbolicLink(File(link).toPath(), File(target).toPath())
        }

    private fun python(does: String) = File(programs, "libpython.so").run {
        writeText(listOf("#!/bin/sh", """echo "$@" > '$asked'""", does).joinToString("\n"))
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
