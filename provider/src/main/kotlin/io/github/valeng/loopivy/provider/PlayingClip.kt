package io.github.valeng.loopivy.provider

import android.content.Context
import android.content.Intent
import android.os.ParcelFileDescriptor
import androidx.core.content.FileProvider
import io.github.valeng.loopivy.core.Launcher
import java.io.File
import tv.projectivy.plugin.wallpaperprovider.api.Wallpaper
import tv.projectivy.plugin.wallpaperprovider.api.WallpaperProviderContract
import tv.projectivy.plugin.wallpaperprovider.api.WallpaperType

/** Relative to the app's files. `res/xml/clip_files.xml` lets Projectivy read from here and nowhere else. */
const val CLIPS_PATH: String = "library/clips"

/** The clip that should play now. [file] is in [CLIPS_PATH], or null when the video is not stored on the TV. */
class PlayingClip(val id: String, val name: String, val file: File?)

/** The app's `Application` class implements this, because Projectivy can start the service without any screen. */
interface PlayingClipSource {
    /**
     * Projectivy asks for the wallpaper, so a playlist moves on. Must be quick: local state only. Null keeps the
     * wallpaper that is showing.
     */
    fun nextClip(): PlayingClip?

    /**
     * Something happened on the TV, and [event] changes what we knew about it. Can come about once a second. Null when
     * the wallpaper stays: what plays goes on, and a playlist does not move.
     */
    fun clipAfter(event: Launcher.() -> Launcher): PlayingClip?

    /**
     * Projectivy opens the video of a clip that is not stored on the TV, only to read it. Null when it is away. May
     * wait for its drive or its computer.
     */
    fun videoElsewhere(clipId: String): ParcelFileDescriptor?
}

/** Call it after every change to the clips or the choice. Projectivy then asks again instead of using its cache. */
fun Context.announceClipChange() = sendBroadcast(
    Intent(WallpaperProviderContract.ACTION_WALLPAPER_PROVIDER_UPDATED)
        .setPackage(PROJECTIVY_PACKAGE)
        .putExtra(WallpaperProviderContract.EXTRA_PROVIDER_ID, getString(R.string.provider_uuid))
        .putExtra(
            WallpaperProviderContract.EXTRA_UPDATE_REASON,
            WallpaperProviderContract.UpdateReason.DATA_CHANGED,
        ),
)

/** Projectivy may read this one clip. Android forgets the permission at a restart, so each answer gives it again. */
internal fun Context.wallpaperOf(clip: PlayingClip): Wallpaper {
    val uri = clip.file?.let { FileProvider.getUriForFile(this, "$packageName.clips", it) } ?: elsewhereUri(clip.id)
    grantUriPermission(PROJECTIVY_PACKAGE, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return Wallpaper(uri.toString(), WallpaperType.VIDEO, title = clip.name)
}
