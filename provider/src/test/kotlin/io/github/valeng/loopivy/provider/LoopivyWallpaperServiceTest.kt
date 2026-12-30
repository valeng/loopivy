package io.github.valeng.loopivy.provider

import android.app.Application
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.core.Launcher
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBinder
import org.robolectric.shadows.ShadowLog
import tv.projectivy.plugin.wallpaperprovider.api.Event
import tv.projectivy.plugin.wallpaperprovider.api.IWallpaperProviderService
import tv.projectivy.plugin.wallpaperprovider.api.WallpaperType
import tv.projectivy.plugin.wallpaperprovider.api.WallpaperUpdateEventType.Companion.CARD_FOCUSED
import tv.projectivy.plugin.wallpaperprovider.api.WallpaperUpdateEventType.Companion.LAUNCHER_IDLE_MODE_CHANGED
import tv.projectivy.plugin.wallpaperprovider.api.WallpaperUpdateEventType.Companion.NOW_PLAYING_CHANGED
import tv.projectivy.plugin.wallpaperprovider.api.WallpaperUpdateEventType.Companion.TIME_ELAPSED

@RunWith(AndroidJUnit4::class)
@Config(application = LoopivyWallpaperServiceTest.TestApp::class)
class LoopivyWallpaperServiceTest {
    @get:Rule
    val drive = TemporaryFolder()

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
    fun `a clip from a drive plays without a copy, and its address does not tell where it is`() {
        val video = driveClip()
        callFrom(PROJECTIVY_PACKAGE)

        val wallpaper = bind().getWallpapers(Event.TimeElapsed).single()

        assertEquals("Lake", wallpaper.title)
        val uri = Uri.parse(wallpaper.uri)
        assertEquals("content://${app.packageName}.elsewhere/lake-id", uri.toString())
        assertArrayEquals(video.readBytes(), app.contentResolver.openInputStream(uri)!!.use { it.readBytes() })
        assertEquals(listOf(Grant(PROJECTIVY_PACKAGE, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)), app.grants)
        assertEquals("the same as for a clip on the TV", "application/octet-stream", app.contentResolver.getType(uri))
    }

    @Test
    fun `nothing can change a video on a drive`() {
        val video = driveClip()
        val uri = Uri.parse("content://${app.packageName}.elsewhere/lake-id")
        val resolver = app.contentResolver

        for (mode in listOf("w", "rw", "wt", "wa")) {
            assertThrows(mode, SecurityException::class.java) { resolver.openFileDescriptor(uri, mode) }
        }
        assertThrows(SecurityException::class.java) { resolver.delete(uri, null, null) }
        assertThrows(SecurityException::class.java) { resolver.update(uri, ContentValues(), null, null) }
        assertThrows(SecurityException::class.java) { resolver.insert(uri, ContentValues()) }
        assertNull(resolver.query(uri, null, null, null, null))
        assertArrayEquals(byteArrayOf(4, 5, 6, 7), video.readBytes())
    }

