package io.github.valeng.loopivy.media

import android.content.Context
import android.media.MediaFormat
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.Clock
import androidx.media3.common.util.MediaFormatUtil
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.FileDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.muxer.Mp4Muxer
import androidx.media3.muxer.Muxer
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultDecoderFactory
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExoPlayerAssetLoader
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.google.common.collect.ImmutableList
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

private const val LOG_TAG = "Loopivy"
private const val MICROS_PER_BYTE = 8_000_000L
private const val PERCENT = 100
private const val LOOK_EVERY_MILLIS = 200L

/** A slow TV first has to go through everything from the last keyframe to the start, without anything to write. */
private const val STUCK_AFTER_MILLIS = 60_000L

/**
 * Media3 stops at the first frame after the end, but the last ones before it can be stored behind that one. So it reads
 * on for longer than any group of such frames lasts, and [Mp4File] leaves out what is too much.
 */
private const val READ_ON_MICROS = 1_000_000L

/** Good H.264 from a TV's own chip: 6 Mbit/s at 1080p and 30 pictures per second. See `docs/ENCODING.md`. */
private const val BITS_PER_PIXEL = 0.1
private const val USUAL_SPEED = 30.0

/** H.264 needs more than newer codecs, and making a video anew costs some more. */
private const val TIMES_THE_ORIGINAL = 2L

/** This TV cannot make a part of a clip anew. [code] says where it went wrong, for a bug report. */
class ExactCutException(val code: String, cause: Throwable) : IOException("No exact cut: $code", cause)

/** Makes the video anew, as H.264: every TV can make and play that. Use [exactCut], which avoids it when possible. */
@OptIn(UnstableApi::class)
internal class ExactCut(
    private val context: Context,
    private val file: File,
    private val startMicros: Long,
    private val endMicros: Long,
) : Cut {
    private val bitsPerSecond = readVideo(file) { _, format ->
        if (!format.containsKey(MediaFormat.KEY_DURATION)) throw ClipCutException("No duration in $file")
        val seconds = format.getLong(MediaFormat.KEY_DURATION).toDouble() / C.MICROS_PER_SECOND
        val video = MediaFormatUtil.createFormatFromMediaFormat(format)
        bitsPerSecond(video, (file.length() * Byte.SIZE_BITS / seconds).toLong())
            .also { Log.i(LOG_TAG, "Exact cut of ${Format.toLogString(video)} at $it bit/s") }
    }

    override val sizeBytes: Long = bitsPerSecond * (endMicros - startMicros) / MICROS_PER_BYTE

    override fun writeTo(output: FileOutputStream, onProgress: (Long) -> Unit) =
        Export { transformerTo(output) }.use { export ->
            val part = partOf(file, startMicros, endMicros + READ_ON_MICROS)
            export.start(EditedMediaItem.Builder(part).setRemoveAudio(true).build())
            while (!export.isDoneWithin(LOOK_EVERY_MILLIS)) onProgress(sizeBytes * export.percent() / PERCENT)
            onProgress(sizeBytes)
        }

    private fun transformerTo(output: FileOutputStream): Transformer {
        val encoding = VideoEncoderSettings.Builder().setBitrate(bitsPerSecond).build()
        return Transformer.Builder(context)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAssetLoaderFactory(
                ExoPlayerAssetLoader.Factory(
                    context,
                    DefaultDecoderFactory.Builder(context).build(),
                    Clock.DEFAULT,
                    partReader(),
                ),
            )
            .setEncoderFactory(
                DefaultEncoderFactory.Builder(context).setRequestedVideoEncoderSettings(encoding).build(),
            )
            .setMuxerFactory(Mp4FileFactory(output, endMicros - startMicros))
            .setMaxDelayBetweenMuxerSamplesMs(STUCK_AFTER_MILLIS)
            .setUsePlatformDiagnostics(false)
            .build()
    }
}

@OptIn(UnstableApi::class)
internal fun partOf(file: File, startMicros: Long, endMicros: Long): MediaItem {
    val clipping = MediaItem.ClippingConfiguration.Builder()
        .setStartPositionUs(startMicros).setEndPositionUs(endMicros).build()
    return MediaItem.Builder().setUri(Uri.fromFile(file)).setClippingConfiguration(clipping).build()
}

/** The simpler `ProgressiveMediaSource` reads the whole file, whatever the item says. */
@OptIn(UnstableApi::class)
internal fun partReader(): MediaSource.Factory = DefaultMediaSourceFactory(FileDataSource.Factory(), ::extractors)

/** For a clip that has [originalBitsPerSecond], with its sound. */
@OptIn(UnstableApi::class)
internal fun bitsPerSecond(video: Format, originalBitsPerSecond: Long): Int {
    val speed = if (video.frameRate > 0) video.frameRate.toDouble() else USUAL_SPEED
    val enough = video.width * video.height * speed * BITS_PER_PIXEL
    return minOf(enough.toLong(), originalBitsPerSecond * TIMES_THE_ORIGINAL).toInt()
}

/** Media3 asks for a place in the file system, but the file is open already. It makes the frames in their order. */
@OptIn(UnstableApi::class)
private class Mp4FileFactory(private val output: FileOutputStream, private val lengthMicros: Long) : Muxer.Factory {
    override fun create(path: String): Muxer = Mp4File(output, lengthMicros)

    override fun getSupportedSampleMimeTypes(trackType: Int): ImmutableList<String> =
        if (trackType == C.TRACK_TYPE_VIDEO) Mp4Muxer.SUPPORTED_VIDEO_SAMPLE_MIME_TYPES else ImmutableList.of()
}

/** For the TV's log: which encoder did it, and what came out. */
@OptIn(UnstableApi::class)
private fun ExportResult.summary(): String =
    "$videoEncoderName, ${width}x$height, $videoFrameCount frames, $averageVideoBitrate bit/s"

/** One run of a [Transformer], which only listens on a thread of its own. Closing it stops the run. */
@OptIn(UnstableApi::class)
private class Export(create: () -> Transformer) : Transformer.Listener, Closeable {
    private val thread = HandlerThread("exact-cut").apply { start() }
    private val transformer = onThread(create)
    private val ended = CountDownLatch(1)

    @Volatile
    private var problem: ExportException? = null

    fun start(part: EditedMediaItem) = onThread {
        transformer.addListener(this)
        transformer.start(part, "")
    }

    /** @throws ExactCutException when it went wrong. */
    fun isDoneWithin(millis: Long): Boolean {
        val done = ended.await(millis, TimeUnit.MILLISECONDS)
        problem?.let { throw ExactCutException(it.errorCodeName, it) }
        return done
    }

    fun percent(): Int = onThread {
        val progress = ProgressHolder()
        if (transformer.getProgress(progress) == Transformer.PROGRESS_STATE_AVAILABLE) progress.progress else 0
    }

    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
        Log.i(LOG_TAG, "Exact cut: ${exportResult.summary()}")
        ended.countDown()
    }

    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
        Log.w(LOG_TAG, "No exact cut: ${exportResult.summary()}", exportException)
        problem = exportException
        ended.countDown()
    }

    override fun close() {
        onThread(transformer::cancel)
        thread.quitSafely()
    }

    private fun <T> onThread(action: () -> T): T = FutureTask(action).also { Handler(thread.looper).post(it) }.get()
}
