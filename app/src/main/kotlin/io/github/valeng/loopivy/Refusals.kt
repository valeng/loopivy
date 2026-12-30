package io.github.valeng.loopivy

import io.github.valeng.loopivy.phonelink.Refusal
import io.github.valeng.loopivy.phonelink.Shelf
import io.github.valeng.loopivy.phonelink.ShelfVideo

/** The videos on the phone that this TV cannot play, by their id, with the size and the date that they had. */
class Refusals {
    private val refused = mutableMapOf<String, Pair<ShelfVideo, Refusal>>()

    /** Whether the phone can make a version of one that plays. */
    val isMaking: Boolean
        get() = synchronized(refused) { refused.values.any { (_, refusal) -> refusal.instead != null } }

    fun add(video: ShelfVideo, refusal: Refusal) = synchronized(refused) { refused[video.id] = video to refusal }

    /** Whether this TV has refused [video] as it is now. The phone may have made another version meanwhile. */
    fun has(video: ShelfVideo): Boolean = synchronized(refused) { refused[video.id]?.first == video }

    /** Why the videos on the phone are not here, as far as this TV has refused them. */
    fun of(shelf: Shelf?): Map<String, Refusal> = synchronized(refused) {
        if (shelf != null) refused.values.retainAll { (video, _) -> video in shelf.videos }
        refused.mapValues { (_, about) -> about.second }
    }

    fun clear() = synchronized(refused, refused::clear)
}
