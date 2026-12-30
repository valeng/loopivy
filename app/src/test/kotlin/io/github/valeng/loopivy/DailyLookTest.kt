package io.github.valeng.loopivy

import android.app.Notification
import android.app.NotificationManager
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.content.Intent
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.companion.FakeWebsite
import io.github.valeng.loopivy.provider.PROJECTIVY_PACKAGE
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowJobService

private const val HOUR = 3_600_000L

@RunWith(AndroidJUnit4::class)
class DailyLookTest {
    private val app = ApplicationProvider.getApplicationContext<LoopivyApp>()
    private val jobs = app.getSystemService(JobScheduler::class.java)
    private val notifications = shadowOf(app.getSystemService(NotificationManager::class.java))
    private val gitHub = FakeWebsite()
    private val apk = byteArrayOf(1)
    private var now = 1_000 * HOUR
    private val daily = startAgain()
    private val shown: Notification? get() = notifications.allNotifications.singleOrNull()

    @After
    fun tearDown() = gitHub.close()

    @Test
    fun `before the user has answered nothing is planned, and GitHub is not asked`() {
        gitHub.publish("9.0.0", apk)
        daily.plan()

        assertNull(daily.isOn)
        assertFalse(look())
        assertTrue(jobs.allPendingJobs.isEmpty())
        assertTrue(gitHub.requests.isEmpty())
    }

    @Test
    fun `a yes plans one look a day, and a no takes it back`() {
        daily.turn(on = true)
        val plan = jobs.allPendingJobs.single()
        assertEquals(24 * HOUR, plan.intervalMillis)
        assertEquals(DailyLookJob::class.java.name, plan.service.className)
        // Both of these need one more permission.
        assertFalse(plan.isPersisted)
        assertEquals(JobInfo.NETWORK_TYPE_NONE, @Suppress("DEPRECATION") plan.networkType)
        assertEquals(true, startAgain().isOn)

        daily.turn(on = false)
        assertTrue(jobs.allPendingJobs.isEmpty())
        assertEquals(false, startAgain().isOn)
        assertFalse(look())
        assertTrue(gitHub.requests.isEmpty())
    }

    @Test
    fun `after a restart of the TV the look is planned again, and a plan that is there stays`() {
        daily.turn(on = true)
        val plan = jobs.allPendingJobs.single()
        startAgain().plan()
        assertTrue("the day would start over", plan === jobs.allPendingJobs.single())

        jobs.cancelAll()
        startAgain().plan()
        assertEquals(1, jobs.allPendingJobs.size)
    }

    @Test
    fun `a new version is told once, with what is new, and is remembered`() {
        gitHub.publish("9.0.0", apk, notes = notesAbout("Clean loops. Try them.", "Backup.", "A fix.", "One more."))
        daily.turn(on = true)
        assertFalse(look())

        assertEquals("9.0.0", daily.waiting.toString())
        assertEquals("9.0.0", startAgain().waiting.toString())
        val extras = shown!!.extras
        assertEquals(string(R.string.notice_title, "9.0.0"), extras.getString(Notification.EXTRA_TITLE))
        val text = extras.getCharSequence(Notification.EXTRA_TEXT).toString()
        assertEquals("Clean loops. Backup. A fix. One more.", text)
        val points = listOf("Clean loops.", "Backup.", "A fix.").map { string(R.string.update_news_point, it) }
        assertEquals(points.joinToString("\n"), extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString())
        assertTrue("made for a TV", NotificationCompat.TvExtender(shown!!).isAvailableOnTv)

        app.getSystemService(NotificationManager::class.java).cancelAll()
        now += 24 * HOUR
        assertFalse(look())
        assertNull(shown)

        gitHub.publish("9.1.0", apk)
        now += 24 * HOUR
        look()
        assertEquals(string(R.string.notice_title, "9.1.0"), shown!!.extras.getString(Notification.EXTRA_TITLE))
        assertEquals(string(R.string.notice_no_news), shown!!.extras.getString(Notification.EXTRA_TEXT))
    }

    @Test
    fun `the notification has only the points that fit as a whole in the four lines of Projectivy`() {
        val short = "Your clips now survive a damaged list."
        val long = "A new list is read back before it replaces the old one, ${"so that " .repeat(6)}nothing is lost."
        assertEquals("$short A fix.", textAbout(short, "A fix.", long, "One more."))
        assertEquals(long + long.dropLast(1) + "!", textAbout(long + long.dropLast(1) + "!", "A fix."))
    }

