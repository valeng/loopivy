package io.github.valeng.loopivy

import android.app.Application
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.companion.FakeWebsite
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class UpdatesTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val gitHub = FakeWebsite()
    private val updates = Updates(app, gitHub::open)
    private val file = File(app.cacheDir, "update.apk")
    private val apk = ByteArray(200_000) { it.toByte() }
    private val sessions get() = app.packageManager.packageInstaller.mySessions

    @Before
    fun setUp() {
        gitHub.publish("9.0.0", apk)
        app.answerAbout(file, releaseInfo("9.0.0"))
        shadowOf(app.packageManager).setCanRequestPackageInstalls(true)
    }

    @After
    fun tearDown() = gitHub.close()

    @Test
    fun `nothing is asked from GitHub before the user presses the button`() {
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(UpdateState.Idle, updates.state)
        assertTrue(gitHub.requests.isEmpty())
    }

    @Test
    fun `an older release is no update`() {
        gitHub.publish("0.0.1", apk)
        updates.check()
        assertEquals(UpdateState.Checking, updates.state)

        // The debug app offers every release, to test the updater with.
        val offersAll = app.resources.getBoolean(R.bool.update_offers_same_version)
        val expected = if (offersAll) UpdateState.Found::class else UpdateState.UpToDate::class
        assertEquals(expected, settled()::class)
    }

    @Test
    fun `after the checks Android has the APK and asks the user`() {
        val installing = installing()

        assertEquals("9.0.0", installing.release.version.toString())
        assertEquals(installing.session, sessions.single().sessionId)
        assertEquals(RELEASE_ID, sessions.single().appPackageName)
        assertFalse(file.exists())
        assertNull(shadowOf(app).nextStartedActivity)

        val question = Intent("android.content.pm.action.CONFIRM_INSTALL")
        updates.onAnswer(answer(PackageInstaller.STATUS_PENDING_USER_ACTION).putExtra(Intent.EXTRA_INTENT, question))
        assertEquals("android.content.pm.action.CONFIRM_INSTALL", shadowOf(app).nextStartedActivity.action)
        assertEquals(installing, updates.state)
    }

    @Test
    fun `each answer of Android leads somewhere`() {
        for ((status, expected) in listOf(
            PackageInstaller.STATUS_SUCCESS to "Installed",
            PackageInstaller.STATUS_FAILURE_ABORTED to "Found",
            PackageInstaller.STATUS_FAILURE_STORAGE to "NO_ROOM",
            PackageInstaller.STATUS_FAILURE_CONFLICT to "NOT_INSTALLED",
            PackageInstaller.STATUS_FAILURE_BLOCKED to "NOT_INSTALLED",
            PackageInstaller.STATUS_PENDING_USER_ACTION to "NOT_INSTALLED", // Without its question.
        )) {
            installing()
            updates.onAnswer(answer(status))
            val now = updates.state
            assertEquals(expected, if (now is UpdateState.Failed) now.problem.name else now::class.simpleName)
        }
    }

    @Test
    fun `an answer about another install changes nothing`() {
        val installing = installing()
        updates.onAnswer(answer(PackageInstaller.STATUS_SUCCESS).putExtra(PackageInstaller.EXTRA_SESSION_ID, 12_345))
        assertEquals(installing, updates.state)

        val late = answer(PackageInstaller.STATUS_PENDING_USER_ACTION)
        updates.cancel()
        assertTrue(updates.state is UpdateState.Found)
        updates.onAnswer(late.putExtra(Intent.EXTRA_INTENT, Intent("question")))
        assertNull(shadowOf(app).nextStartedActivity)
        assertTrue(updates.state is UpdateState.Found)
        assertTrue(sessions.isEmpty())
    }

    @Test
    fun `an APK that is not ours never reaches Android's installer`() {
        app.answerAbout(file, releaseInfo("9.0.0").apply { packageName = "some.other.app" })
        val found = found()

        updates.install(found.release)

        assertEquals(UpdateState.Failed(UpdateProblem.NOT_OURS), settled())
        assertTrue(sessions.isEmpty())
        assertFalse(file.exists())
    }

    @Test
    fun `without the permission nothing is downloaded, and the way back leads to the update`() {
        shadowOf(app.packageManager).setCanRequestPackageInstalls(false)
        val found = found()
        val asked = gitHub.requests.size

        updates.install(found.release)
        assertEquals(UpdateState.NotAllowed(found.release), updates.state)
        updates.onReturn()
        assertEquals(UpdateState.NotAllowed(found.release), updates.state)

        shadowOf(app.packageManager).setCanRequestPackageInstalls(true)
        updates.onReturn()
        assertEquals(found, updates.state)
        assertEquals(asked, gitHub.requests.size)
    }

    @Test
    fun `cancelling ends the download, leaves nothing behind, and it can start again`() {
        val found = found()
        val path = APK_PATH.replace("0.2.0", "9.0.0")
        gitHub.stalls = true
        gitHub.put(path, apk.copyOf(100_000), "HTTP/1.1 200 OK\r\nContent-Length: ${apk.size}")
        updates.install(found.release)
        waitUntil { (updates.state as? UpdateState.Downloading)?.percent == 50 }

        updates.cancel()
        assertEquals(found, updates.state)
        waitUntil { !file.exists() }
        assertEquals(found, updates.state)
        assertTrue(sessions.isEmpty())

        gitHub.stalls = false
        gitHub.publish("9.0.0", apk)
        updates.install(found.release)
        assertEquals(UpdateState.Installing::class, settled()::class)
    }

    @Test
    fun `cancelling the check goes back to the start`() {
        gitHub.stalls = true
        gitHub.put(LATEST_PATH, byteArrayOf(), "HTTP/1.1 200 OK\r\nContent-Length: 10")
        updates.check()
        updates.cancel()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(UpdateState.Idle, updates.state)
    }

    private fun found(): UpdateState.Found {
        updates.check()
        return settled() as UpdateState.Found
    }

    private fun installing(): UpdateState.Installing {
        updates.install(found().release)
        return settled() as UpdateState.Installing
    }

    private fun answer(status: Int) = Intent()
        .putExtra(PackageInstaller.EXTRA_SESSION_ID, (updates.state as UpdateState.Installing).session)
        .putExtra(PackageInstaller.EXTRA_STATUS, status)

    private fun settled(): UpdateState {
        waitUntil { updates.state !is UpdateState.Checking && updates.state !is UpdateState.Downloading }
        return updates.state
    }

    private fun waitUntil(condition: () -> Boolean) {
        val end = System.nanoTime() + 5_000_000_000
        while (!condition()) {
            check(System.nanoTime() < end) { "Still ${updates.state}" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
    }
}
