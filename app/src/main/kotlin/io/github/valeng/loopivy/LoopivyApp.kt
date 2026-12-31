package io.github.valeng.loopivy

import android.app.ActivityManager
import android.app.Application
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.content.getSystemService
import io.github.valeng.loopivy.companion.homeNetworkAddress
import io.github.valeng.loopivy.companion.openWebsite
import io.github.valeng.loopivy.core.Launcher
import io.github.valeng.loopivy.core.LibraryStore
import io.github.valeng.loopivy.core.LibraryUnreadableException
import io.github.valeng.loopivy.media.hdrOfScreen
import io.github.valeng.loopivy.media.requirePlayableFromAfar
import io.github.valeng.loopivy.provider.PlayingClip
import io.github.valeng.loopivy.provider.PlayingClipSource
import io.github.valeng.loopivy.provider.announceClipChange
import io.github.valeng.loopivy.shares.ComputerFinder
import io.github.valeng.loopivy.shares.FileServer
import io.github.valeng.loopivy.shares.TemporaryCopies
import io.github.valeng.loopivy.shares.Uncopied
import java.io.File
import java.net.HttpURLConnection

/** How much of a video from the network is in memory while it plays. */
private const val MEMORY_SHARE = 8
private const val FEWEST_PARTS = 8
private const val MOST_PARTS = 32

/** Holds the one open library, for the screens and for the service that Projectivy starts, and the running update. */
class LoopivyApp : Application(), PlayingClipSource {
    /** @throws LibraryUnreadableException each time, until the library can be read. */
    val clips: Clips by lazy {
        val copies = TemporaryCopies(File(cacheDir, "computers"), Uncopied(partsInMemory()))
        val handOver = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) HandOver(::asFile) else null
        val source = FarSource(computers, { requirePlayableFromAfar(it, hdrOfScreen(this)) }, phone = loopPhone)
        val far = FarVideos(source, copies, handOver)
        val store = LibraryStore.open(File(filesDir, "library"), onLoan = copies)
        Clips(this, store, elsewhere = Elsewhere(this, far, handOver), onChange = ::announceClipChange)
    }

    private val finder by lazy { ComputerFinder(::homeNetworkAddress) { Log.w("Loopivy", it) } }

    /** Shared folders on the home network. */
    val computers: Computers by lazy {
        Computers(getSharedPreferences("computers", MODE_PRIVATE), Vault(), finder::find) { address, signIn ->
            FileServer(address, signIn)
        }
    }

    /** The phone whose app shares videos with this TV. */
    val loopPhone: LoopPhone by lazy {
        // The development builds of both apps go together too.
        val id = packageName.replaceFirst("loopivy", "loopivy.phone")
        LoopPhone(id, getSharedPreferences("loop-phone", MODE_PRIVATE), finder::findPhone)
    }

    /** Tests have a GitHub of their own. */
    internal var openSite: (String) -> HttpURLConnection = ::openWebsite

    val dailyLook: DailyLook by lazy { DailyLook(this, { openSite(it) }) }

    val updates: Updates by lazy { Updates(this, { openSite(it) }, onLooked = dailyLook::userSaw) }

    override fun onCreate() {
        super.onCreate()
        dailyLook.plan()
    }

    /** Of 1 MB each. An eighth of what this TV gives an app: some 12 on one with 1 GB of memory. */
    private fun partsInMemory(): Int {
        val memory = checkNotNull(getSystemService<ActivityManager>()).memoryClass
        return (memory / MEMORY_SHARE).coerceIn(FEWEST_PARTS, MOST_PARTS)
    }

    override fun nextClip(): PlayingClip? = fromClips { next() }

    override fun clipAfter(event: Launcher.() -> Launcher): PlayingClip? = fromClips { clipAfter(event) }

    override fun videoElsewhere(clipId: String): ParcelFileDescriptor? = fromClips { open(clipId) }

    /** Not from the main thread. */
    fun lookForDrives() {
        fromClips { look() }
    }

    /** Projectivy keeps its wallpaper when the library cannot be read. The screen says what is wrong. */
    private inline fun <T> fromClips(ask: Clips.() -> T): T? = try {
        clips.ask()
    } catch (_: LibraryUnreadableException) {
        null
    }
}
