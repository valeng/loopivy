package io.github.valeng.loopivy.media

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build

/** Only hardware counts: a wallpaper decoded by the processor would slow the whole launcher down. */
internal fun hardwareDecodersFor(mimeType: String): List<MediaCodecInfo> =
    allDecodersFor(mimeType).filter { it.isHardware }

/** With the slow ones that use the processor. The hardware comes first. */
internal fun allDecodersFor(mimeType: String): List<MediaCodecInfo> =
    MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
        .filter { !it.isEncoder && mimeType in it.supportedTypes }
        .sortedByDescending { it.isHardware }

internal val MediaCodecInfo.isHardware: Boolean
    get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) isHardwareAccelerated else !isSoftwareName(name)

/** Before Android 10 only the name tells them apart. These are the software decoders that TVs came with. */
internal fun isSoftwareName(name: String): Boolean =
    listOf("omx.google.", "omx.ffmpeg.", "c2.android.", "c2.google.").any(name.lowercase()::startsWith)
