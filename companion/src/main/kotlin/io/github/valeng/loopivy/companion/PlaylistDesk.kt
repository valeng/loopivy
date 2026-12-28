package io.github.valeng.loopivy.companion

import io.github.valeng.loopivy.core.Playlist
import io.github.valeng.loopivy.core.rename
import io.github.valeng.loopivy.core.toggle
import java.io.IOException
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

private const val NO_ROOM = 507

/** What an id looks like: the TV makes a UUID, and the phone 32 digits. */
private val PlaylistId = Regex("[0-9a-zA-Z-]{1,64}")

/** The playlists on the TV. What changes something throws an IOException when it cannot be saved. */
interface TvPlaylists {
    val all: List<Playlist>

    val playingId: String?

    /** What to call the next one. */
    val newName: String

    /** Changes the playlist with the id of [playlist] as it is now, or adds that one, changed. */
    fun edit(playlist: Playlist, change: Playlist.() -> Playlist)

    fun play(playlistId: String)

    /** Its clips stay. */
    fun delete(playlistId: String)
}

/** The playlists for the phone. It sends one change at a time, so nothing that the TV changed meanwhile gets lost. */
internal class PlaylistDesk(private val playlists: TvPlaylists) {
    fun list(): HttpResponse {
        val all = playlists.all.map {
            JSONObject().put("id", it.id).put("name", it.name).put("clips", JSONArray(it.clipIds))
                .put("random", it.isRandom).put("playing", it.id == playlists.playingId)
        }
        return jsonResponse(JSONObject().put("newName", playlists.newName).put("playlists", JSONArray(all)))
    }

    /** Answers with an HTTP status. */
    fun order(text: String): Int = try {
        carryOut(JSONObject(text))
    } catch (_: JSONException) {
        BAD_REQUEST
    } catch (_: IOException) {
        NO_ROOM
    }

    private fun carryOut(order: JSONObject): Int {
        val id = order.getString("id")
        val known = playlists.all.find { it.id == id }
        val wanted = order.getString("do")
        // Only a clip can start a playlist. Anything else is about one that is gone.
        val playlist = if (wanted == "clip" && known == null) newPlaylist(id, order) else known
        if (playlist != null) carryOut(wanted, playlist, order)
        return if (playlist != null) OK else NOT_FOUND
    }

    private fun carryOut(wanted: String, playlist: Playlist, order: JSONObject) = when (wanted) {
        "play" -> playlists.play(playlist.id)
        "delete" -> playlists.delete(playlist.id)
        else -> playlists.edit(playlist) { changedBy(wanted, order) }
    }

    private fun Playlist.changedBy(wanted: String, order: JSONObject): Playlist = when (wanted) {
        "clip" -> toggle(order.getString("clip"))
        "random" -> copy(isRandom = order.getBoolean("random"))
        "name" -> rename(order.getString("name"))
        else -> throw JSONException("No order $wanted")
    }

    private fun newPlaylist(id: String, order: JSONObject): Playlist {
        val playlist = Playlist(id, "", emptyList()).rename(order.getString("name"))
        if (!PlaylistId.matches(id) || playlist.name.isEmpty()) throw JSONException("Not a playlist")
        return playlist
    }
}
