package io.github.valeng.loopivy.core

import io.github.valeng.loopivy.core.LibraryUnreadableException.Reason
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Any change to what is stored, an added field included, needs the next number, a migration and a sample in
 * `src/test/resources/library`. An app that does not know a field must not write the file back without it.
 */
private const val FORMAT_VERSION = 1

@Serializable
private class LibraryDocument(private val formatVersion: Int, val library: Library)

private val json = Json { encodeDefaults = true }

internal fun encodeLibrary(library: Library): String =
    json.encodeToString(LibraryDocument(FORMAT_VERSION, library))

internal fun decodeLibrary(text: String): Library = try {
    val root = json.parseToJsonElement(text).jsonObject
    val version = requireNotNull(root["formatVersion"]) { "No format version" }.jsonPrimitive.int
    if (version > FORMAT_VERSION) throw LibraryUnreadableException(Reason.NEWER_FORMAT)
    require(version == FORMAT_VERSION) { "Unknown format version $version" }
    json.decodeFromJsonElement<LibraryDocument>(root).library
} catch (e: IllegalArgumentException) {
    // Covers wrong JSON too: SerializationException is an IllegalArgumentException.
    throw LibraryUnreadableException(Reason.DAMAGED, e)
}
