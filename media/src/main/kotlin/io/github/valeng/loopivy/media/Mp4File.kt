package io.github.valeng.loopivy.media

import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.Metadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.container.Mp4OrientationData
import androidx.media3.muxer.BufferInfo
import androidx.media3.muxer.Mp4Muxer
import androidx.media3.muxer.Muxer
import androidx.media3.muxer.SeekableMuxerOutput
import java.io.FileOutputStream
import java.nio.ByteBuffer

/**
 * An MP4 file with only the video, the right way up. The caller still has to make sure that it is on the disk.
 *
 * It leaves out what shows after [lengthMicros]. That is only right for frames that come in the order they show.
 */
@OptIn(UnstableApi::class)
internal class Mp4File private constructor(private val mp4: Mp4Muxer, private val lengthMicros: Long) : Muxer by mp4 {
    // Media3 would keep 400 kB free at the start of the file, for a web stream that starts sooner.
    constructor(output: FileOutputStream, lengthMicros: Long = Long.MAX_VALUE) :
        this(Mp4Muxer.Builder(KeptOpen(output)).setAttemptStreamableOutputEnabled(false).build(), lengthMicros)

    /** The muxer does not take the rotation from the format. A phone turns most of its videos this way. */
    override fun addTrack(format: Format): Int {
        mp4.addMetadataEntry(Mp4OrientationData(format.rotationDegrees))
        return mp4.addTrack(format)
    }

    override fun writeSampleData(trackId: Int, byteBuffer: ByteBuffer, bufferInfo: BufferInfo) {
        if (bufferInfo.presentationTimeUs < lengthMicros) mp4.writeSampleData(trackId, byteBuffer, bufferInfo)
    }

    /** Such as the place where a phone filmed it, which a wallpaper does not need. */
    override fun addMetadataEntry(metadataEntry: Metadata.Entry) = Unit
}

@OptIn(UnstableApi::class)
private class KeptOpen(output: FileOutputStream) : SeekableMuxerOutput by SeekableMuxerOutput.of(output) {
    override fun close() = Unit
}
