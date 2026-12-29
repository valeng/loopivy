package io.github.valeng.loopivy.core

import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ScheduleStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var store: LibraryStore
    private lateinit var sea: Clip
    private lateinit var forest: Clip
    private val evening get() = Schedule("evening", forest.id, startMinute = 18 * 60, endMinute = 23 * 60)
    private val winter get() = Schedule("winter", forest.id, months = setOf(12, 1, 2))
    private val saved get() = open().library.schedules

    @Before
    fun addClips() {
        store = open()
        sea = add("Sea")
        forest = add("Forest")
    }

    @Test
    fun `a new schedule goes first, and a changed one stays in its place`() {
        store.save(evening)
        store.save(winter)
        assertEquals(listOf(winter, evening), saved)

        store.edit(winter) { copy(days = setOf(6)) }
        store.edit(evening) { copy(endMinute = 0) }
        assertEquals(listOf(winter.copy(days = setOf(6)), evening.copy(endMinute = 0)), saved)
    }

    @Test
    fun `a change starts from what is stored, and a new schedule from what is given`() {
        val new = Schedule("new")
        store.edit(new) { copy(wallpaperId = sea.id) }
        store.edit(new) { copy(days = days + 1) }
        assertEquals(listOf(Schedule("new", sea.id, days = setOf(1))), saved)
    }

    @Test
    fun `any schedule can go first, and the others keep their order`() {
        val summer = Schedule("summer", sea.id, months = setOf(6, 7, 8))
        listOf(summer, evening, winter).forEach { store.save(it) }

        store.putFirst(summer.id)
        assertEquals(listOf(summer, winter, evening), saved)
        store.putFirst("unknown")
        assertEquals(listOf(summer, winter, evening), saved)
    }

    @Test
    fun `a deleted schedule leaves the others and the clips alone`() {
        store.save(evening)
        store.save(winter)
        store.deleteSchedule(winter.id)
        assertEquals(Library(listOf(sea, forest), sea.id, schedules = listOf(evening)), open().library)
    }

    @Test
    fun `a schedule stays when its clip is deleted, and another clip can be chosen for it`() {
        store.save(evening)
        store.delete(forest.id)
        assertEquals("evening", saved.single().id)

        store.edit(evening) { copy(wallpaperId = sea.id) }
        assertEquals(listOf(evening.copy(wallpaperId = sea.id)), saved)
    }

    @Test
    fun `a clip that takes the place of another also does so in the schedules`() {
        store.save(evening)
        store.save(Schedule("other", sea.id))
        store.save(Schedule("nothing yet"))
        store.replace(forest.id, sea.id)
        assertEquals(listOf(null, sea.id, sea.id), saved.map(Schedule::wallpaperId))
    }

    private fun LibraryStore.save(schedule: Schedule) = edit(schedule) { schedule }

    private fun open() = LibraryStore.open(folder.root, { Long.MAX_VALUE }, { 0L })

    private fun add(name: String) = store.import(ClipSource(name, 1, ByteArrayInputStream(byteArrayOf(1))), {}) {}
}
