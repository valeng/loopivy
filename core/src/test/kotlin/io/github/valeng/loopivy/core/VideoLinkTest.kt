package io.github.valeng.loopivy.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoLinkTest {
    @Test
    fun `a pasted link is used as it is, without the spaces around it`() {
        val link = videoLinkOf(" \n https://videos.example:8443/a/sea.mp4?key=a%2Fb&x=1 \n")!!

        assertEquals("https://videos.example:8443/a/sea.mp4?key=a%2Fb&x=1", link.address)
        assertEquals("sea", link.name)
    }

    @Test
    fun `the clip is named after the file, not after the rest of the link`() {
        assertEquals("Mökki 100% aalto", nameIn("https://videos.example/M%C3%B6kki%20100%25%20aalto.mp4"))
        assertEquals("sea", nameIn("HTTPS://videos.example/sea.mp4#t=10"))
        assertEquals("", nameIn("https://videos.example"))
        assertEquals("", nameIn("https://videos.example/clips/"))
    }

    @Test
    fun `only a whole https link will do`() {
        for (text in listOf(
            "", "sea.mp4", "videos.example/sea.mp4", "http://videos.example/sea.mp4", "ftp://videos.example/sea.mp4",
            "file:///data/sea.mp4", "https:", "https:///sea.mp4", "https://videos.example/a b.mp4", "https://%%%/",
            "https://name:secret@videos.example/sea.mp4", "look: https://videos.example/sea.mp4",
        )) {
            assertNull(text, videoLinkOf(text))
        }
    }

    @Test
    fun `a website can send the TV on, but only to another https link`() {
        val link = videoLinkOf("https://videos.example/a/sea.mp4")!!

        assertEquals("https://videos.example/b/1.mp4", link.redirectedTo("../b/1.mp4")?.address)
        assertEquals("https://cdn.example/1?k=2", link.redirectedTo("https://cdn.example/1?k=2")?.address)
        assertNull(link.redirectedTo("http://videos.example/sea.mp4"))
        assertNull(link.redirectedTo("file:///data/sea.mp4"))
        assertNull(link.redirectedTo("https://%%%/"))
    }

    private fun nameIn(link: String) = videoLinkOf(link)?.name
}
