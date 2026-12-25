package io.github.valeng.loopivy

import android.app.Application
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PermissionsTest {
    /** The owner approves each one. A library can bring more along without a word. */
    @Test
    fun `the app asks for nothing that was not approved`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val asked = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
            .requestedPermissions.orEmpty()
            .filterNot { it.startsWith(app.packageName) } // AndroidX makes one for the app's own use.

        assertEquals(
            setOf(
                "android.permission.INTERNET",
                "android.permission.ACCESS_LOCAL_NETWORK",
                "android.permission.REQUEST_INSTALL_PACKAGES",
            ),
            asked.toSet(),
        )
    }
}
