package io.github.valeng.loopivy.core

import kotlinx.serialization.json.Json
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
        assertEquals(1_388_283L, release.app.sizeBytes)
        assertEquals("$DOWNLOADS/v0.2.0/loopivy.apk", release.app.link.address)
        assertEquals("$DOWNLOADS/v0.2.0/loopivy.apk.sha256", release.app.checksum.address)
    }

    @Test
    fun `the part for YouTube links is the one for the processor, when the release has it`() {
        val part = """{"name":"loopivy-youtube-arm64-v8a.apk","size":17000000}"""
        val release = releaseIn(answer("v0.4.0", "$APK, $part"))!!

        val file = release.youTubePart("arm64-v8a")!!
        assertEquals(17_000_000L, file.sizeBytes)
        assertEquals("$DOWNLOADS/v0.4.0/loopivy-youtube-arm64-v8a.apk", file.link.address)
        assertEquals("$DOWNLOADS/v0.4.0/loopivy-youtube-arm64-v8a.apk.sha256", file.checksum.address)
        assertEquals(HASH, file.checksumIn("$HASH  loopivy-youtube-arm64-v8a.apk"))
        assertNull(file.checksumIn("$HASH  loopivy.apk"))
        assertNull(release.youTubePart("x86"))
    }

    @Test
    fun `an installed version has its own release`() {
        val address = "https://api.github.com/repos/valeng/loopivy/releases/tags/v0.4.0"
        assertEquals(address, releaseAddress(versionOf("0.4.0")!!))
    }

    @Test
    fun `what is new is the first sentence of each point in the release notes`() {
        val notes = """
            |Loopivy 0.8.0
            |- Not a point about what is new.
            |
            |## What is new
            |
            |### Added
            |- Playlists: several clips take turns. Choose “Playlists” under
            |  the clips.
            |- “Your clips” shows two rows
            |  of five,
            |  on 1.5 screens! “Storage” has them too.
            |
            |### Fixed
            |- A point without an end
            |
            |  and a paragraph below it.
            |- See [the **guide**](https://example.org/a_(b)) for `adb`. It is short.
            |
            |## Install
            |- Not this. Never.
        """.trimMargin()

        val expected = listOf(
            "Playlists: several clips take turns.",
            "“Your clips” shows two rows of five, on 1.5 screens!",
            "A point without an end",
            "See the guide for adb.",
        )
        assertEquals(expected, newsOf(notes))
        assertEquals(expected, newsOf(notes.replace("\n", "\r\n")))
    }

    @Test
    fun `what is new ends with the notes, and other notes have none`() {
        assertEquals(listOf("Only this."), newsOf("## What is new\n- Only this."))
        assertEquals(listOf("Is it?"), newsOf("## What is new\n- Is it? Yes, it is."))
        for (notes in listOf(
            "", "- A point.", "## What is newer\n- A point.", "## What is new", "## What is new\nText.",
        )) {
            assertEquals(notes, emptyList<String>(), newsOf(notes))
        }
    }

    @Test
    fun `a release without notes can still be installed`() {
        for (body in listOf("", ""","body":null""", ""","body":7""", ""","body":{}""")) {
            val release = releaseIn("""{"tag_name":"v0.2.0","assets":[$APK]$body}""")
            assertEquals(body, emptyList<String>(), release!!.news)
        }
    }

    private fun newsOf(notes: String): List<String> {
        val body = Json.encodeToString(notes)
        return releaseIn("""{"tag_name":"v0.2.0","body":$body,"assets":[$APK]}""")!!.news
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
        assertEquals(HASH, app.checksumIn("$HASH  loopivy.apk\n"))
        assertEquals(HASH, app.checksumIn("${HASH.uppercase()} *loopivy.apk"))
        assertEquals(HASH, app.checksumIn("${"0".repeat(64)}  other.apk\n$HASH  loopivy.apk\n"))
    }

    @Test
    fun `a checksum for something else, or a damaged one, is none`() {
        for (text in listOf(
            "", HASH, "$HASH  other.apk", "$HASH  loopivy.apk.old", "$HASH  loopivyXapk",
            "${HASH.drop(1)}  loopivy.apk",
            "a$HASH  loopivy.apk", "g${HASH.drop(1)}  loopivy.apk", "<html>Not found</html>",
        )) {
            assertNull(text, app.checksumIn(text))
        }
    }

    private val app = releaseIn(answer("v0.2.0", APK))!!.app

    private fun answer(tag: String, assets: String) = """{"id":1,"tag_name":"$tag","draft":false,"assets":[$assets]}"""

    private companion object {
        const val DOWNLOADS = "https://github.com/valeng/loopivy/releases/download"
        const val APK = """{"name":"loopivy.apk","size":1388283,"state":"uploaded"}"""
        const val HASH = "07177170a4b3e789afa2496f38de4b5983e5b6b5e3a09f3556e3a6fbb25cf28a"
    }
}
