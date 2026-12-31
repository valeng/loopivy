package io.github.valeng.loopivy.phone

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.askedPermissions
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PermissionsTest {
    /** The owner approves each one. */
    @Test
    fun `the app asks for nothing that was not approved`() {
        assertEquals(
            setOf(
                "android.permission.INTERNET",
                "android.permission.ACCESS_LOCAL_NETWORK",
                "android.permission.FOREGROUND_SERVICE",
                "android.permission.FOREGROUND_SERVICE_CONNECTED_DEVICE",
                "android.permission.CHANGE_WIFI_MULTICAST_STATE",
                "android.permission.WAKE_LOCK",
                "android.permission.RECEIVE_BOOT_COMPLETED",
                "android.permission.POST_NOTIFICATIONS",
            ),
            askedPermissions(),
        )
    }
}
