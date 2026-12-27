package io.github.valeng.loopivy.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeLinkTest {
    @Test
    fun `every kind of link that YouTube shares leads to the same video`() {
        for (link in listOf(
            "https://www.youtube.com/watch?v=aqz-KE-bpKQ",
            " https://youtu.be/aqz-KE-bpKQ?si=abc&t=30 ",
            "http://youtube.com/watch?app=desktop&v=aqz-KE-bpKQ&list=PL1",
            "HTTPS://M.YOUTUBE.COM/watch?v=aqz-KE-bpKQ#t=5",
            "https://music.youtube.com/watch?v=aqz-KE-bpKQ",
            "https://www.youtube.com/shorts/aqz-KE-bpKQ?feature=share",
            "https://www.youtube.com/live/aqz-KE-bpKQ",
            "https://www.youtube.com/embed/aqz-KE-bpKQ/",
        )) {
            assertEquals(link, "https://www.youtube.com/watch?v=aqz-KE-bpKQ", youTubeAddressOf(link))
        }
    }

    @Test
    fun `anything else is no video on YouTube`() {
        for (text in listOf(
            "", "aqz-KE-bpKQ", "//youtu.be/aqz-KE-bpKQ", "not a link", "https://",
            "https://videos.example/watch?v=aqz-KE-bpKQ",
            "https://youtube.com.example/watch?v=aqz-KE-bpKQ", "https://notyoutube.com/watch?v=aqz-KE-bpKQ",
            "https://youtube.com@videos.example/watch?v=aqz-KE-bpKQ", "ftp://youtu.be/aqz-KE-bpKQ",
            "https://www.youtube.com/", "https://www.youtube.com/watch", "https://www.youtube.com/watch?v=short",
            "https://www.youtube.com/watch?v=aqz-KE-bpKQ1", "https://www.youtube.com/watch?vv=aqz-KE-bpKQ",
            "https://www.youtube.com/@channel", "https://www.youtube.com/playlist?list=PL1",
            "https://www.youtube.com/user/aqz-KE-bpKQ", "https://youtu.be/", "https://youtu.be/watch?v=aqz-KE-bpKQ",
            "https://www.youtube.com/watch?v=aqz KE-bpKQ", "https://youtu.be/aqz-KE-bpKQ/more/things",
        )) {
            assertNull(text, youTubeAddressOf(text))
        }
    }
}
