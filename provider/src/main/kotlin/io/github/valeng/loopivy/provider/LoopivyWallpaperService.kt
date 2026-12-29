package io.github.valeng.loopivy.provider

import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import android.util.Log
import io.github.valeng.loopivy.core.Launcher
import tv.projectivy.plugin.wallpaperprovider.api.Event
import tv.projectivy.plugin.wallpaperprovider.api.IWallpaperProviderService
import tv.projectivy.plugin.wallpaperprovider.api.Wallpaper

const val PROJECTIVY_PACKAGE: String = "com.spocky.projengmenu"

/** Enough of a clip's id to tell it from the others. */
private const val ID_START = 8

/** What it tells about the TV. Null for the timer, which only asks. */
private fun Event.news(): (Launcher.() -> Launcher)? = when (this) {
    is Event.LauncherIdleModeChanged -> ({ copy(isIdle = this@news.isIdle) })
    is Event.NowPlayingChanged -> ({ copy(isPlaying = this@news.isPlaying) })
    is Event.CardFocused -> ({ copy(focusedApp = packageName) })
    is Event.ProgramCardFocused, is Event.TimeElapsed -> null
}

/** Answers Projectivy's requests. Every call must stay light: local state only. */
class LoopivyWallpaperService : Service() {
    override fun onBind(intent: Intent): IBinder = binder

    private val binder = object : IWallpaperProviderService.Stub() {
        /**
         * An empty list means "keep the wallpaper that is showing now". Never more than one clip, because Projectivy
         * would pick at random.
         */
        override fun getWallpapers(event: Event?): List<Wallpaper> = forProjectivy {
            val source = application as PlayingClipSource
            val news = event?.news()
            val clip = if (news == null) source.nextClip() else source.clipAfter(news)
            // For a report about clips that change too often or never. A clip's name is private, its file is not.
            // The remote can move to another card every second, and mostly changes nothing.
            if (clip != null || event !is Event.CardFocused) {
                Log.i("Loopivy", "Projectivy asked (${event?.eventType}) and gets ${clip?.file?.name?.take(ID_START)}")
            }
            listOfNotNull(clip?.let(application::wallpaperOf))
        }

        override fun getPreferences(): String = forProjectivy { "" }

        override fun setPreferences(params: String?) = forProjectivy { }
    }

    /** The service is exported, so any app can bind to it. Only Projectivy gets an answer. */
    private inline fun <T> forProjectivy(answer: () -> T): T {
        val callers = packageManager.getPackagesForUid(Binder.getCallingUid()).orEmpty()
        if (PROJECTIVY_PACKAGE !in callers) throw SecurityException("Only Projectivy may call Loopivy.")
        return answer()
    }
}
