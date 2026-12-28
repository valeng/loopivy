package io.github.valeng.loopivy.provider

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.content.pm.ServiceInfo
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.util.UUID
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBinder
import org.robolectric.shadows.ShadowLog
import tv.projectivy.plugin.wallpaperprovider.api.Event
import tv.projectivy.plugin.wallpaperprovider.api.IWallpaperProviderService
import tv.projectivy.plugin.wallpaperprovider.api.WallpaperType

@RunWith(AndroidJUnit4::class)
@Config(application = LoopivyWallpaperServiceTest.TestApp::class)
class LoopivyWallpaperServiceTest {
    private val app = ApplicationProvider.getApplicationContext<TestApp>()

    /** FileProvider remembers its folders per process, and each test has a new one. */
    @Before
    fun setUp() = FileProvider().attachInfo(app, clipProvider())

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

    /** Until this runs out, Projectivy goes back to a clip that may have been deleted. */
    @Test
    fun `Projectivy asks again within half a minute, even when it missed a change`() {
        val service = app.packageManager
            .queryIntentServices(Intent("tv.projectivy.plugin.WALLPAPER_PROVIDER"), PackageManager.GET_META_DATA)
            .single().serviceInfo
        assertTrue(service.metaData.getInt("itemsCacheDurationMillis") in 1..30_000)
    }

    @Test
    fun `an empty library leaves Projectivy's current wallpaper alone`() {
        callFrom(PROJECTIVY_PACKAGE)

        assertEquals(emptyList<Any>(), bind().getWallpapers(Event.TimeElapsed))
    }

    @Test
    fun `Projectivy gets the clip that should play, and may read it`() {
        val clip = chooseClip()
        callFrom(PROJECTIVY_PACKAGE)

        val wallpaper = bind().getWallpapers(Event.TimeElapsed).single()

        assertEquals("Sea", wallpaper.title)
        assertEquals(WallpaperType.VIDEO, wallpaper.type)
        val uri = Uri.parse(wallpaper.uri)
        assertEquals("content", uri.scheme)
        assertArrayEquals(clip.readBytes(), app.contentResolver.openInputStream(uri)!!.use { it.readBytes() })
        assertEquals(listOf(Grant(PROJECTIVY_PACKAGE, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)), app.grants)
    }

    @Test
    fun `the log tells which clip Projectivy got, but not its name`() {
        chooseClip()
        callFrom(PROJECTIVY_PACKAGE)
        bind().getWallpapers(Event.TimeElapsed)

        val line = ShadowLog.getLogsForTag("Loopivy").single().msg
        assertEquals("Projectivy asked (1) and gets some-id", line)
    }

    @Test
    fun `clips are closed to every app without a grant`() {
        assertFalse(clipProvider().exported)
        assertTrue(clipProvider().grantUriPermissions)
    }

    @Test
    fun `a refused caller gets no access to the clip either`() {
        chooseClip()
        callFrom("com.example.other")

        assertThrows(SecurityException::class.java) { bind().getWallpapers(Event.TimeElapsed) }
        assertEquals(emptyList<Grant>(), app.grants)
    }

    @Test
    fun `a change is announced to Projectivy only, with our id`() {
        app.announceClipChange()

        val intent = shadowOf(app).broadcastIntents.single()
        assertEquals("tv.projectivy.plugin.action.WALLPAPER_PROVIDER_UPDATED", intent.action)
        assertEquals(PROJECTIVY_PACKAGE, intent.`package`)
        assertEquals(
            app.getString(R.string.provider_uuid),
            intent.getStringExtra("tv.projectivy.plugin.extra.PROVIDER_ID"),
        )
    }

    @Test
    fun `any other app is refused`() {
        callFrom("com.example.other")
        val service = bind()

        assertThrows(SecurityException::class.java) { service.getWallpapers(Event.TimeElapsed) }
        assertThrows(SecurityException::class.java) { service.preferences }
        assertThrows(SecurityException::class.java) { service.setPreferences("") }
    }

    private fun chooseClip(): File {
        val file = File(app.filesDir, "$CLIPS_PATH/some-id")
        file.parentFile!!.mkdirs()
        file.writeBytes(byteArrayOf(1, 2, 3))
        app.clip = PlayingClip("Sea", file)
        return file
    }

    private fun clipProvider(): ProviderInfo =
        app.packageManager.resolveContentProvider("${app.packageName}.clips", PackageManager.GET_META_DATA)!!

    private fun bind(): IWallpaperProviderService {
        val service = Robolectric.setupService(LoopivyWallpaperService::class.java)
        return IWallpaperProviderService.Stub.asInterface(service.onBind(Intent()))
    }

    private fun callFrom(packageName: String) {
        shadowOf(app.packageManager).setPackagesForUid(CALLER_UID, packageName)
        ShadowBinder.setCallingUid(CALLER_UID)
    }

    data class Grant(val app: String, val uri: Uri, val flags: Int)

    /** Robolectric allows every app everything, so the grants are written down instead. */
    class TestApp : Application(), PlayingClipSource {
        var clip: PlayingClip? = null
        val grants = mutableListOf<Grant>()

        override fun grantUriPermission(toPackage: String, uri: Uri, modeFlags: Int) {
            grants += Grant(toPackage, uri, modeFlags)
        }

        override fun nextClip(): PlayingClip? = clip
    }

    private companion object {
        const val CALLER_UID = 10_123
    }
}
