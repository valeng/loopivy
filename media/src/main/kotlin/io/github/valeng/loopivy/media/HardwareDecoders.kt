package io.github.valeng.loopivy.media

import android.media.MediaCodecInfo
import android.media.MediaCodecInfo.CodecCapabilities
import android.media.MediaCodecList
import android.os.Build

/** Only hardware counts: a wallpaper decoded by the processor would slow the whole launcher down. */
internal fun hardwareDecodersFor(mimeType: String): List<CodecCapabilities> =
    MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
        .filter { !it.isEncoder && it.isHardware }
        .flatMap { codec -> codec.supportedTypes.filter { it == mimeType }.map(codec::getCapabilitiesForType) }

private val MediaCodecInfo.isHardware: Boolean
    get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) isHardwareAccelerated else !isSoftwareName(name)

/** Before Android 10 only the name tells them apart. These are the software decoders that TVs came with. */
internal fun isSoftwareName(name: String): Boolean =
    listOf("omx.google.", "omx.ffmpeg.", "c2.android.", "c2.google.").any(name.lowercase()::startsWith)
