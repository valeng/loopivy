package io.github.valeng.loopivy.media

import android.media.MediaFormat
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.mkv.MatroskaExtractor
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import androidx.media3.extractor.mp4.Mp4Extractor
import androidx.media3.extractor.text.SubtitleParser
import androidx.media3.extractor.ts.TsExtractor
import androidx.media3.inspector.MediaExtractorCompat
import java.io.File
import java.io.IOException

@OptIn(UnstableApi::class)
internal fun <T> readVideo(file: File, action: (MediaExtractorCompat, MediaFormat) -> T): T =
    readVideo(placeOf(file), action)

@OptIn(UnstableApi::class)
internal fun <T> readVideo(place: VideoPlace, action: (MediaExtractorCompat, MediaFormat) -> T): T {
    val result = try {
        openVideo(place, action)
    } catch (e: ClipCutException) {
        throw place.problem() ?: e
    }
    place.problem()?.let { throw it }
    return result
}

/**
 * Opens the video at its first frame. Media3 reads and writes the files here, because it works the same on every TV:
 * Android's own muxer does not write HEVC before Android 7, or AV1 before Android 12.
 */
@OptIn(UnstableApi::class)
private fun <T> openVideo(place: VideoPlace, action: (MediaExtractorCompat, MediaFormat) -> T): T {
    val extractor = MediaExtractorCompat(::extractors, place.data)
    try {
        extractor.open(place)
        val track = (0 until extractor.trackCount)
            .firstOrNull { extractor.getTrackFormat(it).mimeType.startsWith("video/") }
            ?: throw ClipCutException("No video in $place")
        extractor.selectTrack(track)
        return action(extractor, extractor.getTrackFormat(track))
    } finally {
        extractor.release()
    }
}

@OptIn(UnstableApi::class)
private fun MediaExtractorCompat.open(place: VideoPlace) = try {
    setDataSource(place.uri, 0)
} catch (e: IOException) {
    throw ClipCutException("Cannot read $place", e)
}

/** For the files that the phone page lets in. */
@OptIn(UnstableApi::class)
private fun extractors(): Array<Extractor> = arrayOf(
    Mp4Extractor(SubtitleParser.Factory.UNSUPPORTED),
    FragmentedMp4Extractor(SubtitleParser.Factory.UNSUPPORTED),
    MatroskaExtractor(SubtitleParser.Factory.UNSUPPORTED),
    TsExtractor(SubtitleParser.Factory.UNSUPPORTED),
)