    @Test
    fun `a video that is away or unknown is not found`() {
        driveClip().delete()
        for (id in listOf("lake-id", "other")) {
            val uri = Uri.parse("content://${app.packageName}.elsewhere/$id")
            assertThrows(id, FileNotFoundException::class.java) { app.contentResolver.openInputStream(uri) }
        }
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
    fun `Projectivy tells about idle, now playing and the app under the remote, and nothing that no feature uses`() {
        val service = app.packageManager
            .queryIntentServices(Intent("tv.projectivy.plugin.WALLPAPER_PROVIDER"), PackageManager.GET_META_DATA)
            .single().serviceInfo
        val used = listOf(TIME_ELAPSED, NOW_PLAYING_CHANGED, CARD_FOCUSED, LAUNCHER_IDLE_MODE_CHANGED)
        assertEquals(used.sum(), service.metaData.getInt("updateMode"))
    }

    @Test
    fun `what Projectivy tells is remembered until it says otherwise`() {
        callFrom(PROJECTIVY_PACKAGE)
        val service = bind()
        val told = listOf(
            Event.LauncherIdleModeChanged(isIdle = true),
            Event.NowPlayingChanged(isPlaying = true, title = "Song"),
            Event.CardFocused(title = "Films", packageName = "tv.films"),
            Event.LauncherIdleModeChanged(isIdle = false),
            Event.CardFocused(title = "Settings", packageName = null),
            Event.NowPlayingChanged(isPlaying = false),
        ).map {
            service.getWallpapers(it)
            app.launcher
        }

        val expected = listOf(
            Launcher(isIdle = true),
            Launcher(isIdle = true, isPlaying = true),
            Launcher(isIdle = true, isPlaying = true, focusedApp = "tv.films"),
            Launcher(isPlaying = true, focusedApp = "tv.films"),
            Launcher(isPlaying = true),
            Launcher(),
        )
        assertEquals(expected, told)
    }

    @Test
    fun `an event gets the clip that it brings, and the timer the next one`() {
        chooseClip()
        callFrom(PROJECTIVY_PACKAGE)
        val service = bind()

        assertEquals("nothing changes", emptyList<Any>(), service.getWallpapers(Event.CardFocused()))
        app.clipOfEvent = PlayingClip("forest-id", "Forest", app.clip!!.file)
        assertEquals("Forest", service.getWallpapers(Event.LauncherIdleModeChanged()).single().title)
        assertEquals("Sea", service.getWallpapers(Event.TimeElapsed).single().title)
    }

    @Test
    fun `the log is not filled by a remote that moves over the cards`() {
        chooseClip()
        callFrom(PROJECTIVY_PACKAGE)
        bind().getWallpapers(Event.CardFocused(title = "Films", packageName = "tv.films"))
        assertEquals(emptyList<Any>(), ShadowLog.getLogsForTag("Loopivy"))

        bind().getWallpapers(Event.LauncherIdleModeChanged(isIdle = true))
        assertEquals("Projectivy asked (16) and gets null", ShadowLog.getLogsForTag("Loopivy").single().msg)
    }

    @Test
    fun `clips are closed to every app without a grant`() {
        for (provider in listOf(clipProvider(), clipProvider("elsewhere"))) {
            assertFalse(provider.exported)
            assertTrue(provider.grantUriPermissions)
        }
    }

    @Test
    fun `a refused caller gets no access to the clip either`() {
        chooseClip()
        callFrom("com.example.other")

        assertThrows(SecurityException::class.java) { bind().getWallpapers(Event.TimeElapsed) }
        assertEquals(emptyList<Grant>(), app.grants)
        assertThrows(SecurityException::class.java) { bind().getWallpapers(Event.LauncherIdleModeChanged()) }
        assertEquals("an event of another app is not believed", Launcher(), app.launcher)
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
        app.clip = PlayingClip("some-id", "Sea", file)
        return file
    }

    /** The one that plays now. */
    private fun driveClip(): File {
        val video = drive.newFile("Lake.mp4").apply { writeBytes(byteArrayOf(4, 5, 6, 7)) }
        app.clip = PlayingClip("lake-id", "Lake", file = null)
        app.elsewhere = mapOf("lake-id" to video)
        return video
    }

    private fun clipProvider(name: String = "clips"): ProviderInfo =
        app.packageManager.resolveContentProvider("${app.packageName}.$name", PackageManager.GET_META_DATA)!!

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
        var clipOfEvent: PlayingClip? = null
        var launcher = Launcher()
        var elsewhere = emptyMap<String, File>()
        val grants = mutableListOf<Grant>()

        override fun grantUriPermission(toPackage: String, uri: Uri, modeFlags: Int) {
            grants += Grant(toPackage, uri, modeFlags)
        }

        override fun nextClip(): PlayingClip? = clip

        override fun clipAfter(event: Launcher.() -> Launcher): PlayingClip? {
            launcher = launcher.event()
            return clipOfEvent
        }

        override fun videoElsewhere(clipId: String): ParcelFileDescriptor? =
            elsewhere[clipId]?.let { ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY) }
    }

    private companion object {
        const val CALLER_UID = 10_123
    }
}
