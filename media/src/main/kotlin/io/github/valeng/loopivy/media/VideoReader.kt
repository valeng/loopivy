package io.github.valeng.loopivy.media

import android.media.MediaFormat
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.FileDataSource
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.mkv.MatroskaExtractor
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import androidx.media3.extractor.mp4.Mp4Extractor
import androidx.media3.extractor.text.SubtitleParser
import androidx.media3.extractor.ts.TsExtractor
import androidx.media3.inspector.MediaExtractorCompat
import java.io.File
import java.io.IOException

/**
 * Opens [file] at its first frame. Media3 reads and writes the files here, because it works the same on every TV:
 * Android's own muxer does not write HEVC before Android 7, or AV1 before Android 12.
 */
@OptIn(UnstableApi::class)
internal fun <T> readVideo(file: File, action: (MediaExtractorCompat, MediaFormat) -> T): T {
    val extractor = MediaExtractorCompat(::extractors, FileDataSource.Factory())
    try {
        extractor.open(file)
        val track = (0 until extractor.trackCount)
            .firstOrNull { extractor.getTrackFormat(it).mimeType.startsWith("video/") }
            ?: throw ClipCutException("No video in $file")
        extractor.selectTrack(track)
        return action(extractor, extractor.getTrackFormat(track))
    } finally {
        extractor.release()
    }
}

@OptIn(UnstableApi::class)
private fun MediaExtractorCompat.open(file: File) = try {
    setDataSource(Uri.fromFile(file), 0)
} catch (e: IOException) {
    throw ClipCutException("Cannot read $file", e)
}

/** For the files that the phone page lets in. */
@OptIn(UnstableApi::class)
internal fun extractors(): Array<Extractor> = arrayOf(
    Mp4Extractor(SubtitleParser.Factory.UNSUPPORTED),
    FragmentedMp4Extractor(SubtitleParser.Factory.UNSUPPORTED),
    MatroskaExtractor(SubtitleParser.Factory.UNSUPPORTED),
    TsExtractor(SubtitleParser.Factory.UNSUPPORTED),
)
