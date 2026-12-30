package io.github.valeng.loopivy.core

import java.util.UUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Where the video of a clip is when it is not on the TV. Loopivy only reads there, except in its [OwnFolder]. */
@Serializable
public sealed interface Place {
    /** On the USB drive that Android calls [drive], at [path] below its root. */
    @Serializable
    @SerialName("drive")
    public data class OnDrive(val drive: String, val path: String) : Place

    /** On the computer at [address] on the home network. [path] starts with the name of the shared folder. */
    @Serializable
    @SerialName("computer")
    public data class OnComputer(val address: String, val path: String) : Place
}

/**
 * Adds a clip whose video stays at [place]. The caller has checked that it plays. Nothing is copied, and Loopivy never
 * changes or deletes that video. Gives the clip that is there when the library has it already.
 */
public fun LibraryStore.link(name: String, sizeBytes: Long, place: Place): Clip {
    val new = Clip(UUID.randomUUID().toString(), name, sizeBytes, now(), place)
    update { if (clips.any { it.place == place }) this else with(new) }
    return library.clips.find { it.place == place } ?: new
}

/**
 * What is left to play while the videos of these clips are away. They leave the playlists and the schedules, but only
 * here: do not save it. When the wallpaper itself is away, another clip is, and rather one that is stored on the TV.
 */
public fun Library.whileAway(clipIds: Set<String>): Library {
    val here = without(clipIds)
    if (!losesWallpaperWithout(clipIds)) return here
    val instead = here.clips.find { it.place == null } ?: here.clips.firstOrNull()
    return here.copy(chosenClipId = instead?.id)
}
