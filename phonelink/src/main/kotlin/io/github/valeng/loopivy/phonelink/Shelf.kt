package io.github.valeng.loopivy.phonelink

import java.io.Closeable
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What the phone shares with the TV. [phone] stays the same for as long as its app is installed. */
@Serializable
public data class Shelf(
    val phone: String,
    /** What the user sees. */
    val name: String,
    val videos: List<ShelfVideo>,
    /** Videos and folders that the user has taken back. What is only missing for a while is not among them. */
    val removed: List<String> = emptyList(),
    /** Another one after each change by the user, and once a video has a version that plays. */
    val version: Int = 0,
    /** Whether the phone makes a version that plays, so that it soon has something new for the TV. */
    val isMaking: Boolean = false,
)

/** One video of the phone. A video in a chosen folder has the id of the folder, a slash, and one of its own. */
@Serializable
public data class ShelfVideo(val id: String, val name: String, val sizeBytes: Long, val changedAtMillis: Long)

/** What became of the videos of the phone, for the user to see there. */
@Serializable
public data class Report(
    /** Those that are in the list of the TV. */
    val taken: Set<String> = emptySet(),
    /** Those that are not. */
    val refused: Map<String, Refusal> = emptyMap(),
)

/** Why a video is not in the list of the TV, in words for the user, and what the TV would play instead of it. */
@Serializable
public data class Refusal(val reason: String, val instead: Wish? = null)

/** A version that the phone can make, as H.264. Of every [keepsOneIn] pictures it keeps the first. */
@Serializable
public data class Wish(val width: Int, val height: Int, val pixelsPerBit: Int, val keepsOneIn: Int = 1)

/** The videos on the phone, for the TV. Several threads ask at the same time. */
public interface VideoShelf {
    public fun shelf(report: Report): Shelf

    /** Null when the user does not share it, or it cannot be read now. */
    public fun open(id: String): ShelfFile?

    /** Waits until the [Shelf] has another [version], but not longer than [millis]. Returns the one that it has. */
    public fun awaitNews(version: Int, millis: Long): Int
}

/** One video that is open on the phone. */
public interface ShelfFile : Closeable {
    public val sizeBytes: Long
    public val changedAtMillis: Long

    /** Reads at most [length] bytes from [position]. Returns how many, or -1 when there is nothing. */
    public fun read(position: Long, buffer: ByteArray, offset: Int, length: Int): Int
    override fun close()
}

/** What the TV can ask. */
@Serializable
internal sealed interface Question {
    @Serializable
    @SerialName("shelf")
    data class ForShelf(val report: Report) : Question

    @Serializable
    @SerialName("open")
    data class ForVideo(val id: String) : Question

    @Serializable
    @SerialName("read")
    data class ForPart(val id: String, val position: Long, val length: Int) : Question

    /** The phone answers when its shelf does not have this [version] any more, or after [NEWS_MILLIS]. */
    @Serializable
    @SerialName("news")
    data class ForNews(val version: Int) : Question
}

@Serializable
internal class OpenedVideo(val sizeBytes: Long, val changedAtMillis: Long)
