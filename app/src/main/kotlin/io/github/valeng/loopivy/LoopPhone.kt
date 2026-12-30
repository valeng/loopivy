package io.github.valeng.loopivy

import android.content.SharedPreferences
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import io.github.valeng.loopivy.companion.PhoneState
import io.github.valeng.loopivy.companion.StreamingPhone
import io.github.valeng.loopivy.core.Place
import io.github.valeng.loopivy.phonelink.PHONE_PORT
import io.github.valeng.loopivy.phonelink.PhoneLine
import io.github.valeng.loopivy.phonelink.Refusal
import io.github.valeng.loopivy.phonelink.Report
import io.github.valeng.loopivy.phonelink.SealKey
import io.github.valeng.loopivy.phonelink.Shelf
import io.github.valeng.loopivy.phonelink.ShelfVideo
import io.github.valeng.loopivy.phonelink.VersionException
import io.github.valeng.loopivy.shares.PhoneFile
import io.github.valeng.loopivy.shares.ShareException
import io.github.valeng.loopivy.shares.ShareProblem
import io.github.valeng.loopivy.shares.SharedFile
import java.io.IOException
import java.net.InetSocketAddress

/** A phone that is away can come home any time. One that is here rarely has news, and each question wakes it up. */
private const val AWAY_MILLIS = 60_000L
private const val HERE_MILLIS = 5 * 60_000L

/** While the phone makes a version that plays. */
private const val MAKING_MILLIS = 20_000L

private const val KEY = "key"
private const val HOST = "host"
private const val PORT = "port"
private const val PHONE = "phone"
private const val OFFERED = "offered"

/**
 * The phone whose app shares videos with this TV. [find] looks for it on the home network when it is not where it was,
 * or for any such phone as long as this one has not said who it is.
 * What the TV remembers of it lies next to its clips, where no other app can read it.
 */
class LoopPhone(
    override val id: String,
    private val memory: SharedPreferences,
    private val find: (phone: String?) -> InetSocketAddress?,
    private val now: () -> Long = SystemClock::elapsedRealtime,
) : StreamingPhone {
    override var state: PhoneState by mutableStateOf(if (memory.contains(KEY)) PhoneState.AWAY else PhoneState.NONE)
        private set

    /** What it shared the last time that it answered. Null while it is away. */
    @Volatile
    private var shelf: Shelf? = null

    @Volatile
    private var askedAt: Long? = null

    /** Those that this TV cannot play, by their id, with the size and the date that they had. */
    private val refused = mutableMapOf<String, Pair<ShelfVideo, Refusal>>()

    /** The videos that were on this TV already, also when the user has deleted them here since then. */
    val offered: Set<String> get() = memory.getStringSet(OFFERED, null).orEmpty()

    private val isMaking: Boolean
        get() = synchronized(refused) { refused.values.any { (_, refusal) -> refusal.instead != null } }

    /** Whether it is time to [look] again. */
    val isDue: Boolean
        get() {
            val last = askedAt ?: return state != PhoneState.NONE
            val pause = when {
                shelf == null -> AWAY_MILLIS
                isMaking -> MAKING_MILLIS
                else -> HERE_MILLIS
            }
            return state != PhoneState.NONE && now() - last >= pause
        }

    override fun link(key: SealKey, host: String) {
        // A second press must not bring back the videos that the user has deleted here.
        if (memory.getString(KEY, null) != key.letters) forget()
        memory.edit(commit = true) {
            putString(KEY, key.letters)
            putString(HOST, host)
            putInt(PORT, PHONE_PORT)
        }
        if (state == PhoneState.NONE) state = PhoneState.AWAY
    }

    fun forget() {
        memory.edit(commit = true) { clear() }
        shelf = null
        askedAt = null
        synchronized(refused, refused::clear)
        state = PhoneState.NONE
    }

    /** What the phone shares now, or null when it is away. Tells it [report]. Slow. */
    fun look(report: Report): Shelf? {
        if (state == PhoneState.NONE) return null
        askedAt = now()
        val asked = memory.getString(KEY, null)
        val (answer, found) = try {
            call().use { it.shelf(report) } to PhoneState.HERE
        } catch (e: IOException) {
            Log.i("Loopivy", "The phone is away: $e")
            null to if (e is VersionException) e.state else PhoneState.AWAY
        }
        // The user may have linked another phone in the meantime, or forgotten this one.
        val counts = asked == memory.getString(KEY, null)
        if (counts) {
            if (answer != null) memory.edit { putString(PHONE, answer.phone) }
            shelf = answer
            state = found
            askedAt = now()
        }
        return answer.takeIf { counts }
    }

    private val VersionException.state get() = if (isPhoneOlder) PhoneState.PHONE_TOO_OLD else PhoneState.TV_TOO_OLD

    /** Where it was the last time, or else where it is now. Routers hand out other addresses now and then. */
    private fun call(): PhoneLine {
        val key = memory.getString(KEY, null)?.let(SealKey::of) ?: throw IOException("No phone is linked")
        val last = InetSocketAddress(memory.getString(HOST, null), memory.getInt(PORT, PHONE_PORT))
        return try {
            PhoneLine(last, key)
        } catch (e: IOException) {
            val other = if (e is VersionException) null else find(memory.getString(PHONE, null))
            PhoneLine(other?.takeIf { it != last } ?: throw e, key).also {
                memory.edit {
                    putString(HOST, other.address.hostAddress)
                    putInt(PORT, other.port)
                }
            }
        }
    }

    /**
     * Asks only for the parts that are read then, so it is quick.
     *
     * @throws ShareException when the phone is away or does not share the video.
     */
    fun find(video: Place.OnPhone): SharedFile {
        val here = shelf?.takeIf { it.phone == video.phone }
        val wanted = here?.videos?.find { it.id == video.video }
            ?: throw ShareException(if (here == null) ShareProblem.NO_ANSWER else ShareProblem.GONE)
        return PhoneFile(wanted, ::callForVideo)
    }

    private fun callForVideo() = try {
        call()
    } catch (e: IOException) {
        shelf = null
        throw e
    }

    /** From now on, these are not new any more. */
    fun remember(ids: Collection<String>) = memory.edit(commit = true) { putStringSet(OFFERED, offered + ids) }

    /** The user has taken them back on the phone, so they would be new again. */
    fun forget(ids: List<String>) {
        if (offered.any { it.isIn(ids) }) {
            memory.edit(commit = true) { putStringSet(OFFERED, offered.filterNot { it.isIn(ids) }.toSet()) }
        }
    }

    fun refuse(video: ShelfVideo, refusal: Refusal) = synchronized(refused) { refused[video.id] = video to refusal }

    /** Whether this TV has refused [video] as it is now. The phone may have made another version meanwhile. */
    fun hasRefused(video: ShelfVideo): Boolean = synchronized(refused) { refused[video.id]?.first == video }

    /** Why the videos on the phone are not here, as far as this TV has refused them. */
    fun refusals(on: Shelf?): Map<String, Refusal> = synchronized(refused) {
        if (on != null) refused.values.retainAll { (video, _) -> video in on.videos }
        refused.mapValues { (_, about) -> about.second }
    }
}

/** Whether it, or the folder that it is in, is one of [ids]. */
internal fun String.isIn(ids: List<String>) = this in ids || substringBefore('/') in ids
