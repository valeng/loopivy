package io.github.valeng.loopivy.media

import android.media.MediaCodecInfo.CodecCapabilities
import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaFormat
import org.robolectric.shadows.MediaCodecInfoBuilder
import org.robolectric.shadows.MediaCodecInfoBuilder.CodecCapabilitiesBuilder
import org.robolectric.shadows.ShadowMediaCodecList

internal const val H264 = MediaFormat.MIMETYPE_VIDEO_AVC
internal const val HEVC = MediaFormat.MIMETYPE_VIDEO_HEVC
internal const val AV1 = MediaFormat.MIMETYPE_VIDEO_AV1

private const val BLOCK = 16
private const val FULL_SPEED = 60

/** High enough that the limits below decide, not the level. Android reads both. */
private val TOP_LEVELS = mapOf(
    H264 to CodecProfileLevel.AVCLevel52,
    HEVC to CodecProfileLevel.HEVCMainTierLevel52,
    MediaFormat.MIMETYPE_VIDEO_VP9 to CodecProfileLevel.VP9Level52,
    AV1 to CodecProfileLevel.AV1Level52,
)

internal fun decoderName(software: Boolean) = if (software) "c2.android.video" else "OMX.vendor.video"

/**
 * Gives the fake TV a decoder that plays its largest size at [speed] frames per second.
 * Call it before the first check: Android reads the list of decoders once per process.
 */
internal fun addDecoder(
    mimeType: String,
    maxWidth: Int = 1920,
    maxHeight: Int = 1088,
    alignment: Int = 2,
    profile: Int = 1,
    software: Boolean = false,
    encoder: Boolean = false,
    speed: Int = FULL_SPEED,
) {
    val blocks = (maxWidth / BLOCK) * (maxHeight / BLOCK)
    val limits = MediaFormat.createVideoFormat(mimeType, maxWidth, maxHeight).apply {
        setString("size-range", "16x16-${maxWidth}x$maxHeight")
        setString("alignment", "${alignment}x$alignment")
        setString("block-size", "${BLOCK}x$BLOCK")
        setString("block-count-range", "1-$blocks")
        setString("blocks-per-second-range", "1-${blocks * speed}")
    }
    val capabilities = CodecCapabilitiesBuilder.newBuilder()
        .setMediaFormat(limits)
        .setIsEncoder(encoder)
        .setColorFormats(intArrayOf(CodecCapabilities.COLOR_FormatSurface))
        .setProfileLevels(arrayOf(profileLevel(profile, TOP_LEVELS[mimeType] ?: 1)))
        .build()
    ShadowMediaCodecList.addCodec(
        MediaCodecInfoBuilder.newBuilder()
            .setName(decoderName(software))
            .setIsEncoder(encoder)
            .setIsSoftwareOnly(software)
            .setIsHardwareAccelerated(!software)
            .setCapabilities(capabilities)
            .build(),
    )
}

internal fun video(
    mimeType: String,
    width: Int,
    height: Int,
    framesPerSecond: Int?,
    profile: Int? = null,
): MediaFormat = MediaFormat.createVideoFormat(mimeType, width, height).apply {
    framesPerSecond?.let { setInteger(MediaFormat.KEY_FRAME_RATE, it) }
    profile?.let { setInteger(MediaFormat.KEY_PROFILE, it) }
}

private fun profileLevel(profile: Int, level: Int) = CodecProfileLevel().also {
    it.profile = profile
    it.level = level
}
