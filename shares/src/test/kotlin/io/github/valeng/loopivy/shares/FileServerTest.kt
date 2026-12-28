package io.github.valeng.loopivy.shares

import io.github.valeng.loopivy.core.FolderEntry
import java.io.File
import java.net.ServerSocket
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test

private val ROOT = File("")

class FileServerTest {
    @get:Rule
    val samba = TestServer()

    private fun problemOf(action: () -> Unit) = assertThrows(ShareException::class.java) { action() }.problem

    @Test
    fun `a guest sees the shared folders, without the hidden ones`() {
        val folders = samba.server().use { it.entriesIn(ROOT) }

        assertEquals(setOf(folder("Films"), folder("Family")), folders.toSet())
    }

    @Test
    fun `a folder shows its folders and its files with their sizes`() {
        File(samba.films, "Sea/Ä calm & blue day").mkdirs()
        File(samba.films, "Sea/Wave 🌊.mp4").writeBytes(ByteArray(1_234))

        val sea = samba.server().use { it.entriesIn(File("Films/Sea")) }

        val video = FolderEntry(File("Films/Sea/Wave 🌊.mp4"), isFolder = false, sizeBytes = 1_234)
        assertEquals(setOf(folder("Films/Sea/Ä calm & blue day"), video), sea.toSet())
    }

    @Test
    fun `a file arrives as it is`() {
        val bytes = Random(1).nextBytes(3_000_001)
        File(samba.films, "Sea").mkdir()
        File(samba.films, "Sea/Wave.mp4").writeBytes(bytes)

        val arrived = samba.server().use { server -> server.open(File("Films/Sea/Wave.mp4")).use { it.readBytes() } }

        assertArrayEquals(bytes, arrived)
    }

    @Test
    fun `a private folder asks a guest to sign in`() {
        samba.server().use { server ->
            assertEquals(ShareProblem.SIGN_IN_NEEDED, problemOf { server.entriesIn(File("Family")) })
        }
    }

    @Test
    fun `a private folder opens for who has signed in`() {
        File(samba.family, "Wave.mp4").writeText("waves")

        samba.server(samba.signIn).use { server ->
            assertEquals(listOf(FolderEntry(File("Family/Wave.mp4"), false, 5)), server.entriesIn(File("Family")))
            assertEquals("waves", server.open(File("Family/Wave.mp4")).use { it.reader().readText() })
        }
    }

    @Test
    fun `a wrong password is refused`() {
        samba.server(SignIn(samba.signIn.user, "wrong")).use { server ->
            assertEquals(ShareProblem.WRONG_SIGN_IN, problemOf { server.entriesIn(ROOT) })
        }
    }

    @Test
    fun `what is not there any more is gone`() {
        samba.server().use { server ->
            assertEquals(ShareProblem.GONE, problemOf { server.entriesIn(File("Films/Gone")) })
            assertEquals(ShareProblem.GONE, problemOf { server.entriesIn(File("Gone")) })
            assertEquals(ShareProblem.GONE, problemOf { server.open(File("Films/Gone.mp4")) })
        }
    }

    @Test
    fun `a server that is off gives no answer`() {
        val port = ServerSocket(0).use { it.localPort }

        FileServer("127.0.0.1", signIn = null, port).use { server ->
            assertEquals(ShareProblem.NO_ANSWER, problemOf { server.entriesIn(ROOT) })
        }
    }

    @Test
    fun `a computer outside the home network is not asked at all`() {
        FileServer("203.0.113.7", signIn = null).use { server ->
            assertEquals(ShareProblem.NOT_AT_HOME, problemOf { server.entriesIn(ROOT) })
        }
    }

    @Test
    fun `a name that nobody has gives no answer`() {
        FileServer("nobody.invalid", signIn = null).use { server ->
            assertEquals(ShareProblem.NO_ANSWER, problemOf { server.entriesIn(ROOT) })
        }
    }

    @Test
    fun `a server that comes back is used again`() {
        samba.server().use { server ->
            server.entriesIn(ROOT)
            samba.stop()
            assertEquals(ShareProblem.NO_ANSWER, problemOf { server.entriesIn(ROOT) })
            samba.start()

            assertEquals(2, server.entriesIn(ROOT).size)
        }
    }

    private fun folder(path: String) = FolderEntry(File(path), isFolder = true, sizeBytes = 0)
}
