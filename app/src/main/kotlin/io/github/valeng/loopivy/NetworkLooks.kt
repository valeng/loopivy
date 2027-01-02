package io.github.valeng.loopivy

import io.github.valeng.loopivy.companion.PhoneState
import io.github.valeng.loopivy.core.Place
import io.github.valeng.loopivy.core.at
import java.util.concurrent.atomic.AtomicBoolean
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

private inline fun Clips.askOnce(ask: () -> Unit) = once(elsewhere.isAsking, ask)

/** Not while another thread does the same. */
private inline fun once(isRunning: AtomicBoolean, action: () -> Unit) {
    if (!isRunning.compareAndSet(false, true)) return
    try {
        action()
    } finally {
        isRunning.set(false)
    }
}

/** Gets what is the wallpaper now, or takes turns as it, from the network when it still waits for that. */
internal fun Clips.fetchWallpaper() {
    val far = elsewhere.far ?: return
    val wanted = here.at(moment).run { clips.filter { it.id in wallpaperIds } }
    if (elsewhere.isFetching.get() || wanted.none { it.id in elsewhere.waiting && far.isFetchDue(it) }) return
    background("far-fetch") {
        once(elsewhere.isFetching) { far.fetchFor(wanted) }
        // Also for what was chosen meanwhile, because it found this one busy.
        if (elsewhere.look(library)) change {} else fetchWallpaper()
    }
}

/** What the user changes on the phone counts at once, also while Projectivy shows its home. */
internal fun Clips.followPhone() {
    val phone = elsewhere.far?.source?.phone ?: return
    if (phone.state != PhoneState.HERE || elsewhere.isFollowing.get()) return
    background("phone-news") {
        once(elsewhere.isFollowing) {
            do {
                val isHere = phone.awaitNews()
                askPhone()
            } while (isHere)
        }
    }
}

/** It must not take anything away from the video that plays. */
private fun background(name: String, action: () -> Unit) =
    thread(name = name, isDaemon = true, priority = Thread.MIN_PRIORITY, block = action)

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
