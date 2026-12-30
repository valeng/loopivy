package io.github.valeng.loopivy

import android.content.SharedPreferences
import android.graphics.Bitmap
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import io.github.valeng.loopivy.core.DriveVideo
import io.github.valeng.loopivy.core.driveFolderOf
import io.github.valeng.loopivy.media.PictureSize
import io.github.valeng.loopivy.media.pictureOf
import io.github.valeng.loopivy.shares.FoundComputer
import io.github.valeng.loopivy.shares.ShareException
import io.github.valeng.loopivy.shares.ShareProblem
import io.github.valeng.loopivy.shares.SharedFile
import io.github.valeng.loopivy.shares.SharedFolders
import io.github.valeng.loopivy.shares.SignIn
import java.io.File
import kotlin.concurrent.thread

/** Neither a user name nor a password can have one. */
private const val BETWEEN = '\n'

/** The computers on the home network that share folders. Those that the user has opened are remembered. */
class Computers(
    private val memory: SharedPreferences,
    private val vault: Vault,
    private val find: () -> List<FoundComputer>,
    val connect: (address: String, SignIn?) -> SharedFolders,
) {
    /** The addresses of the ones that the user has opened. */
    var known: List<String> by mutableStateOf(readKnown())
        private set

    /** By their number, which only one of them has at a time. */
    private var found: Map<String, FoundComputer> by mutableStateOf(emptyMap())

    /** The known ones, then the ones that [look] found: the address, and the name or the address again. */
    val listed: Map<String, String>
        get() = known.associateWith { it } + found.values.flatMap { computer ->
            listOf(computer.address, computer.number).filter(known::contains).ifEmpty { listOf(computer.address) }
                .map { it to computer.name }
        }

    /** Asks the home network who shares folders. Who answered once stays, because an answer can get lost. Slow. */
    fun look() {
        val now = find().sortedBy { it.name.lowercase() }.associateBy(FoundComputer::number)
        synchronized(this) { found += now }
    }

    private fun readKnown() = memory.all.keys.sorted()

    /** Null for a guest, and when it cannot be read any more. Then the computer asks for it again. Slow. */
    fun signInFor(address: String): SignIn? = memory.getString(address, null)?.let(vault::unlock)
        ?.let { SignIn(it.substringBefore(BETWEEN), it.substringAfter(BETWEEN)) }

    /** Null when nothing is remembered. Another one after each sign-in, also with the same words. */
    fun lockedSignInFor(address: String): String? = memory.getString(address, null)

    /** Without a key for it, only the address stays. Slow. */
    fun remember(address: String, signIn: SignIn?) {
        val locked = signIn?.let { vault.lock(it.user + BETWEEN + it.password) }
        memory.edit { putString(address, locked.orEmpty()) }
        known = readKnown()
    }

    fun forget(address: String) {
        memory.edit { remove(address) }
        known = readKnown()
    }
}

/** What there is to see on a computer. */
sealed interface ComputerView {
    /** It is slow to answer. */
    data object Opening : ComputerView

    data class Folder(val inside: DriveView.Inside) : ComputerView

    data class Trouble(val problem: ShareProblem) : ComputerView
}

private val COMPUTER_WORDS = FolderWords(
    R.string.computer_title,
    R.string.computer_empty,
    R.string.computer_video_hint,
    R.string.computer_cut_off,
    CopyOrPlayWords(R.string.computer_copy_or_play, R.string.computer_play),
)

/** The computer at [address], opened with the sign-in that the user [typed], or else with the remembered one. */
class OpenComputer(val address: String, private val typed: SignIn?, private val computers: Computers) {
    private val folders = lazy { computers.connect(address, typed ?: computers.signInFor(address)) }
    private var isRemembered = typed == null && address in computers.known
    /** Who the user last tried to be here. */
    val user get() = typed?.user.orEmpty()

    @Volatile
    private var refusal: ShareException? = null

    val source = FolderSource(
        words = COMPUTER_WORDS,
        picture = ::pictureFor,
        open = { onComputer { open(it) } },
        link = { clips, video -> clips.link(video, address) },
        stop = ::stop,
    )

    /** The same as [enter], or what is in the way. */
    fun look(wanted: File?): ComputerView = try {
        ComputerView.Folder(enter(wanted))
    } catch (e: ShareException) {
        Log.w("Loopivy", e)
        ComputerView.Trouble(e.problem)
    }

    /**
     * The closest thing to [wanted] that is there. What works is remembered. Slow.
     *
     * @throws ShareException when the computer does not show it.
     */
    fun enter(wanted: File?): DriveView.Inside {
        val inside = insideOf(Drive(address, File("")), wanted, hasOthers = false, ::read)
        if (!isRemembered) computers.remember(address, typed)
        isRemembered = true
        return inside
    }

    private fun read(folder: File) = try {
        driveFolderOf(onComputer { entriesIn(folder) })
    } catch (e: ShareException) {
        if (e.problem != ShareProblem.GONE) throw e
        null
    }

    /** Not worth a message: without an answer, the next [look] says so. */
    private fun pictureFor(video: DriveVideo, isWanted: () -> Boolean): Bitmap? = try {
        onComputer { openAnywhere(video.file) }.use {
            pictureOf(FarVideo(it, isWanted), PictureSize.SMALL)
        }
    } catch (e: ShareException) {
        Log.w("Loopivy", e)
        null
    }

    /** For a player. Slow. */
    fun open(video: File): SharedFile = onComputer { openAnywhere(video) }

    /** Some computers lock the user out after a few wrong tries, so a sign-in that was refused is not tried again. */
    private fun <T> onComputer(action: SharedFolders.() -> T): T {
        refusal?.let { throw it }
        return try {
            folders.value.action()
        } catch (e: ShareException) {
            if (e.problem == ShareProblem.WRONG_SIGN_IN) refusal = e
            throw e
        }
    }

    /** Ends what is still waiting. The next look connects again. */
    fun stop() {
        if (folders.isInitialized()) thread(name = "computer-stop", isDaemon = true) { folders.value.close() }
    }
}
