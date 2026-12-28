package io.github.valeng.loopivy.shares

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Windows 11 signs every message, and careful owners also encrypt them. */
class StrictServerTest {
    @get:Rule
    val samba = TestServer("server signing = mandatory\nsmb encrypt = required\nserver min protocol = SMB3")

    @Test
    fun `a server that signs and encrypts everything can be read`() {
        File(samba.family, "Wave.mp4").writeText("waves")

        samba.server(samba.signIn).use { server ->
            assertEquals(setOf("Films", "Family"), server.entriesIn(File("")).map { it.file.name }.toSet())
            assertEquals("waves", server.open(File("Family/Wave.mp4")).use { it.reader().readText() })
        }
    }
}

/** The names no longer fit into one message. */
class LargeServerTest {
    private val names = (1..150).map { "A shared folder with a long name $it" }

    @get:Rule
    val samba = TestServer(moreShares = names.joinToString("\n") { "[$it]\npath = /tmp\ncomment = Number $it" })

    @Test
    fun `a server can share many folders`() {
        val found = samba.server().use { it.entriesIn(File("")) }.map { it.file.name }

        assertEquals((names + listOf("Films", "Family")).toSet(), found.toSet())
    }
}
