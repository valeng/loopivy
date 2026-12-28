package io.github.valeng.loopivy.media

import android.media.MediaDataSource
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.FileDataSource
import androidx.media3.datasource.MediaDataSourceAdapter
import java.io.File
import java.io.IOException

/**
 * Where the bytes of a video are. Media3 takes a problem with reading them for the end of the video, so [problem] says
 * whether there was one.
 */
@OptIn(UnstableApi::class)
class VideoPlace(
    internal val uri: Uri,
    internal val data: DataSource.Factory,
    internal val problem: () -> IOException? = { null },
) {
    /** Without the rest of a web address, which can hold a key. */
    override fun toString() = uri.path.orEmpty()
}

@OptIn(UnstableApi::class)
internal fun placeOf(file: File) = VideoPlace(Uri.fromFile(file), FileDataSource.Factory())

@OptIn(UnstableApi::class)
internal fun placeOf(video: MediaDataSource) = VideoPlace(Uri.EMPTY, { MediaDataSourceAdapter(video, true) })
