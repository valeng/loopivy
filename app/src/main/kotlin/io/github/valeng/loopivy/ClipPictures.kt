package io.github.valeng.loopivy

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import io.github.valeng.loopivy.core.Clip
import io.github.valeng.loopivy.media.PictureSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The remote moves on faster than a weak TV can make large pictures. */
internal const val STAYS_MILLIS = 300L

/** Small pictures of all clips, and one large picture. A weak TV has no memory for more. [pictureOf] is slow. */
class ClipPictures(private val pictureOf: (Clip, PictureSize) -> Bitmap?) {
    private val small = mutableStateMapOf<String, ImageBitmap>()
    private var large by mutableStateOf<Pair<String, ImageBitmap>?>(null)

    /** One picture at a time, because a weak TV has few decoders and the wallpaper uses one. */
    private val oneAtATime = Mutex()

    /** The ids of the clips on the screen. Their pictures are made before the others. */
    var inSight: List<String> = emptyList()

    fun small(clip: Clip): ImageBitmap? = small[clip.id]

    /** The small one stands in until the large one is there. */
    fun largest(clip: Clip): ImageBitmap? = large?.takeIf { (id, _) -> id == clip.id }?.second ?: small(clip)

    /** Those that are there stay, and those of clips that are gone leave. */
    suspend fun loadSmall(all: List<Clip>) {
        small.keys.retainAll(all.map { it.id }.toSet())
        val missing = all.filterNot { it.id in small }.toMutableList()
        while (missing.isNotEmpty()) {
            val next = missing.find { it.id in inSight } ?: missing.first()
            missing -= next
            load(next, PictureSize.SMALL)?.let { small[next.id] = it }
        }
    }

    suspend fun loadLarge(clip: Clip) {
        delay(STAYS_MILLIS)
        load(clip, PictureSize.LARGE)?.let { large = clip.id to it }
    }

    private suspend fun load(clip: Clip, size: PictureSize): ImageBitmap? = oneAtATime.withLock {
        withContext(Dispatchers.IO) { pictureOf(clip, size) }?.asImageBitmap()
    }
}

/**
 * For all screens, for as long as Loopivy is open. A TV needs seconds to make the pictures, so no screen should make
 * them again. Without it, a screen has its own.
 */
val LocalClipPictures = staticCompositionLocalOf<ClipPictures?> { null }

/** The large picture is of [shown]. Without it there are only small ones. */
@Composable
fun rememberClipPictures(clips: Clips, shown: Clip? = null): ClipPictures {
    val pictures = LocalClipPictures.current ?: remember(clips) { ClipPictures(clips::pictureOf) }
    val all = clips.library.clips
    // One that was away can have none yet.
    LaunchedEffect(pictures, all, clips.elsewhere.away) { pictures.loadSmall(all) }
    LaunchedEffect(pictures, shown?.id) { if (shown != null) pictures.loadLarge(shown) }
    return pictures
}