    private fun textAbout(vararg points: String): String {
        gitHub.publish("9.0.${now / HOUR}", apk, notes = notesAbout(*points))
        daily.turn(on = true)
        now += 24 * HOUR
        look()
        return shown!!.extras.getCharSequence(Notification.EXTRA_TEXT).toString()
    }

    @Test
    fun `it knows whether the user gets to see a notification`() {
        notifications.setNotificationsEnabled(false)
        assertEquals(Reach.BLOCKED, daily.reach)
        notifications.setNotificationsEnabled(true)
        assertEquals(Reach.UNREAD, daily.reach)
        app.letReadNotifications("some.other.app")
        assertEquals(Reach.UNREAD, daily.reach)
        app.letReadNotifications("some.other.app", PROJECTIVY_PACKAGE)
        assertEquals(Reach.SEEN, daily.reach)
    }

    @Test
    fun `pressing it opens the update, and nobody can change where it leads`() {
        gitHub.publish("9.0.0", apk)
        daily.turn(on = true)
        look()

        val press = shadowOf(shown!!.contentIntent)
        assertTrue(press.isImmutable)
        assertEquals(MainActivity::class.java.name, press.savedIntent.component!!.className)
        assertTrue(press.savedIntent.opensUpdate)
        assertFalse(Intent(Intent.ACTION_MAIN).opensUpdate)
        assertTrue("goes away by itself", shown!!.flags and Notification.FLAG_AUTO_CANCEL != 0)
    }

    @Test
    fun `a TV that starts every evening looks once a day, also after its clock was wrong`() {
        gitHub.publish("9.0.0", apk)
        daily.turn(on = true)
        look()
        now += 19 * HOUR
        look()
        assertEquals(1, gitHub.requests.size)

        now += HOUR
        look()
        assertEquals(2, gitHub.requests.size)

        now = 0
        look()
        assertEquals(3, gitHub.requests.size)
    }

    @Test
    fun `without an answer from GitHub it tries again soon`() {
        daily.turn(on = true)
        assertTrue(look())
        assertNull(daily.waiting)

        gitHub.publish("9.0.0", apk)
        assertFalse(look())
        assertNotNull(daily.waiting)
    }

    @Test
    fun `the version that is here, or an older one, is no news`() {
        gitHub.publish("0.0.1", apk)
        daily.turn(on = true)
        look()

        // The debug app offers every release, to test the updater with.
        val offersAll = app.resources.getBoolean(R.bool.update_offers_same_version)
        assertEquals(if (offersAll) "0.0.1" else null, daily.waiting?.toString())
        assertEquals(offersAll, shown != null)
    }

    @Test
    fun `while Android blocks notifications the version is still remembered, and it is told later`() {
        gitHub.publish("9.0.0", apk)
        notifications.setNotificationsEnabled(false)
        daily.turn(on = true)
        look()
        assertEquals("9.0.0", daily.waiting.toString())
        assertNull(shown)

        notifications.setNotificationsEnabled(true)
        now += 24 * HOUR
        look()
        assertNotNull(shown)
    }

    @Test
    fun `what the user has seen in Loopivy is not told again`() {
        gitHub.publish("9.0.0", apk)
        daily.turn(on = true)
        look()
        assertNotNull(shown)

        gitHub.publish("9.1.0", apk)
        val updates = Updates(app, gitHub::open, onLooked = daily::userSaw)
        updates.check()
        waitUntil { updates.state is UpdateState.Found }
        assertNull(shown)
        assertEquals("9.1.0", daily.waiting.toString())

        now += 24 * HOUR
        look()
        assertNull(shown)

        daily.userSaw(null)
        assertNull(daily.waiting)
        assertNull(startAgain().waiting)
    }

    @Test
    fun `Android starts the look, and hears when to come back`() {
        app.openSite = gitHub::open
        app.dailyLook.turn(on = true)
        assertTrue("no answer from GitHub", needsAnotherTry())

        gitHub.publish("9.0.0", apk)
        assertFalse(needsAnotherTry())
        assertNotNull(shown)
    }

    private fun needsAnotherTry(): Boolean {
        val service = Robolectric.buildService(DailyLookJob::class.java).create()
        val job = shadowOf(service.get()) as ShadowJobService
        assertTrue(service.get().onStartJob(Shadow.newInstanceOf(JobParameters::class.java)))
        waitUntil { job.isJobFinished }
        service.destroy()
        return job.isRescheduleNeeded
    }

    private fun startAgain() = DailyLook(app, gitHub::open) { now }

    private fun look(): Boolean = runBlocking { daily.look() }

    private fun waitUntil(condition: () -> Boolean) {
        val end = System.nanoTime() + 5_000_000_000
        while (!condition()) {
            check(System.nanoTime() < end)
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
    }
}
