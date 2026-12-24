package io.github.valeng.loopivy.provider

import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import tv.projectivy.plugin.wallpaperprovider.api.Event
import tv.projectivy.plugin.wallpaperprovider.api.IWallpaperProviderService
import tv.projectivy.plugin.wallpaperprovider.api.Wallpaper

const val PROJECTIVY_PACKAGE: String = "com.spocky.projengmenu"

/** Answers Projectivy's requests. Every call must stay light: local state only. */
class LoopivyWallpaperService : Service() {
    override fun onBind(intent: Intent): IBinder = binder

    private val binder = object : IWallpaperProviderService.Stub() {
        /**
         * An empty list means "keep the wallpaper that is showing now". Never more than one clip, because Projectivy
         * would pick at random.
         */
        override fun getWallpapers(event: Event?): List<Wallpaper> = forProjectivy {
            listOfNotNull((application as PlayingClipSource).playingClip()?.let(application::wallpaperOf))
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
