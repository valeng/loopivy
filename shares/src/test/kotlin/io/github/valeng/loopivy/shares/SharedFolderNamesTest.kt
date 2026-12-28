package io.github.valeng.loopivy.shares

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** What a real server answers is tested with a real one. This is about one that answers nonsense. */
class SharedFolderNamesTest {
    private val oneFolder = (
        "01000000 01000000 00000200 01000000 04000200 01000000 08000200 00000000 0c000200" +
            "03000000 00000000 03000000 41004200 00000000 01000000 00000000 01000000 00000000"
        ).replace(" ", "").hexToByteArray()

    @Test
    fun `reads the name of a folder`() {
        assertEquals(listOf("AB"), folderNamesIn(oneFolder))
    }

    @Test
    fun `an answer that ends too early is an error, wherever it ends`() {
        (0 until oneFolder.size step 4).forEach { length ->
            assertThrows("$length", IOException::class.java) { folderNamesIn(oneFolder.copyOf(length)) }
        }
    }

    @Test
    fun `an impossible number of folders is an error`() {
        listOf("ffffffff", "ffffff7f").forEach { count ->
            val answer = oneFolder.copyOf()
            count.hexToByteArray().copyInto(answer, destinationOffset = 12)

            assertThrows(count, IOException::class.java) { folderNamesIn(answer) }
        }
    }
}
