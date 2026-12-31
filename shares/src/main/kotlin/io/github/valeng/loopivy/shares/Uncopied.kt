package io.github.valeng.loopivy.shares

import java.io.IOException

/** For a TV with 1 GB of memory. */
private const val FEW_PARTS = 8

/** Videos that play from the network, because there is no room for a copy: each with [parts] of 1 MB in memory. */
public class Uncopied(private val parts: Int = FEW_PARTS) {
    private val videos = mutableMapOf<String, Lookahead>()

    /** Null when it does not play now. Then [open] needs the video. */
    internal fun reader(name: String): SharedFile? = synchronized(videos) { videos[name]?.reader() }

    internal fun open(name: String, far: SharedFile): SharedFile = checkNotNull(start(name, far).reader())

    /**
     * Gets the start of a video into memory, for a player that comes soon. False when that takes longer than [millis].
     * Slow.
     *
     * @throws IOException when the video does not come.
     */
    public fun fill(name: String, millis: Long, openFar: () -> SharedFile): Boolean =
        start(name, openFar()).fill(millis)

    /** Players that have it open go on. The next one opens the video anew when it is not the same as [far] any more. */
    internal fun dropUnless(name: String, far: SharedFile): Unit = synchronized(videos) {
        if (videos[name]?.video?.isSameAs(far) == false) videos -= name
    }

    private fun start(name: String, far: SharedFile) =
        Lookahead(far, parts).also { synchronized(videos) { videos[name] = it } }
}
