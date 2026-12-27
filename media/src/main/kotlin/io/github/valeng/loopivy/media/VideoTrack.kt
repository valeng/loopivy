package io.github.valeng.loopivy.media

import android.annotation.SuppressLint
import android.media.MediaFormat

internal val MediaFormat.mimeType: String get() = getString(MediaFormat.KEY_MIME).orEmpty()

internal val MediaFormat.width: Int get() = getInteger(MediaFormat.KEY_WIDTH)

internal val MediaFormat.height: Int get() = getInteger(MediaFormat.KEY_HEIGHT)

/** Null when the file does not say. Android reports 0 for one long still picture, which says nothing either. */
internal val MediaFormat.framesPerSecond: Int?
    get() = if (containsKey(MediaFormat.KEY_FRAME_RATE)) {
        getInteger(MediaFormat.KEY_FRAME_RATE).takeIf { it > 0 }
    } else {
        null
    }

/** Null without HDR. Android 6 does not report the colour transfer, so there only Dolby Vision is recognised. */
@get:SuppressLint("InlinedApi") // The keys and values are plain text and numbers, read only when present.
internal val MediaFormat.hdr: Hdr?
    get() = when {
        mimeType == MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION -> Hdr.DOLBY_VISION
        !containsKey(MediaFormat.KEY_COLOR_TRANSFER) -> null
        else -> when (getInteger(MediaFormat.KEY_COLOR_TRANSFER)) {
            MediaFormat.COLOR_TRANSFER_ST2084 -> Hdr.HDR10
            MediaFormat.COLOR_TRANSFER_HLG -> Hdr.HLG
            else -> null
        }
    }

/** The name people know, or the technical one. */
@get:SuppressLint("InlinedApi") // Plain text.
internal val MediaFormat.codecName: String
    get() = when (mimeType) {
        MediaFormat.MIMETYPE_VIDEO_AVC -> "H.264"
        MediaFormat.MIMETYPE_VIDEO_HEVC -> "HEVC"
        MediaFormat.MIMETYPE_VIDEO_AV1 -> "AV1"
        MediaFormat.MIMETYPE_VIDEO_VP9 -> "VP9"
        else -> mimeType.substringAfter('/').uppercase()
    }
