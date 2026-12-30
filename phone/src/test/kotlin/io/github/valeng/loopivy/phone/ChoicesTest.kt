package io.github.valeng.loopivy.phone

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.phonelink.Refusal
import io.github.valeng.loopivy.phonelink.Report
import io.github.valeng.loopivy.phonelink.SealKey
import io.github.valeng.loopivy.phonelink.Wish
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChoicesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var file: File
    private lateinit var choices: Choices
    private val memory get() = choices.memory

    @Before
    fun open() {
        file = File(folder.root, "sharing.json")
        choices = Choices(file)
    }

    private fun add(uri: String, isFolder: Boolean = false): Choice {
        choices.add(uri, "Name of $uri", isFolder)
        return memory.choices.last { it.uri == uri }
    }

    @Test
    fun `everything is still there after a restart`() {
        val key = SealKey.random()
        choices.link(key)
        add("a")
        add("films", isFolder = true)
        choices.heard(Report(taken = setOf(memory.choices.first().id)))
        val before = memory

        assertEquals(before, Choices(file).memory)
        assertEquals(key.letters, before.key)
        assertTrue(before.isOn)
    }

    @Test
    fun `a damaged file does not keep the app from starting`() {
        file.writeText("{ no")

        assertEquals(emptyList<Choice>(), Choices(file).memory.choices)
    }

    @Test
    fun `the phone keeps its id, also with another TV`() {
        val phone = memory.phone
        choices.link(SealKey.random())
        choices.forgetTv()

        assertEquals(phone, Choices(file).memory.phone)
        assertNull(memory.key)
        assertFalse(memory.isOn)
        assertNotEquals(phone, Choices(File(folder.root, "other phone")).memory.phone)
    }

    @Test
    fun `the TV hears of a removed video until it has let go of it`() {
        val first = add("a").id
        val films = add("films", isFolder = true).id
        choices.heard(Report(taken = setOf(first, "$films/1")))

        memory.choices.forEach(choices::remove)
        assertEquals(listOf(first, films), memory.removed)

        choices.heard(Report(taken = setOf("$films/1")))
        assertEquals(listOf(films), memory.removed)

        choices.heard(Report())
        assertEquals(emptyList<String>(), memory.removed)
    }

    @Test
    fun `a video that was refused counts as still there too`() {
        val first = add("a")
        choices.remove(first)
        choices.heard(Report(refused = mapOf(first.id to Refusal("Deleted on the TV"))))

        assertEquals(listOf(first.id), memory.removed)
    }

    @Test
    fun `sharing again gives the video a new id, and takes back the old one`() {
        val single = add("a").id
        val films = add("films", isFolder = true).id

        choices.shareAgain(single)
        choices.shareAgain("$films/1")
        val again = memory.idOf(single)
        assertNotEquals(single, again)
        assertEquals(films, memory.idOf("$films/1").substringBefore('/'))
        assertNotEquals("$films/1", memory.idOf("$films/1"))
        assertEquals("$films/2", memory.idOf("$films/2"))
        assertEquals(listOf(single, "$films/1"), memory.removed)

        choices.shareAgain(again)
        assertEquals(3, setOf(single, again, memory.idOf(single)).size)
    }

    @Test
    fun `an old id cannot be shared again`() {
        val single = add("a").id
        choices.shareAgain(single)
        val before = memory

        choices.shareAgain(single)

        assertEquals(before, memory)
    }

    @Test
    fun `choosing something twice changes nothing while the TV has it`() {
        val single = add("a").id
        choices.heard(Report(taken = setOf(single)))
        val before = memory

        add("a")

        assertEquals(before, memory)
    }

    @Test
    fun `choosing a video again brings it back to the TV`() {
        val single = add("a").id
        val films = add("films", isFolder = true).id
        val deleted = Refusal("Deleted on the TV")
        val inTheMaking = Refusal("Too large", Wish(1920, 1080, 8))
        choices.heard(
            Report(
                taken = setOf("$films/1"),
                refused = mapOf(single to deleted, "$films/2" to deleted, "$films/3" to inTheMaking),
            ),
        )

        add("a")
        add("films", isFolder = true)

        assertEquals(2, memory.choices.size)
        assertEquals(listOf(single, "$films/2"), memory.removed)
    }

    @Test
    fun `a folder that is removed and chosen again starts anew`() {
        val films = add("films", isFolder = true)
        choices.shareAgain("${films.id}/1")
        choices.remove(films)

        assertNotEquals(films.id, add("films", isFolder = true).id)
        assertEquals(emptyMap<String, Int>(), memory.again)
    }
}
