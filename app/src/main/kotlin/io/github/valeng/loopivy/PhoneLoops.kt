package io.github.valeng.loopivy

import android.util.Log
import androidx.annotation.StringRes
import io.github.valeng.loopivy.core.Clip
import io.github.valeng.loopivy.core.Place
import io.github.valeng.loopivy.core.link
import io.github.valeng.loopivy.media.ClipCannotPlayException
import io.github.valeng.loopivy.media.what
import io.github.valeng.loopivy.phonelink.Refusal
import io.github.valeng.loopivy.phonelink.Report
import io.github.valeng.loopivy.phonelink.Shelf
import io.github.valeng.loopivy.phonelink.ShelfVideo
import io.github.valeng.loopivy.phonelink.Wish
import io.github.valeng.loopivy.shares.ShareException
import io.github.valeng.loopivy.shares.ShareProblem
import java.io.IOException

/** Checking each takes a moment, and Projectivy hears about every change. So a large folder arrives in some steps. */
private const val AT_ONCE = 20

/**
 * Brings the clips in step with what the user has chosen on the phone. New videos come by themselves, and leave when
 * the user takes them back there. One that the user deletes here stays away. When this TV cannot play a video, the
 * phone hears what it could make of it. Slow.
 */
internal fun Clips.takeFromPhone() {
    val phone = elsewhere.far?.source?.phone ?: return
    try {
        takeFrom(phone)
    } catch (e: IOException) {
        // The list could not be written, such as on a full TV. The next look finds the same news.
        Log.w("Loopivy", e)
    }
}

private fun Clips.takeFrom(phone: LoopPhone) {
    var shelf = phone.look(reportFor(phone, null))
    while (shelf != null) {
        val told = reportFor(phone, shelf)
        drop(shelf)
        phone.forget(shelf.removed)
        val isMore = take(phone, shelf)
        val report = reportFor(phone, shelf)
        // The phone shows at once what became of its videos.
        shelf = if (isMore || report != told) phone.look(report) else null
    }
}

private fun Clips.from(phone: String) = library.clips.filter { (it.place as? Place.OnPhone)?.phone == phone }

private fun Clips.getString(@StringRes text: Int) = resources.getString(text)

private val Clip.idOnPhone get() = (place as Place.OnPhone).video

private fun Clips.drop(shelf: Shelf) {
    val doomed = from(shelf.phone).filter { it.idOnPhone.isIn(shelf.removed) }
    if (doomed.isNotEmpty()) delete(doomed)
}

/** Adds what is new. Returns whether there is still more. */
private fun Clips.take(phone: LoopPhone, shelf: Shelf): Boolean {
    val known = from(shelf.phone).map { it.idOnPhone }.toSet() + phone.offered
    val new = shelf.videos.filter { it.id !in known && !phone.refusals.has(it) }
    val ready = try {
        new.take(AT_ONCE).filter { plays(phone, shelf, it) }
    } catch (_: ShareException) {
        // The phone has left. The next look finds them again.
        return false
    }
    if (ready.isNotEmpty()) change { ready.forEach { link(it.name, it.sizeBytes, it.placeOn(shelf)) } }
    phone.remember(ready.map(ShelfVideo::id))
    return new.size > AT_ONCE
}

private fun ShelfVideo.placeOn(shelf: Shelf) = Place.OnPhone(shelf.phone, id)

/** @throws ShareException when the phone has left. */
private fun Clips.plays(phone: LoopPhone, shelf: Shelf, video: ShelfVideo): Boolean {
    val far = checkNotNull(elsewhere.far)
    val place = video.placeOn(shelf)
    try {
        far.check(place)
        return true
    } catch (e: ClipCannotPlayException) {
        phone.refusals.add(video, Refusal(e.problem.what(resources), far.wishFor(place)))
    } catch (e: TooSlowException) {
        val wish = far.wishFor(place)
        val text = if (wish == null) R.string.phone_loop_too_slow_advice else R.string.phone_loop_too_slow
        phone.refusals.add(video, Refusal(resources.getString(text, e.brings, e.needs), wish))
    } catch (e: IOException) {
        val isAway = e is ShareException && e.problem != ShareProblem.GONE
        if (isAway) throw e
        val reason = if (e is ShareException) getString(R.string.phone_loop_unreadable) else explain(e)
        phone.refusals.add(video, Refusal(reason))
    }
    return false
}

private fun FarVideos.wishFor(video: Place.OnPhone) =
    road.insteadOf(video)?.run { Wish(width, height, pixelsPerBit, keepsOneIn) }

private fun Clips.reportFor(phone: LoopPhone, shelf: Shelf?): Report {
    val taken = library.clips.mapNotNull { (it.place as? Place.OnPhone)?.video }.toSet()
    val deleted = (phone.offered - taken).associateWith { Refusal(getString(R.string.phone_loop_deleted)) }
    return Report(taken, deleted + phone.refusals.of(shelf))
}
