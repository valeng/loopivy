package io.github.valeng.loopivy.core

import kotlinx.serialization.Serializable

/** One video stored on the TV. [id] is also the name of its file. */
@Serializable
public data class Clip(
    val id: String,
    /** What the user sees. Never used as a path. */
    val name: String,
    val sizeBytes: Long,
    val addedAtMillis: Long,
)

/** Every clip in the order it was added, and the one that plays. */
@Serializable
public data class Library(
    val clips: List<Clip> = emptyList(),
    val chosenClipId: String? = null,
) {
    val chosenClip: Clip? get() = clips.find { it.id == chosenClipId }
}

internal fun Library.existing(clipId: String): Clip =
    requireNotNull(clips.find { it.id == clipId }) { "No clip $clipId in the library" }

/** Without the first clip, and with the other one in its place, under its name. The choice goes along. */
internal fun Library.replacing(clipId: String, withId: String): Library {
    val old = existing(clipId)
    val new = existing(withId)
    return Library(
        clips = (clips - new).map { if (it == old) new.copy(name = old.name) else it },
        chosenClipId = if (chosenClipId == clipId) withId else chosenClipId,
    )
}
