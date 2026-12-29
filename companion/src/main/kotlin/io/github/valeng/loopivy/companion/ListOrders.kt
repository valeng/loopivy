package io.github.valeng.loopivy.companion

import java.io.IOException
import org.json.JSONException
import org.json.JSONObject

private const val NO_ROOM = 507

/** What an id looks like: the TV makes a UUID, and the phone 32 digits. */
private val ListId = Regex("[0-9a-zA-Z-]{1,64}")

/**
 * Has [carryOut] make one change to a list on the TV, and answers with an HTTP status. It throws a JSONException for
 * what is not from our page, and an IOException when the change cannot be saved.
 */
internal fun orderIn(text: String, carryOut: (JSONObject) -> Int): Int = try {
    carryOut(JSONObject(text))
} catch (_: JSONException) {
    BAD_REQUEST
} catch (_: IOException) {
    NO_ROOM
}

/** An id that the TV is about to save. */
internal fun JSONObject.newId(name: String): String =
    getString(name).also { if (!ListId.matches(it)) throw JSONException("Not an id") }
