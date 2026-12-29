package io.github.valeng.loopivy.companion

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.core.Playlist
import java.io.IOException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
internal class PlaylistDeskTest : PhonePageFixture() {
    private val evening = Playlist("a-1", "Evening", listOf("sea", "alps"))
    private val playlists get() = library.playlists

    @Test
    fun `the phone sees the playlists, which one plays, and a name for the next one`() {
        playlists.all = listOf(evening, Playlist("b-2", "Mix", emptyList(), isRandom = true))
        playlists.playingId = "a-1"
        playlists.chosenId = "b-2"

        val expected = """{"newName":"Playlist 1","playlists":[
            {"id":"a-1","name":"Evening","clips":["sea","alps"],"random":false,"playing":true,"chosen":false},
            {"id":"b-2","name":"Mix","clips":[],"random":true,"playing":false,"chosen":true}]}"""
        val answer = request("GET", "playlists", session = connect())
        assertEquals(JSONObject(expected).toString(), JSONObject(answer.text).toString())
    }

    @Test
    fun `a new playlist starts with its first clip, and more go in and out`() {
        val session = connect()
        assertEquals(200, order(session, """{"id":"c-3","do":"clip","clip":"sea","name":"  New "}"""))
        assertEquals(200, order(session, """{"id":"c-3","do":"clip","clip":"alps","name":"ignored"}"""))
        assertEquals(200, order(session, """{"id":"c-3","do":"clip","clip":"sea","name":"ignored"}"""))
        assertEquals(listOf(Playlist("c-3", "New", listOf("alps"))), playlists.all)
    }

    @Test
    fun `the phone changes the order and the name, makes it the wallpaper and deletes it`() {
        playlists.all = listOf(evening)
        val session = connect()

        assertEquals(200, order(session, """{"id":"a-1","do":"random","random":true}"""))
        assertEquals(200, order(session, """{"id":"a-1","do":"name","name":"Late"}"""))
        assertEquals(listOf(evening.copy(name = "Late", isRandom = true)), playlists.all)

        assertEquals(200, order(session, """{"id":"a-1","do":"play"}"""))
        assertEquals("a-1", playlists.chosenId)

        assertEquals(200, order(session, """{"id":"a-1","do":"delete"}"""))
        assertEquals(emptyList<Playlist>(), playlists.all)
    }

    @Test
    fun `a playlist that was deleted on the TV does not come back empty`() {
        val session = connect()
        for (change in listOf(""""do":"random","random":true""", """"do":"name","name":"x"""", """"do":"play"""")) {
            assertEquals(change, 404, order(session, """{"id":"a-1",$change}"""))
        }
        assertEquals(emptyList<Playlist>(), playlists.all)
        assertEquals(null, playlists.chosenId)
    }

    @Test
    fun `what does not come from our page changes nothing`() {
        playlists.all = listOf(evening)
        val session = connect()
        val wrong = listOf(
            "nonsense", "{}", """{"id":"a-1"}""", """{"id":"a-1","do":"other"}""", """{"id":"a-1","do":"clip"}""",
            """{"id":"../x","do":"clip","clip":"sea","name":"x"}""", """{"id":"new","do":"clip","clip":"sea"}""",
            """{"id":"","do":"clip","clip":"sea","name":"x"}""", """{"id":"new","do":"clip","clip":"sea","name":" "}""",
        )
        for (text in wrong) assertEquals(text, 400, order(session, text))
        assertEquals("another phone", 403, order("wrong", """{"id":"a-1","do":"delete"}"""))
        assertEquals(403, request("GET", "playlists", session = "wrong").status)
        assertEquals(listOf(evening), playlists.all)
    }

    @Test
    fun `the phone hears when the TV cannot save a change`() {
        playlists.refuse = IOException("full")
        assertEquals(507, order(connect(), """{"id":"c-3","do":"clip","clip":"sea","name":"New"}"""))
    }

    private fun order(session: String, text: String) =
        request("POST", "playlist", session = session, body = text.toByteArray()).status
}
