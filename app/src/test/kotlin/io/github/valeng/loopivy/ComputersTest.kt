package io.github.valeng.loopivy

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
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

private const val NAS = "nas.local"
private val ANNA = SignIn("HOME\\anna", "Sommar 26!ä")

@RunWith(AndroidJUnit4::class)
class ComputersTest {
    private val memory = ApplicationProvider.getApplicationContext<LoopivyApp>()
        .getSharedPreferences("computers-test", Context.MODE_PRIVATE)

    private fun computers(key: () -> SecretKey = { testKey(1) }) =
        Computers(memory, Vault(key)) { _, _ -> error("No network in this test") }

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
