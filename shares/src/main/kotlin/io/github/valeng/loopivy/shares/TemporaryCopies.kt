package io.github.valeng.loopivy.shares

import io.github.valeng.loopivy.core.SpaceOnLoan
import java.io.File
import java.security.MessageDigest
import kotlin.concurrent.thread

/** However much is free, the copies never take more. */
private const val MOST_BYTES = 2_000_000_000L

/** And never more than one part in so many of what would be free without them. */
private const val PART_OF_FREE = 4

private const val UNFINISHED = ".part"

/**
 * Copies of videos on computers, so that a loop is read from the network once and then repeated from the TV. They are
 * only on loan: a clip that needs the room gets it, and the system may delete everything in [folder]. The name of a
 * video says where it is.
 * Without room for a copy, a video is one of the [uncopied].
 */
public class TemporaryCopies(
    private val folder: File,
    public val uncopied: Uncopied = Uncopied(),
    private val freeBytes: () -> Long = folder::getUsableSpace,
) : SpaceOnLoan {
    private val growing = mutableMapOf<String, GrowingCopy>()

    init {
        folder.mkdirs()
        folder.all().filter { it.name.endsWith(UNFINISHED) }.forEach(File::delete)
    }

    override val sizeBytes: Long get() = folder.all().sumOf(File::length)

    /** How large all of them together can be now. */
    public val limit: Long get() = minOf(MOST_BYTES, (freeBytes() + sizeBytes) / PART_OF_FREE)

    /** Whether a video of so many [bytes] can have a copy next to the ones that are there. */
    public fun fits(bytes: Long): Boolean = sizeBytes + bytes <= limit

    /** Whether there is a complete copy. Quick. */
    public fun has(name: String): Boolean = folder.copyOf(name) != null

    /** The same, to play it. That counts as the last time that it was used. */
    public fun fileOf(name: String): File? =
        folder.copyOf(name)?.also { it.setLastModified(System.currentTimeMillis()) }

    /**
     * For a player. The video that [openFar] gives plays at once, and its copy grows meanwhile. Without room for one,
     * it plays without. Slow.
     */
    public fun open(name: String, openFar: () -> SharedFile): SharedFile = synchronized(growing) {
        growing[name]?.reader()?.let { return it }
        uncopied.reader(name)?.let { return it }
        val far = openFar()
        if (!makeRoom(far.sizeBytes)) return uncopied.open(name, far)
        val copy = start(name, far)
        copy.reader()?.also { thread(name = "far-copy", isDaemon = true) { finish(name, copy, far) } } ?: far
    }

    /**
     * Waits for the whole copy. False without room for it next to those that have to [stay], because they would only
     * take turns in leaving, and when a player has started one already. Very slow.
     *
     * @throws ShareException when the video did not arrive.
     */
    public fun fetch(name: String, stay: Set<String>, openFar: () -> SharedFile): Boolean {
        val far = openFar()
        val copy = synchronized(growing) {
            if (name !in growing && makeRoom(far.sizeBytes, stay)) start(name, far) else null
        }
        if (copy == null) far.close() else if (!finish(name, copy, far)) throw ShareException(ShareProblem.NO_ANSWER)
        return copy != null
    }

    private fun start(name: String, far: SharedFile) =
        GrowingCopy(File(folder, startOf(name) + UNFINISHED), far).also { growing[name] = it }

    private fun finish(name: String, copy: GrowingCopy, far: SharedFile): Boolean {
        val file = File(folder, startOf(name) + UNFINISHED)
        // Until it has its final name, another player can still join.
        return copy.reader().use {
            val isWhole = copy.grow()
            synchronized(growing) {
                growing.remove(name)
                (isWhole && file.renameTo(File(folder, startOf(name) + stampOf(far)))).also { if (!it) file.delete() }
            }
        }
    }

    /** The ones that were not used for the longest time go, but not those that [stay]. False when it does not help. */
    private fun makeRoom(bytes: Long, stay: Set<String> = emptySet()): Boolean {
        val most = limit
        val starts = stay.map(::startOf)
        val staying = folder.all().filter { file -> starts.any(file.name::startsWith) }
        if (staying.sumOf(File::length) + bytes > most) return false
        folder.dropWhile(staying) { sizeBytes + bytes > most }
        return sizeBytes + bytes <= most
    }

    /** Before a clip is stored on the TV that needs [bytes]. Nothing goes that is not in its way. */
    override fun makeFree(bytes: Long): Unit = synchronized(growing) {
        folder.dropWhile { freeBytes() < bytes }
        if (freeBytes() < bytes) growing.values.forEach(GrowingCopy::giveUp)
    }

    /** Drops the copy of a video that is not the same any more as on the computer, where it is [far] now. */
    public fun dropUnless(name: String, far: SharedFile) {
        folder.copyOf(name)?.let { if (it.name != startOf(name) + stampOf(far)) it.delete() }
        uncopied.dropUnless(name, far)
    }

    /** The copies of all other videos go. */
    public fun keepOnly(names: Set<String>): Unit = synchronized(growing) {
        growing.filterKeys { it !in names }.values.forEach(GrowingCopy::giveUp)
        val starts = names.map(::startOf)
        folder.all().filter { file -> starts.none(file.name::startsWith) }.forEach(File::delete)
    }
}

private fun File.all() = listFiles().orEmpty().toList()

private fun File.copyOf(name: String) =
    all().find { it.name.startsWith(startOf(name)) && !it.name.endsWith(UNFINISHED) }

/** The complete ones, the oldest first. */
private fun File.dropWhile(staying: List<File> = emptyList(), isNeeded: () -> Boolean) =
    (all() - staying.toSet()).filterNot { it.name.endsWith(UNFINISHED) }
        .sortedBy(File::lastModified).forEach { if (isNeeded()) it.delete() }

/** A path can have letters that no file name can have here. */
private fun startOf(name: String) = MessageDigest.getInstance("SHA-256").digest(name.toByteArray())
    .joinToString("", postfix = "-") { "%02x".format(it) }

private fun stampOf(far: SharedFile) = "${far.sizeBytes}-${far.changedAtMillis}"
