package io.github.valeng.loopivy.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IncomingVideoTest {
    @Test
    fun `MP4 and QuickTime files are recognised by their first box`() {
        for (box in listOf("ftyp", "moov", "mdat", "wide", "free", "skip")) {
            assertTrue(box, startsLikeVideo(byteArrayOf(0, 0, 0, 24) + box.toByteArray()))
        }
    }

    @Test
    fun `Matroska and WebM files are recognised`() {
        assertTrue(startsLikeVideo(byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte(), 1)))
    }

    @Test
    fun `a transport stream needs a marker at the start of two packets`() {
        val stream = ByteArray(VIDEO_START_BYTES)
        assertFalse(startsLikeVideo(stream))

        stream[0] = 0x47
        assertFalse(startsLikeVideo(stream))
        assertFalse(startsLikeVideo(byteArrayOf(0x47)))

        stream[188] = 0x47
        assertTrue(startsLikeVideo(stream))

        stream[0] = 0
        assertFalse(startsLikeVideo(stream))
    }

    @Test
    fun `pictures, web pages, installers and nothing at all are refused`() {
        val pngStart = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        assertFalse(startsLikeVideo(pngStart))
        assertFalse(startsLikeVideo("<!DOCTYPE html>".toByteArray()))
        assertFalse(startsLikeVideo(byteArrayOf(0x50, 0x4B, 3, 4, 0, 0, 0, 0)))
        assertFalse(startsLikeVideo("ftyp".toByteArray()))
        assertFalse(startsLikeVideo(ByteArray(0)))
    }

    @Test
    fun `a clip is named after its file, without the folder and the ending`() {
        assertEquals("beach", clipNameOf("beach.mp4"))
        assertEquals("beach.day 2", clipNameOf("beach.day 2.mov"))
        assertEquals("beach", clipNameOf("C:\\videos\\beach.mp4"))
        assertEquals("beach", clipNameOf("/sdcard/beach.mp4"))
        assertEquals("ranta-aalto 🌊", clipNameOf("ranta-aalto 🌊.mp4"))
        assertEquals("beach", clipNameOf("beach"))
    }

    @Test
    fun `characters that would break the list are dropped`() {
        assertEquals("two lines", clipNameOf(" two\n lines\u0000 .mp4"))
    }

    @Test
    fun `a long name is cut without splitting a character`() {
        assertEquals("a".repeat(100), clipNameOf("a".repeat(300) + ".mp4"))
        assertEquals("a".repeat(99), clipNameOf("a".repeat(99) + "🌊.mp4"))
        assertEquals("a".repeat(98) + "🌊", clipNameOf("a".repeat(98) + "🌊.mp4"))
    }

    @Test
    fun `a trimmed clip is named after the part that is kept`() {
        assertEquals("beach 0:04–1:05", trimmedNameOf("beach", 4_999_999, 65_000_000))
        assertEquals("beach 61:00–61:09", trimmedNameOf("beach", 3_660_000_000, 3_669_000_000))
        assertEquals("the times of the clip before mean nothing any more", "beach 0:01–0:03",
            trimmedNameOf("beach 0:04–1:05", 1_000_000, 3_000_000))
        assertEquals("a".repeat(90) + " 0:00–0:09", trimmedNameOf("a".repeat(100), 0, 9_000_000))
    }

    @Test
    fun `nothing is made up for a file without a name`() {
        assertEquals("", clipNameOf(""))
        assertEquals("", clipNameOf("videos/"))
        assertEquals(".mp4", clipNameOf("\u0007.mp4"))
    }

    @Test
    fun `a long name loses its middle in a narrow place, and never half an emoji`() {
        assertEquals("Waterfall", shortNameOf("Waterfall"))
        assertEquals("a".repeat(24), shortNameOf("a".repeat(24)))
        assertEquals("a".repeat(12) + "…" + "b".repeat(11), shortNameOf("a".repeat(13) + "b".repeat(12)))
        assertEquals("Big Buck Bun…K 0:59–1:10", shortNameOf("Big Buck Bunny 60fps 4K 0:59–1:10"))
        assertEquals("a".repeat(11) + "…" + "b".repeat(11), shortNameOf("a".repeat(11) + "🌊" + "b".repeat(12)))
        assertEquals("a".repeat(12) + "…" + "b".repeat(10), shortNameOf("a".repeat(13) + "🌊" + "b".repeat(10)))
    }

    @Test
    fun `a smaller version says so, and a long name stays within the limit`() {
        assertEquals("Beach (small)", smallNameOf("Beach"))
        val long = smallNameOf("x".repeat(100))
        assertEquals(100, long.length)
        assertTrue(long.endsWith("x (small)"))
    }
}
