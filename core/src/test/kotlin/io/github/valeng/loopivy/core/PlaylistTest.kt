package io.github.valeng.loopivy.core

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistTest {
    private val inOrder = Playlist("p", "Evening", listOf("a", "b", "c"))
    private val atRandom = inOrder.copy(isRandom = true)

    @Test
    fun `in order plays from the first to the last, then starts again`() {
        assertEquals(listOf("a", "b", "c", "a", "b", "c", "a"), inOrder.play(7))
    }

    @Test
    fun `at random plays every clip once before any repeats`() {
        for (seed in 0..50) {
            for (round in atRandom.play(30, Random(seed)).chunked(3)) assertEquals(setOf("a", "b", "c"), round.toSet())
        }
    }

    @Test
    fun `at random never plays the same clip twice in a row`() {
        for (seed in 0..50) {
            for ((one, next) in atRandom.play(30, Random(seed)).zipWithNext()) assertNotEquals("seed $seed", one, next)
        }
    }

    @Test
    fun `at random starts with any clip and mixes every round again`() {
        val rounds = (0..50).flatMap { atRandom.play(30, Random(it)).chunked(3) }
        assertEquals("every possible order", 6, rounds.toSet().size)
        assertEquals(setOf("a", "b", "c"), (0..50).map { atRandom.play(1, Random(it)).single() }.toSet())
    }

    @Test
    fun `a single clip repeats`() {
        val single = Playlist("p", "One", listOf("a"))
        assertEquals(listOf("a", "a", "a"), single.play(3))
        assertEquals(listOf("a", "a", "a"), single.copy(isRandom = true).play(3))
    }

    @Test
    fun `an empty playlist plays nothing, also when it had clips before`() {
        assertNull(inOrder.copy(clipIds = emptyList()).next(null))
        assertNull(inOrder.copy(clipIds = emptyList()).next(Round("p", listOf("a"))))
    }

    @Test
    fun `clips added or removed in the middle of a round do not repeat the ones that played`() {
        val afterB = Round("p", listOf("a", "b"))
        assertEquals("a new clip gets its turn", "c", inOrder.copy(clipIds = listOf("a", "b", "c", "d")).nextId(afterB))
        assertEquals("the one that plays was removed", "c", inOrder.copy(clipIds = listOf("a", "c")).nextId(afterB))
        assertEquals("nothing is left", "a", inOrder.copy(clipIds = listOf("a", "b")).nextId(afterB))
    }

    @Test
    fun `another playlist starts its own round`() {
        assertEquals(Round("p", listOf("a")), inOrder.next(Round("other", listOf("a", "b"))))
    }

    @Test
    fun `the clip that plays now is the newest in the round`() {
        assertEquals("b", Round("p", listOf("a", "b")).nowId)
        assertTrue(atRandom.next(null)!!.nowId in atRandom.clipIds)
    }

    @Test
    fun `a clip goes in at the end, and out from anywhere`() {
        assertEquals(listOf("a", "b", "c", "d"), inOrder.toggle("d").clipIds)
        assertEquals(listOf("b", "c", "a"), inOrder.toggle("a").toggle("a").clipIds)
    }

    @Test
    fun `a name is short enough for the title, and never empty`() {
        assertEquals("Late", inOrder.rename("  Late ").name)
        assertEquals("Evening", inOrder.rename("   ").name)
        assertEquals("x".repeat(40), inOrder.rename("x".repeat(41)).name)
    }

    @Test
    fun `a new playlist gets the first name that is free`() {
        val library = Library(playlists = listOf(inOrder.copy(name = "List 1"), atRandom.copy(name = "List 3")))
        assertEquals("List 2", library.newPlaylistName { "List $it" })
        assertEquals("List 1", Library().newPlaylistName { "List $it" })
    }

    private fun Playlist.nextId(round: Round) = next(round)?.nowId

    private fun Playlist.play(count: Int, random: Random = Random(1)): List<String> =
        generateSequence(next(null, random)) { next(it, random) }.take(count).map(Round::nowId).toList()
}
