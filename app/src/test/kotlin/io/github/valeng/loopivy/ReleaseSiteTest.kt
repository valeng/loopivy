package io.github.valeng.loopivy

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.companion.FakeWebsite
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReleaseSiteTest {
    private val gitHub = FakeWebsite()
    private val site = ReleaseSite(gitHub::open)
    private val apk = ByteArray(300_000) { (it % 251).toByte() }
    private val file = File(ApplicationProvider.getApplicationContext<Application>().cacheDir, "update.apk")

    @Before
    fun setUp() = gitHub.publish("0.2.0", apk)

    @After
    fun tearDown() = gitHub.close()

    @Test
    fun `gets the newest release and shows how far it is`() {
        val release = site.latest()
        val progress = mutableListOf<Int>()
        site.download(release.app, file) { progress += it }

        assertEquals("0.2.0", release.version.toString())
        assertArrayEquals(apk, file.readBytes())
        assertEquals(progress.distinct().sorted(), progress)
        assertEquals(100, progress.last())
    }

    @Test
    fun `a file that differs from the published checksum is damaged`() {
        val release = site.latest()
        gitHub.put(APK_PATH, apk.copyOf().also { it[200_000]++ })

        assertEquals(UpdateProblem.DAMAGED, problemOf { site.download(release.app, file) {} })
    }

    @Test
    fun `a file of another size is not even downloaded`() {
        val release = site.latest()
        gitHub.put(APK_PATH, apk + 1)

        assertEquals(UpdateProblem.DAMAGED, problemOf { site.download(release.app, file) {} })
        assertTrue(!file.exists())
    }

    @Test
    fun `a lost connection says so`() {
        val release = site.latest()
        gitHub.put(APK_PATH, apk.copyOf(1_000), "HTTP/1.1 200 OK\r\nContent-Length: ${apk.size}")

        assertEquals(UpdateProblem.NO_CONNECTION, problemOf { site.download(release.app, file) {} })
    }

    @Test
    fun `an answer that is no release says so`() {
        val endless = """{"tag_name":"v0.2.0","assets":[{"name":"loopivy.apk","size":5}]}""" + " ".repeat(1_000_000)
        for (answer in listOf("nonsense", endless)) {
            gitHub.put(LATEST_PATH, answer.toByteArray())
            assertEquals(UpdateProblem.NO_ANSWER, problemOf { site.latest() })
        }
        gitHub.put(LATEST_PATH, byteArrayOf(), "HTTP/1.1 403 Too many requests")
        assertEquals(UpdateProblem.NO_ANSWER, problemOf { site.latest() })
    }

    @Test
    fun `an answer without a size is as good as any, unless it is cut off or endless`() {
        val answer = """{"tag_name":"v0.3.0","assets":[{"name":"loopivy.apk","size":5}]}"""
        gitHub.putWithoutSize(LATEST_PATH, answer.toByteArray())
        assertEquals("0.3.0", site.latest().version.toString())

        gitHub.putWithoutSize(LATEST_PATH, answer.toByteArray(), end = "")
        assertEquals(UpdateProblem.NO_CONNECTION, problemOf { site.latest() })
        gitHub.putWithoutSize(LATEST_PATH, (answer + " ".repeat(1_000_000)).toByteArray())
        assertEquals(UpdateProblem.NO_ANSWER, problemOf { site.latest() })
    }

    @Test
    fun `without a published checksum nothing is downloaded`() {
        val release = site.latest()
        gitHub.put("$APK_PATH.sha256", "Not found".toByteArray())

        assertEquals(UpdateProblem.NO_ANSWER, problemOf { site.download(release.app, file) {} })
        assertTrue(gitHub.requests.none { it.startsWith("GET $APK_PATH ") })
    }

    @Test
    fun `a file that cannot be written means no room`() {
        val release = site.latest()

        assertEquals(UpdateProblem.NO_ROOM, problemOf { site.download(release.app, File(file, "no/folder")) {} })
    }

    @Test
    fun `closing ends a download that hangs`() {
        val release = site.latest()
        gitHub.stalls = true
        gitHub.put(APK_PATH, apk.copyOf(100_000), "HTTP/1.1 200 OK\r\nContent-Length: ${apk.size}")
        val problems = CopyOnWriteArrayList<UpdateProblem>()
        val started = CopyOnWriteArrayList<Int>()
        val download = thread { problems += problemOf { site.download(release.app, file, started::add) } }
        while (started.isEmpty()) Thread.sleep(5)

        site.close()

        download.join(5_000)
        assertEquals(listOf(UpdateProblem.NO_CONNECTION), problems)
    }

    private fun problemOf(action: () -> Unit) = assertThrows(UpdateException::class.java, action).problem
}
