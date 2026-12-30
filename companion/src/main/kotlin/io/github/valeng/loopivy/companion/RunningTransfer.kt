package io.github.valeng.loopivy.companion

import io.github.valeng.loopivy.core.ClipSource
import io.github.valeng.loopivy.core.NotEnoughSpaceException
import java.io.Closeable
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

internal const val ALL = 100
private const val ACCEPTED = 202
internal const val CONFLICT = 409

/** The one clip that is on its way into the library, as the screens follow it. */
class RunningTransfer(private val explain: (IOException) -> String, private val onChange: () -> Unit) {
    private val busy = AtomicBoolean()

    /** Where the clip comes from. Closing it is what cancels. */
    @Volatile
    private var connection: Closeable? = null

    @Volatile
    private var cancelled = false

    @Volatile
    var latest: Transfer? = null
        private set(value) {
            field = value
            onChange()
        }

    /** Whether it is this clip's turn. If so, [finish] has to follow. */
    fun reserve(): Boolean = busy.compareAndSet(false, true)

    /** Answers with an HTTP status. When it is this clip's turn, [action] has to lead to [finish] or [end]. */
    fun start(action: () -> Unit): Int = if (reserve()) ACCEPTED.also { action() } else CONFLICT

    /** From here on both screens show the clip, and it can be cancelled. */
    fun begin(first: Transfer.Moving, source: Closeable) {
        cancelled = false
        connection = source
        latest = first
    }

    fun show(now: Transfer.Moving) {
        if (cancelled) throw IOException("Cancelled")
        val next = if (now.percent >= ALL) Transfer.Checking(now.name) else now
        if (next != latest) latest = next
    }

    fun received(source: ClipSource, bytes: Long) =
        show(Transfer.Receiving(source.name, (bytes * ALL / source.sizeBytes).toInt()))

    /** [add] returns what the TV changed about the clip, for the user, or null. */
    fun finish(add: () -> String?) = end {
        val change = add()
        Transfer.Added(name, change)
    }

    /** Like [finish], when nothing is added yet. */
    fun end(action: () -> Transfer) {
        try {
            latest = action()
        } catch (e: IOException) {
            latest = if (cancelled) Transfer.Cancelled(name) else failed(e)
        } finally {
            connection = null
            busy.set(false)
        }
    }

    /** The clip can get its real name on the way. */
    private val name get() = latest?.name.orEmpty()

    private fun failed(problem: IOException) = Transfer.Failed(
        name,
        explain(problem),
        (problem as? NotEnoughSpaceException)?.neededBytes,
        (problem as? YouTubeException)?.problem,
    )

    /** Nothing is added, unless the whole clip is already there. */
    fun cancel() {
        val running = connection ?: return forget()
        cancelled = true
        running.close()
    }

    private fun forget() {
        if (latest is Transfer.Found) latest = Transfer.Cancelled(name)
    }
}
