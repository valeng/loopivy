package io.github.valeng.loopivy.shares

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

private const val MB = 1_048_576
private const val SECOND = 1_000_000_000L

class MeasureSpeedTest {
    private var nanos = 0L

    /** Each part of a video of so many [parts] takes [nanosPerPart], and the first one [firstNanos] more. */
    private fun video(parts: Int, nanosPerPart: Long, firstNanos: Long = 0) = FarFile(ByteArray(parts * MB)).apply {
        beforeRead = { nanos += nanosPerPart + if (asked.size == 1) firstNanos else 0 }
    }

    private fun speedOf(video: SharedFile) = video.measureSpeed { nanos }

    @Test
    fun `the speed is what arrives in a second, without the time that the connection needs to open`() {
        assertEquals(8L * 10 * MB, speedOf(video(parts = 64, nanosPerPart = SECOND / 10, firstNanos = 5 * SECOND)))
    }

    @Test
    fun `32 MB in order are enough on a fast network`() {
        val video = video(parts = 64, nanosPerPart = SECOND / 1000)
        speedOf(video)
        assertEquals((0L..32).map { it * MB }, video.asked)
    }

    @Test
    fun `a slow network is not measured for longer than three seconds`() {
        val video = video(parts = 64, nanosPerPart = SECOND)
        assertEquals(8L * MB, speedOf(video))
        assertEquals(4, video.asked.size)
    }

    @Test
    fun `a short video is read more than once`() {
        val video = FarFile(ByteArray(2 * MB + 5)).apply { beforeRead = { nanos += SECOND / 20 } }
        speedOf(video)
        assertEquals(listOf(0L, 1, 2, 0, 1, 2).map { it * MB }, video.asked.take(6))
    }

    @Test
    fun `no time at all is very fast`() {
        assertEquals(32L * MB * 8 * SECOND, speedOf(video(parts = 2, nanosPerPart = 0)))
    }

    @Test
    fun `a video that does not come has no speed`() {
        val video = FarFile(ByteArray(MB)).apply { beforeRead = { throw ShareException(ShareProblem.NO_ANSWER) } }
        assertThrows(ShareException::class.java) { speedOf(video) }
    }
}
