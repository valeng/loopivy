package io.github.valeng.loopivy.companion

import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The page encrypts with its own script, because browsers keep theirs for pages with https. The TV uses Android's. */
@RunWith(AndroidJUnit4::class)
class SealedTextTest {
    private val key = newKey()

    @Test
    fun `the TV reads what the page encrypts, whatever its length`() {
        val texts = (0..70).map { "Mökki 🌊 ${"x".repeat(it)}" } + "" + "0123456789abcdef" + "ä".repeat(2_000)

        assertEquals(texts, sealOnPage(texts, key).map { openSealed(it, key) })
        repeat(20) {
            val other = newKey()
            assertEquals("secret", openSealed(sealOnPage(listOf("secret"), other).single(), other))
        }
    }

    @Test
    fun `without the key, or with a changed letter, nothing can be read`() {
        val sealed = sealOnPage(listOf("secret"), key).single()

        assertNull(openSealed(sealed, newKey()))
        for (place in sealed.trimEnd('=').indices) {
            val changed = if (sealed[place] == 'A') 'Q' else 'A'
            assertNull("$place", openSealed(sealed.replaceRange(place, place + 1, "$changed"), key))
        }
        for (text in listOf("", "secret", "c2VjcmV0", sealed.dropLast(4), "ä", "=")) {
            assertNull(text, openSealed(text, key))
        }
    }

    @Test
    fun `the same text looks different each time`() {
        val (one, other) = sealOnPage(listOf("secret", "secret"), key)
        assertNotEquals(one.take(16), other.take(16))
        assertNotEquals(one.drop(16), other.drop(16))
    }

    @Test
    fun `every key is new, and short enough for a QR code that a phone reads from the sofa`() {
        val keys = List(50) { newKey() }
        assertEquals(50, keys.toSet().size)
        for (one in keys) assertTrue(one, Regex("[A-Za-z0-9_-]{22}").matches(one))
        val address = "http://192.168.100.100:45678/#ABCD2345.$key"
        assertEquals("squares in a row", 33, QrCode(address).size)
    }
}

private const val SCRIPT = "src/main/res/raw/cipher_script.js"

/** Loads the script like a page does, then encrypts each text that comes in. */
private const val SEAL = """
    const vm = require('vm'), fs = require('fs');
    vm.runInThisContext(fs.readFileSync(process.argv[1], 'utf8'));
    const { texts, key } = JSON.parse(fs.readFileSync(0, 'utf8'));
    console.log(JSON.stringify(texts.map((text) => vm.runInThisContext('seal')(text, key))));
"""

/** What the script of the page makes of [texts], in Node. */
internal fun sealOnPage(texts: List<String>, key: String): List<String> {
    val node = ProcessBuilder("node", "-e", SEAL, SCRIPT).redirectError(ProcessBuilder.Redirect.INHERIT).start()
    node.outputStream.use { it.write("""{"texts":${JSONArray(texts)},"key":"$key"}""".toByteArray()) }
    val sealed = JSONArray(node.inputStream.use { String(it.readBytes()) })
    assertTrue("Node ended", node.waitFor(30, TimeUnit.SECONDS) && node.exitValue() == 0)
    return List(sealed.length(), sealed::getString)
}
