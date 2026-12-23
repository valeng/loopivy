package io.github.valeng.loopivy.provider

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowBinder
import tv.projectivy.plugin.wallpaperprovider.api.Event
import tv.projectivy.plugin.wallpaperprovider.api.IWallpaperProviderService

@RunWith(AndroidJUnit4::class)
class LoopivyWallpaperServiceTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun `Projectivy finds the service by its action and a version 4 UUID`() {
        val services = app.packageManager.queryIntentServices(
            Intent("tv.projectivy.plugin.WALLPAPER_PROVIDER").setPackage(app.packageName),
            PackageManager.GET_META_DATA,
        )

        val service: ServiceInfo = services.single().serviceInfo
        assertEquals(1, service.metaData.getInt("apiVersion"))
        assertEquals(4, UUID.fromString(service.metaData.getString("uuid")).version())
    }

    @Test
    fun `an empty library leaves Projectivy's current wallpaper alone`() {
        callFrom(PROJECTIVY_PACKAGE)

        assertEquals(emptyList<Any>(), bind().getWallpapers(Event.TimeElapsed))
    }

    @Test
    fun `any other app is refused`() {
        callFrom("com.example.other")
        val service = bind()

        assertThrows(SecurityException::class.java) { service.getWallpapers(Event.TimeElapsed) }
        assertThrows(SecurityException::class.java) { service.preferences }
        assertThrows(SecurityException::class.java) { service.setPreferences("") }
    }

    private fun bind(): IWallpaperProviderService {
        val service = Robolectric.setupService(LoopivyWallpaperService::class.java)
        return IWallpaperProviderService.Stub.asInterface(service.onBind(Intent()))
    }

    private fun callFrom(packageName: String) {
        shadowOf(app.packageManager).setPackagesForUid(CALLER_UID, packageName)
        ShadowBinder.setCallingUid(CALLER_UID)
    }

    private companion object {
        const val CALLER_UID = 10_123
    }
}
