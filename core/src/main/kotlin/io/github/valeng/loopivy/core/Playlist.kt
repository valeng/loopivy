package io.github.valeng.loopivy.core

import kotlin.random.Random
import kotlinx.serialization.Serializable

/** Clips that take turns as the wallpaper. */
@Serializable
public data class Playlist(
    val id: String,
    /** What the user sees. */
    val name: String,
    /** In the order that the user chose. No clip is in it twice. */
    val clipIds: List<String>,
    val isRandom: Boolean = false,
)

/** What a playlist has played since it last started over, the newest last. Never empty. */
public data class Round(val playlistId: String, val played: List<String>) {
    /** The clip whose turn it is. */
    val nowId: String get() = played.last()
}

/**
 * Moves on to the next clip. Every clip plays once before any repeats, also when the playlist changes in between.
 *
 * [round] is what the last call returned, or null at the start. Null comes back when there is nothing to play.
 */
public fun Playlist.next(round: Round?, random: Random = Random): Round? {
    val played = round?.takeIf { it.playlistId == id }?.played.orEmpty()
    val left = clipIds - played.toSet()
    if (left.isNotEmpty()) return Round(id, played + pick(left, random))

    // At random, the last clip of a round must not be the first of the next one too.
    val fresh = if (isRandom && clipIds.size > 1) clipIds - played.last() else clipIds
    return if (fresh.isEmpty()) null else Round(id, listOf(pick(fresh, random)))
}

private fun Playlist.pick(clipIds: List<String>, random: Random) =
    if (isRandom) clipIds.random(random) else clipIds.first()

/** This one clip is the wallpaper, and no playlist. */
public fun LibraryStore.choose(clipId: String): Unit =
    update { copy(chosenClipId = existing(clipId).id, chosenPlaylistId = null) }

/** Until [choose]. */
public fun LibraryStore.play(playlistId: String): Unit = update {
    require(playlists.any { it.id == playlistId }) { "No playlist $playlistId in the library" }
    copy(chosenPlaylistId = playlistId)
}

/**
 * Changes the playlist with the id of [playlist], or adds that one, changed. In one step, so quick changes after each
 * other all count. Clips that are gone by now are left out.
 */
public fun LibraryStore.edit(playlist: Playlist, change: Playlist.() -> Playlist): Unit = update {
    val isNew = playlists.none { it.id == playlist.id }
    val all = if (isNew) playlists + playlist else playlists
    val here = clips.map(Clip::id)
    copy(
        playlists = all.map { old ->
            if (old.id != playlist.id) return@map old
            old.change().run { copy(clipIds = clipIds.distinct().filter { it in here }) }
        },
    )
}

/** Its clips stay. If it was playing, the clip that was chosen before is the wallpaper again. */
public fun LibraryStore.deletePlaylist(playlistId: String): Unit = update {
    copy(
        playlists = playlists.filter { it.id != playlistId },
        chosenPlaylistId = chosenPlaylistId.takeIf { it != playlistId },
    )
}
