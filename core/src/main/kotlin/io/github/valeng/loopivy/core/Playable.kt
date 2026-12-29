package io.github.valeng.loopivy.core

import java.util.Calendar
import kotlin.random.Random

/** What a schedule can play: a clip, or a playlist that has some. */
public class Playable(
    public val id: String,
    /** What the user sees. */
    public val name: String,
    /** Its picture stands for all of them. */
    public val firstClip: Clip,
)

public val Library.playables: List<Playable>
    get() = playlists.mapNotNull { playlist ->
        clips.find { it.id == playlist.clipIds.firstOrNull() }?.let { Playable(playlist.id, playlist.name, it) }
    } + clips.map { Playable(it.id, it.name, it) }

/** What there is to play in the schedule, in its order. */
public fun Library.playablesOf(schedule: Schedule): List<Playable> =
    schedule.wallpaperIds.mapNotNull(playables.associateBy(Playable::id)::get)

/** The schedule that decides now, or null when the choice of the user does. One with nothing to play is left out. */
public fun Library.scheduleAt(now: Calendar): Schedule? =
    schedules.find { it.isOn(now) && playablesOf(it).isNotEmpty() }

/** The playlists that play at that time. A schedule can have several. */
public fun Library.playlistIdsAt(now: Calendar): Set<String> {
    val schedule = scheduleAt(now) ?: return setOfNotNull(playingPlaylist?.id)
    return playlists.map(Playlist::id).intersect(schedule.wallpaperIds.toSet())
}

/** The same library, with what plays at that time as if the user had chosen it. */
public fun Library.at(now: Calendar, random: Random = Random): Library {
    val schedule = scheduleAt(now) ?: return this
    val ids = playablesOf(schedule).map(Playable::id)
    val id = ids.singleOrNull()
    return when {
        id == null -> copy(playlists = playlists + mixOf(schedule.id, ids, random), chosenPlaylistId = schedule.id)
        id in playlists.map(Playlist::id) -> copy(chosenPlaylistId = id)
        else -> copy(chosenClipId = id, chosenPlaylistId = null)
    }
}

/**
 * Several clips and playlists as one playlist, which is never saved. A random playlist is mixed again with each call.
 * [next] takes the first clip that is left, so that one comes at random, before what the user put after the playlist.
 */
private fun Library.mixOf(id: String, playableIds: List<String>, random: Random): Playlist {
    val clipIds = playableIds.flatMap { playableId ->
        val playlist = playlists.find { it.id == playableId } ?: return@flatMap listOf(playableId)
        if (playlist.isRandom) playlist.clipIds.shuffled(random) else playlist.clipIds
    }
    return Playlist(id, name = "", clipIds.distinct())
}
