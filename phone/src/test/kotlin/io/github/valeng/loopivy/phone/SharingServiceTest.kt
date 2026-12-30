package io.github.valeng.loopivy.phone

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Looper
import android.os.PowerManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.phonelink.PhoneLine
import io.github.valeng.loopivy.phonelink.Report
import io.github.valeng.loopivy.phonelink.SealKey
import io.github.valeng.loopivy.phonelink.Shelf
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowNsdManager
import org.robolectric.shadows.ShadowPowerManager

@RunWith(AndroidJUnit4::class)
class SharingServiceTest {
    private val app = ApplicationProvider.getApplicationContext<PhoneApp>()
    private val key = SealKey.random()
    private var running: ServiceController<SharingService>? = null

    @Before
    fun allow() {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_LOCAL_NETWORK)
    }

    @After
    fun stop() {
        running?.destroy()
    }

    private fun start(order: Intent = Intent(app, SharingService::class.java)): SharingService {
        val controller = running ?: Robolectric.buildService(SharingService::class.java).create().also { running = it }
        return controller.get().apply { onStartCommand(order, 0, 1) }
    }

    private fun SharingService.ask(with: SealKey): Shelf =
        PhoneLine(InetSocketAddress(InetAddress.getLoopbackAddress(), port!!), with).use { it.shelf(Report()) }

    private val notification: Notification get() = shadowOf(running!!.get()).lastForegroundNotification

    @Test
    fun `the linked TV reaches the phone, and the app knows when`() {
        app.choices.link(key)
        assertNull(app.askedAt)

        assertEquals(app.choices.memory.phone, start().ask(key).phone)

        assertNotNull(app.askedAt)
        assertTrue(app.choices.memory.isOn)
    }

    /** Android 17 throws at who announces himself without it. The app then crashed at every start (2026-12-31). */
    @Test
    fun `before the user has allowed the home network nothing starts, and then it does`() {
        shadowOf(app).denyPermissions(Manifest.permission.ACCESS_LOCAL_NETWORK)
        app.choices.link(key)
        val service = start()
        assertNull(service.port)
        assertTrue(shadowOf(service).isStoppedBySelf)
        assertTrue("the wish stays", app.choices.memory.isOn)

        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_LOCAL_NETWORK)

        start().ask(key)
    }

    @Test
    fun `another TV gets nothing`() {
        app.choices.link(key)

        assertThrows(IOException::class.java) { start().ask(SealKey.random()) }
    }

    @Test
    fun `a new link ends the old one`() {
        app.choices.link(key)
        start()
        val other = SealKey.random()
        app.choices.link(other)

        val service = start()

        service.ask(other)
        assertThrows(IOException::class.java) { service.ask(key) }
    }

    @Test
    fun `the phone can be found on the home network under its id`() {
        app.choices.link(key)
        val port = start().port
        val network = Shadow.extract<ShadowNsdManager>(app.getSystemService(NsdManager::class.java))
        val listener = network.getRegistrationListener(
            NsdServiceInfo().apply {
                serviceName = app.choices.memory.phone
                serviceType = "_loopivy._tcp"
            },
        )

        assertEquals(port, network.getRegisteredServiceInfo(listener)!!.port)
    }

    @Test
    fun `the phone stays awake for a moment after each question, not longer`() {
        app.choices.link(key)
        start().ask(key)

        val lock: PowerManager.WakeLock = ShadowPowerManager.getLatestWakeLock()
        assertTrue(lock.isHeld)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(1))
        assertFalse(lock.isHeld)
    }

    @Test
    fun `the notification says that sharing is on, and ends it`() {
        app.choices.link(key)
        val service = start()

        assertEquals(app.getString(R.string.sharing_on), notification.extras.getCharSequence(Notification.EXTRA_TITLE))
        val manager = app.getSystemService(NotificationManager::class.java)
        val channel = manager.getNotificationChannel(notification.channelId)
        assertEquals(NotificationManager.IMPORTANCE_LOW, channel.importance)

        start(shadowOf(notification.actions.single().actionIntent).savedIntent)

        assertFalse(app.choices.memory.isOn)
        assertTrue(shadowOf(service).isStoppedBySelf)
        assertNull(service.port)
    }

    @Test
    fun `without a TV or a wish to share it stops at once`() {
        assertTrue(shadowOf(start()).isStoppedBySelf)

        app.choices.link(key)
        app.choices.share(false)
        assertNull(start().port)
    }

    @Test
    fun `sharing goes on after a restart of the phone or an update, but only when it was on`() {
        val restart = Intent(Intent.ACTION_BOOT_COMPLETED)
        SharesAgain().onReceive(app, restart)
        assertNull(shadowOf(app).nextStartedService)

        app.choices.link(key)
        for (news in listOf(restart, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))) {
            SharesAgain().onReceive(app, news)
            assertEquals(SharingService::class.java.name, shadowOf(app).nextStartedService.component!!.className)
        }

        SharesAgain().onReceive(app, Intent("something.else"))
        assertNull(shadowOf(app).nextStartedService)
    }
}
