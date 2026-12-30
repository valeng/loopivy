package io.github.valeng.loopivy.core

import kotlinx.serialization.Serializable

/** One video, mostly stored on the TV. Then [id] is also the name of its file. */
@Serializable
public data class Clip(
    val id: String,
    /** What the user sees. Never used as a path. */
    val name: String,
    val sizeBytes: Long,
    val addedAtMillis: Long,
    /** Null when it is stored on the TV. */
    val place: Place? = null,
)

/** Every clip in the order it was added, the playlists, what plays, and what plays instead at certain times. */
@Serializable
public data class Library(
    val clips: List<Clip> = emptyList(),
    /** Plays when no playlist does. */
    val chosenClipId: String? = null,
    val playlists: List<Playlist> = emptyList(),
    val chosenPlaylistId: String? = null,
    /** The first one that fits decides. See [at]. */
    val schedules: List<Schedule> = emptyList(),
) {
    /** Those that take up room on the TV. */
    val storedClips: List<Clip> get() = clips.filter { it.place == null }

    val chosenClip: Clip? get() = clips.find { it.id == chosenClipId }

    /** Null when one clip is the wallpaper, also because the chosen playlist is empty. */
    val playingPlaylist: Playlist? get() = playlists.find { it.id == chosenPlaylistId && it.clipIds.isNotEmpty() }

    /** The clips that are the wallpaper: the chosen one, or all that take turns. */
    val wallpaperIds: Set<String> get() = playingPlaylist?.clipIds?.toSet() ?: setOfNotNull(chosenClipId)

    /** Whether the wallpaper goes with these clips, so that another clip has to take its place. */
    public fun losesWallpaperWithout(clipIds: Set<String>): Boolean =
        wallpaperIds.isNotEmpty() && leaving(clipIds).wallpaperIds.isEmpty()
}

internal fun Library.existing(clipId: String): Clip =
    requireNotNull(clips.find { it.id == clipId }) { "No clip $clipId in the library" }

/** It plays at once when nothing else is chosen. */
internal fun Library.with(clip: Clip): Library = copy(clips = clips + clip, chosenClipId = chosenClipId ?: clip.id)

/** When no wallpaper is left, another clip is it from then on, and rather one that is stored on the TV. */
internal fun Library.without(clipIds: Set<String>): Library {
    val left = leaving(clipIds)
    if (left.wallpaperIds.isNotEmpty()) return left
    val instead = left.clips.find { it.place == null } ?: left.clips.firstOrNull()
    return left.copy(chosenClipId = instead?.id)
}

private fun Library.leaving(clipIds: Set<String>): Library = copy(
    clips = clips.filter { it.id !in clipIds },
    chosenClipId = chosenClipId.takeIf { it !in clipIds },
    playlists = playlists.map { it.copy(clipIds = it.clipIds - clipIds) },
    schedules = schedules.map { it.copy(wallpaperIds = it.wallpaperIds - clipIds) },
)

/**
 * Without the first clip, and with the other one in its place, under its name. The choice, the playlists and the
 * schedules go along.
 */
internal fun Library.replacing(clipId: String, withId: String): Library {
    val old = existing(clipId)
    val new = existing(withId)
    fun swap(id: String) = if (id == clipId) withId else id
    return copy(
        clips = (clips - new).map { if (it == old) new.copy(name = old.name) else it },
        chosenClipId = chosenClipId?.let(::swap),
        playlists = playlists.map { it.copy(clipIds = it.clipIds.map(::swap).distinct()) },
        schedules = schedules.map { it.copy(wallpaperIds = it.wallpaperIds.map(::swap).distinct()) },
    )
}
