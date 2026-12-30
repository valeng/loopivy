package io.github.valeng.loopivy

import io.github.valeng.loopivy.core.Place
import kotlin.concurrent.thread

/**
 * Asks the phone what the user shares, and the computers whether they are there. Can wait long for an answer, so only
 * from a thread of its own.
 */
fun Clips.askNetwork() = askOnce {
    takeFromPhone()
    if (elsewhere.ask(library)) change {}
}

/** The same without the computers, while the user looks at the clips and perhaps chooses some on the phone. */
fun Clips.askPhone() = askOnce {
    takeFromPhone()
    if (elsewhere.ask(library) { it is Place.OnPhone }) change {}
}

private inline fun Clips.askOnce(ask: () -> Unit) {
    if (!elsewhere.isAsking.compareAndSet(false, true)) return
    try {
        ask()
    } finally {
        elsewhere.isAsking.set(false)
    }
}

/**
 * Right after a drive is plugged in, Android first has to find its videos. And nobody tells when a computer wakes
 * up or the phone comes home.
 * So Loopivy tries again now and then.
 */
internal fun Clips.lookForUnreadable() {
    if (elsewhere.unreadable.isNotEmpty()) thread(name = "elsewhere") { if (elsewhere.read(library)) change {} }
    val far = elsewhere.far ?: return
    if (far.isDue(library.farVideos) || far.source.phone?.isDue == true) thread(name = "far-videos") { askNetwork() }
}
