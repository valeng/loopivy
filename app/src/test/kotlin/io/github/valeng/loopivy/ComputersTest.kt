package io.github.valeng.loopivy

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.shares.FoundComputer
import io.github.valeng.loopivy.shares.SignIn
import java.security.KeyStoreException
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

private val ANNA = SignIn("HOME\\anna", "Sommar 26!ä")

@RunWith(AndroidJUnit4::class)
class ComputersTest {
    private val memory = ApplicationProvider.getApplicationContext<LoopivyApp>()
        .getSharedPreferences("computers-test", Context.MODE_PRIVATE)

    private var neighbours = emptyList<FoundComputer>()

    private fun computers(key: () -> SecretKey = { testKey(1) }) =
        Computers(memory, Vault(key), { neighbours }) { _, _ -> error("No network in this test") }

    @Test
    fun `remembers a computer and the sign-in, and nobody can read them in the file`() {
        computers().remember(NAS, ANNA)

        val again = computers()
        assertEquals(listOf(NAS), again.known)
        assertEquals("HOME\\anna", again.signInFor(NAS)?.user)
        assertEquals("Sommar 26!ä", again.signInFor(NAS)?.password)
        val stored = memory.all.toString()
        assertFalse(stored, "anna" in stored || "Sommar" in stored)
    }

    @Test
    fun `the same sign-in never looks the same twice`() {
        computers().remember(NAS, ANNA)
        val first = memory.all.toString()
        computers().remember(NAS, ANNA)

        assertNotEquals(first, memory.all.toString())
    }

    @Test
    fun `a guest needs no sign-in`() {
        computers().remember(NAS, signIn = null)

        assertEquals(listOf(NAS), computers().known)
        assertNull(computers().signInFor(NAS))
    }

    @Test
    fun `forgets everything about a computer`() {
        val computers = computers()
        computers.remember(NAS, ANNA)
        computers.remember("attic", signIn = null)
        assertEquals(listOf("attic", NAS), computers.known)

        computers.forget(NAS)
        assertEquals(listOf("attic"), computers.known)
        assertEquals(setOf("attic"), memory.all.keys)
    }

    @Test
    fun `lists the computers that it knows, then the ones that it finds, by name`() {
        val computers = computers()
        computers.remember("old.local", signIn = null)
        neighbours = listOf(FoundComputer("nas", NAS, "192.168.1.5"), FoundComputer("LAPTOP", "10.0.0.2", "10.0.0.2"))
        computers.look()

        val listed = listOf("old.local" to "old.local", "10.0.0.2" to "LAPTOP", NAS to "nas")
        assertEquals(listed, computers.listed.toList())
        assertEquals("finding is not opening", listOf("old.local"), computers.known)
    }

    @Test
    fun `a known computer is there once, with its name, also when it is known by its number`() {
        val computers = computers()
        computers.remember("192.168.1.5", ANNA)
        neighbours = listOf(FoundComputer("Attic", NAS, "192.168.1.5"))
        computers.look()
        assertEquals(mapOf("192.168.1.5" to "Attic"), computers.listed)

        computers.forget("192.168.1.5")
        assertEquals(mapOf(NAS to "Attic"), computers.listed)
        computers.remember(NAS, ANNA)
        assertEquals(mapOf(NAS to "Attic"), computers.listed)
    }

    /** A question or an answer can get lost, and the remote can be on that computer. */
    @Test
    fun `one that misses a question stays in its place, and a number can go to another computer`() {
        val computers = computers()
        neighbours = listOf(FoundComputer("B", "10.0.0.2", "10.0.0.2"), FoundComputer("C", NAS, "10.0.0.3"))
        computers.look()
        neighbours = listOf(FoundComputer("A", "10.0.0.4", "10.0.0.4"), FoundComputer("New", "10.0.0.2", "10.0.0.2"))
        computers.look()

        assertEquals(listOf("10.0.0.2" to "New", NAS to "C", "10.0.0.4" to "A"), computers.listed.toList())
    }

    @Test
    fun `asks for the sign-in again when the key is gone or the TV has none`() {
        computers().remember(NAS, ANNA)
        assertNull(computers { testKey(2) }.signInFor(NAS))

        val withoutKeys = computers { throw KeyStoreException("Not on this box") }
        withoutKeys.remember(NAS, ANNA)
        assertEquals(listOf(NAS), withoutKeys.known)
        assertNull(withoutKeys.signInFor(NAS))
        assertEquals("nothing is stored in the open", "", memory.getString(NAS, null))
    }
}

internal fun testKey(seed: Byte): SecretKey = SecretKeySpec(ByteArray(32) { seed }, "AES")
