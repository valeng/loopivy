package io.github.valeng.loopivy.core

import io.github.valeng.loopivy.core.LibraryUnreadableException.Reason
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Any change to what is stored, an added field included, needs the next number, a migration and a sample in
 * `src/test/resources/library`. An app that does not know a field must not write the file back without it.
 *
 * 1: the clips and the chosen one. 2: also the playlists. 3: also the schedules. What an older format does not have is
 * empty, because that is what [Library] is by default, and the file gets the newest format with the next change.
 * 4: a schedule has a list of what it plays, instead of one clip or playlist. 5: a schedule also has an occasion, and
 * before that it was on at any. 6: a clip also says where its video is, a USB drive or a computer, and before that all
 * of them were on the TV.
 */
internal const val FORMAT_VERSION = 6

private const val LISTS_VERSION = 4

@Serializable
private class LibraryDocument(private val formatVersion: Int, val library: Library)

private val json = Json { encodeDefaults = true }

internal fun encodeLibrary(library: Library): String =
    json.encodeToString(LibraryDocument(FORMAT_VERSION, library))

internal fun decodeLibrary(text: String): Library = try {
    val root = json.parseToJsonElement(text).jsonObject
    val version = requireNotNull(root["formatVersion"]) { "No format version" }.jsonPrimitive.int
    if (version > FORMAT_VERSION) throw LibraryUnreadableException(Reason.NEWER_FORMAT)
    require(version >= 1) { "Unknown format version $version" }
    json.decodeFromJsonElement<LibraryDocument>(if (version < LISTS_VERSION) root.withLists() else root).library
} catch (e: IllegalArgumentException) {
    // Covers wrong JSON too: SerializationException is an IllegalArgumentException.
    throw LibraryUnreadableException(Reason.DAMAGED, e)
}

/** Null when it is not a list of any format. */
internal fun formatOf(text: String): Int? = try {
    json.parseToJsonElement(text).jsonObject["formatVersion"]?.jsonPrimitive?.int
} catch (_: IllegalArgumentException) {
    null
}

/** To [LISTS_VERSION]. */
private fun JsonObject.withLists(): JsonObject {
    val library = get("library")?.jsonObject ?: return this
    val schedules = library["schedules"]?.jsonArray.orEmpty().map { schedule ->
        val old = schedule.jsonObject
        val played = listOfNotNull(old["wallpaperId"]) - JsonNull
        JsonObject(old - "wallpaperId" + ("wallpaperIds" to JsonArray(played)))
    }
    return JsonObject(this + ("library" to JsonObject(library + ("schedules" to JsonArray(schedules)))))
}
