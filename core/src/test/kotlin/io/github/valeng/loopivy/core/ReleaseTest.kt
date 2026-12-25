package io.github.valeng.loopivy.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseTest {
    @Test
    fun `the newest release is read from GitHub's answer`() {
        val release = releaseIn(answer("v0.2.0", """{"name":"loopivy.apk.sha256","size":78}, $APK"""))!!

        assertEquals("0.2.0", release.version.toString())
        assertEquals(1_388_283L, release.sizeBytes)
        assertEquals("https://github.com/valeng/loopivy/releases/download/v0.2.0/loopivy.apk", release.apk.address)
        assertEquals(
            "https://github.com/valeng/loopivy/releases/download/v0.2.0/loopivy.apk.sha256",
            release.checksum.address,
        )
    }

    @Test
    fun `an answer without a usable release gives none`() {
        for (text in listOf(
            "", "nonsense", "[]", "{}", """{"tag_name":"v0.2.0"}""", """{"tag_name":7,"assets":[$APK]}""",
            """{"tag_name":{},"assets":[$APK]}""", """{"tag_name":"v0.2.0","assets":{}}""",
            answer("v0.2.0", ""), answer("v0.2.0", """{"name":"other.apk","size":5}"""),
            answer("v0.2.0", """{"name":"loopivy.apk"}"""), answer("v0.2.0", """{"name":"loopivy.apk","size":"big"}"""),
            answer("v0.2.0", """{"name":"loopivy.apk","size":0}"""), answer("latest", APK), answer("0.2.0", APK),
            answer("v0.2.0/../../other", APK),
        )) {
            assertNull(text, releaseIn(text))
        }
    }

    @Test
    fun `versions compare number by number`() {
        val sorted = listOf("0.1.1", "0.1.2", "0.1.10", "0.2.0", "0.10.0", "1.0.0", "10.0.0").map { versionOf(it)!! }

        assertEquals(sorted, sorted.shuffled().sorted())
        assertEquals(0, versionOf("0.2.0")!!.compareTo(versionOf("0.2.0")!!))
        assertTrue(versionOf("0.2.0")!! > versionOf("0.1.9")!!)
        assertFalse(versionOf("0.2.0")!! > versionOf("0.2.0")!!)
    }

    @Test
    fun `anything but three whole numbers is no version`() {
        for (text in listOf(
            "", "1", "1.2", "1.2.3.4", "1.2.x", "1.2.3-beta", "v1.2.3", " 1.2.3", "1..3", "1.2.99999999999",
        )) {
            assertNull(text, versionOf(text))
        }
    }

    @Test
    fun `the checksum is the one for the APK, as sha256sum writes it`() {
        assertEquals(HASH, checksumIn("$HASH  loopivy.apk\n"))
        assertEquals(HASH, checksumIn("${HASH.uppercase()} *loopivy.apk"))
        assertEquals(HASH, checksumIn("${"0".repeat(64)}  other.apk\n$HASH  loopivy.apk\n"))
    }

    @Test
    fun `a checksum for something else, or a damaged one, is none`() {
        for (text in listOf(
            "", HASH, "$HASH  other.apk", "$HASH  loopivy.apk.old", "${HASH.drop(1)}  loopivy.apk",
            "a$HASH  loopivy.apk", "g${HASH.drop(1)}  loopivy.apk", "<html>Not found</html>",
        )) {
            assertNull(text, checksumIn(text))
        }
    }

    private fun answer(tag: String, assets: String) = """{"id":1,"tag_name":"$tag","draft":false,"assets":[$assets]}"""

    private companion object {
        const val APK = """{"name":"loopivy.apk","size":1388283,"state":"uploaded"}"""
        const val HASH = "07177170a4b3e789afa2496f38de4b5983e5b6b5e3a09f3556e3a6fbb25cf28a"
    }
}
