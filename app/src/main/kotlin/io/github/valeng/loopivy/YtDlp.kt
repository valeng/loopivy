package io.github.valeng.loopivy

import android.system.Os
import io.github.valeng.loopivy.companion.YouTubeException
import io.github.valeng.loopivy.companion.YouTubeProblem
import java.io.Closeable
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipFile
import kotlin.concurrent.thread

/** Starts what yt-dlp says when it fails, in its own English words. */
private const val ERROR = "ERROR: "

/** What those words mean. The first that fits counts: a check for bots also says "Sign in", and is no limit. */
private val PROBLEMS = listOf(
    Regex("not a bot") to YouTubeProblem.BROKEN,
    Regex("Sign in|Private video|Join this channel|members|your country|age-restricted|payment") to
        YouTubeProblem.LIMITED,
    Regex("[Vv]ideo (is )?unavailable|has been removed") to YouTubeProblem.GONE,
    Regex("TransportError|timed out|hostname|unreachable|Connection") to YouTubeProblem.NO_CONNECTION,
    Regex("live event|Premieres|format is not available") to YouTubeProblem.NO_FORMAT,
)

/**
 * Starts yt-dlp with its cache for the slowest step of a look at a video: reading YouTube's player, which is the same
 * for all videos until YouTube changes it. yt-dlp keeps that cache off, because it never deletes old players from it.
 */
private const val START = "from yt_dlp.extractor.youtube.jsc._builtin.ejs import EJSBaseJCP; " +
    "EJSBaseJCP._ENABLE_PREPROCESSED_PLAYER_CACHE = True; import yt_dlp; yt_dlp.main()"

/** YouTube can have more than one in use. */
private const val PLAYERS_KEPT = 3

/** The shortest program has a longer header than any name of a file here. */
private const val LONGEST_LINK = 40L

/**
 * yt-dlp from the optional part of Loopivy. Android keeps its programs in [programs]. What they need besides is
 * unpacked in [home], once for each [version]. [close] ends the program that runs, from any thread, and lets no other
 * start.
 */
class YtDlp(
    private val programs: File,
    private val home: File,
    version: String,
    private val link: (String, String) -> Unit = Os::symlink,
) : Closeable {
    private val unpacked = File(home, "programs-$version")
    private val library = File(unpacked, "usr/lib")

    private val cache = File(home, "cache")

    @Volatile
    private var running: Process? = null

    @Volatile
    private var closed = false

    /**
     * All that yt-dlp knows about the video at [address], as JSON for [download]. It expires after some hours.
     *
     * @throws YouTubeException when YouTube does not give it.
     */
    fun lookUp(address: String): File {
        unpack()
        val about = File(home, "about.json")
        start("--dump-single-json", "--", address).use { answer -> about.outputStream().use { answer.copyTo(it) } }
        forgetOldPlayers()
        return about
    }

    /**
     * Fetches one [format] of a video from [lookUp], without looking it up again. The end of the stream is the end of
     * the video: when YouTube breaks off, reading fails with a [YouTubeException].
     */
    fun download(about: File, format: String): InputStream =
        start("--load-info-json", about.path, "--format", format, "--output", "-")

    override fun close() {
        closed = true
        running?.destroy()
    }

    /** yt-dlp by itself tries other ways round an age limit or a sign-in, so those stay off. */
    private fun start(vararg options: String): InputStream {
        val command = listOf(
            File(programs, "libpython.so").path, "-c", START, "--ignore-config", "--no-playlist", "--no-part",
            "--cache-dir", cache.path, "--xff", "never",
            "--js-runtimes", "quickjs:${File(programs, "libqjs.so")}",
            "--extractor-args", "youtube:player_client=default,-web_embedded,-ios_producer",
        )
        val builder = ProcessBuilder(command + options).directory(home)
        builder.environment() += mapOf(
            "HOME" to home.path,
            "TMPDIR" to home.path,
            "PYTHONHOME" to File(unpacked, "usr").path,
            "LD_LIBRARY_PATH" to library.path,
            "SSL_CERT_FILE" to File(unpacked, "usr/etc/tls/cert.pem").path,
        )
        val process = builder.start()
        running = process
        // Closed while it started.
        if (closed) process.destroy()
        process.outputStream.close()
        return Answer(process)
    }

    private fun forgetOldPlayers() {
        val players = File(cache, "challenge-solver").listFiles().orEmpty()
        players.sortedByDescending { it.lastModified() }.drop(PLAYERS_KEPT).forEach { it.delete() }
    }

    private fun unpack() {
        if (unpacked.exists()) return
        home.listFiles { file -> file.name.startsWith("programs-") }?.forEach { it.deleteRecursively() }
        val part = File("$unpacked.part")
        unpack(File(programs, "libpython.zip.so"), part)
        val packages = File(part, "usr/lib").listFiles()?.find { it.name.startsWith("python") } ?: File(part, "usr/lib")
        unpack(File(programs, "libytdlp.zip.so"), File(packages, "site-packages"))
        if (!part.renameTo(unpacked)) throw IOException("Could not unpack to $unpacked")
    }

    private fun unpack(from: File, folder: File) = ZipFile(from).use { zip ->
        for (entry in zip.entries().asSequence().filter { !it.isDirectory }) {
            val file = File(folder, entry.name)
            file.parentFile?.mkdirs()
            zip.getInputStream(entry).use { input ->
                val isLink = ".so" in file.name && entry.size < LONGEST_LINK
                if (isLink) link(input.text(), file.path) else input.saveTo(file)
            }
        }
    }
}

private fun InputStream.text(): String = bufferedReader().readText()

private fun InputStream.saveTo(file: File) = file.outputStream().use { copyTo(it) }

/** What a program writes. It only ends like a file when the program ended well. */
private class Answer(private val process: Process) : FilterInputStream(process.inputStream) {
    @Volatile
    private var words = ""

    /** Read all the time, or the program would wait for it. */
    private val listener = thread(name = "yt-dlp-words", isDaemon = true) {
        try {
            process.errorStream.bufferedReader().forEachLine { if (it.startsWith(ERROR)) words = it }
        } catch (_: IOException) {
            // It was ended.
        }
    }

    override fun read(): Int = super.read().also(::check)

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        super.read(buffer, offset, length).also(::check)

    private fun check(result: Int) {
        if (result != -1 || process.waitFor() == 0) return
        listener.join()
        val problem = PROBLEMS.firstOrNull { (pattern) -> pattern in words }?.second ?: YouTubeProblem.BROKEN
        throw YouTubeException(problem, IOException(words))
    }

    override fun close() {
        process.destroy()
        super.close()
    }
}
