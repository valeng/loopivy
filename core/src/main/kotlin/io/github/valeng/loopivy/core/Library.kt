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
