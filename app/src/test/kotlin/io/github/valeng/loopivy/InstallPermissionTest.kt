package io.github.valeng.loopivy

import android.app.Activity
import android.app.Application
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class InstallPermissionTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun `each kind of TV has its own switch`() {
        assertEquals(InstallSwitch.ALL, installSwitch(sdk = 23, isFireTv = false))
        assertEquals(InstallSwitch.ALL, installSwitch(sdk = 25, isFireTv = false))
        assertEquals(InstallSwitch.APP, installSwitch(sdk = 26, isFireTv = false))
        assertEquals(InstallSwitch.FIRE_ALL, installSwitch(sdk = 25, isFireTv = true))
        assertEquals(InstallSwitch.FIRE_APP, installSwitch(sdk = 28, isFireTv = true))
    }

    @Test
    fun `a Fire TV is known by what it reports`() {
        assertEquals(InstallSwitch.APP, app.installSwitch())
        shadowOf(app.packageManager).setSystemFeature("amazon.hardware.fire_tv", true)
        assertEquals(InstallSwitch.FIRE_APP, app.installSwitch())
    }

    @Test
    fun `the switch for one app is asked from Android each time`() {
        // Robolectric keeps this one between tests.
        shadowOf(app.packageManager).setCanRequestPackageInstalls(false)
        assertFalse(app.mayInstallApps())
        shadowOf(app.packageManager).setCanRequestPackageInstalls(true)
        assertTrue(app.mayInstallApps())
    }

    @Test
    fun `the switch for all apps on Android 6 and 7 is read from the settings`() {
        assertFalse(app.allowsAllApps())
        @Suppress("DEPRECATION")
        Settings.Secure.putInt(app.contentResolver, Settings.Secure.INSTALL_NON_MARKET_APPS, 1)
        assertTrue(app.allowsAllApps())
    }

    @Test
    fun `the button tries the closest settings first, and a TV without them gets the next`() {
        val screen = Robolectric.buildActivity(Activity::class.java).setup().get()
        shadowOf(app).checkActivities(true)
        screen.openInstallSwitch() // No settings at all: the text describes the way.
        assertEquals(null, shadowOf(app).nextStartedActivity)

        shadowOf(app).checkActivities(false)
        screen.openInstallSwitch()
        val opened = shadowOf(app).nextStartedActivity
        assertEquals("android.settings.MANAGE_UNKNOWN_APP_SOURCES", opened.action)
        assertEquals("package:${app.packageName}", opened.dataString)
        assertEquals(null, shadowOf(app).nextStartedActivity)

        val actions = InstallSwitch.entries.associateWith { it.settings("a.b").map { screen -> screen.action } }
        assertEquals(listOf(Settings.ACTION_SECURITY_SETTINGS, Settings.ACTION_SETTINGS), actions[InstallSwitch.ALL])
        assertEquals(
            listOf(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, Settings.ACTION_SETTINGS),
            actions[InstallSwitch.FIRE_ALL],
        )
        assertEquals(actions[InstallSwitch.APP], actions[InstallSwitch.FIRE_APP])
    }
}
