package io.github.valeng.loopivy

import android.system.Os
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipFile

/** What yt-dlp says when it fails, in its own English words. */
class YtDlpException(message: String) : IOException(message)

private const val ERROR = "ERROR: "

/** Starts every line about the progress of a download. */
private const val PROGRESS = "loopivy"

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

    /** All that yt-dlp knows about the video at [address], as JSON for [download]. It expires after some hours. */
    fun lookUp(address: String): File {
        unpack()
        val about = File(home, "about.json").apply { delete() }
        run("--dump-single-json", "--", address) { if (it.startsWith("{")) about.writeText(it) }
        forgetOldPlayers()
        if (!about.exists()) throw YtDlpException("No answer about $address")
        return about
    }

    /** Fetches one [format] of a video from [lookUp], without looking it up again. */
    fun download(about: File, format: String, target: File, onPercent: (Int) -> Unit) {
        val template = "download:$PROGRESS %(progress._percent_str)s"
        val options = arrayOf("--load-info-json", about.path, "--format", format, "--output", target.path)
        run(*options, "--newline", "--progress-template", template) { line ->
            if (line.startsWith(PROGRESS)) percentIn(line)?.let(onPercent)
        }
    }

    override fun close() {
        closed = true
        running?.destroy()
    }

    /** yt-dlp by itself tries other ways round an age limit or a sign-in, so those stay off. */
    private fun run(vararg options: String, onLine: (String) -> Unit) {
        val command = listOf(
            File(programs, "libpython.so").path, "-c", START, "--ignore-config", "--no-playlist", "--no-part",
            "--cache-dir", cache.path, "--xff", "never",
            "--js-runtimes", "quickjs:${File(programs, "libqjs.so")}",
            "--extractor-args", "youtube:player_client=default,-web_embedded,-ios_producer",
        )
        val builder = ProcessBuilder(command + options).directory(home).redirectErrorStream(true)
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
        var problem = "yt-dlp stopped"
        process.outputStream.close()
        process.inputStream.bufferedReader().forEachLine { line ->
            if (line.startsWith(ERROR)) problem = line.removePrefix(ERROR) else onLine(line)
        }
        if (process.waitFor() != 0) throw YtDlpException(problem)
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

private fun percentIn(line: String): Int? =
    line.removePrefix(PROGRESS).trim().removeSuffix("%").toDoubleOrNull()?.toInt()
