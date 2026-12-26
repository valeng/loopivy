/* The bridge between H264Encoder.kt and x264. Copyright (C) the Loopivy authors. Licence: GPL-3.0-only. */
#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <x264.h>

#define NATIVE(name) Java_io_github_valeng_loopivy_media_X264_##name

/* Every 2 seconds a clip can be cut again without loss. */
#define KEYFRAME_SECONDS 2

typedef struct {
    x264_t *x264;
    x264_picture_t picture;
    int width, height;
    uint8_t *line; /* Two lines of a decoder's frame. */
} Encoder;

static Encoder *from(jlong handle) { return (Encoder *) (intptr_t) handle; }

static void destroy(Encoder *encoder) {
    if (encoder->x264) x264_encoder_close(encoder->x264);
    x264_picture_clean(&encoder->picture);
    free(encoder->line);
    free(encoder);
}

/* colors: primaries, transfer and matrix by their numbers in the H.264 standard, and 1 for the full range. */
JNIEXPORT jlong JNICALL NATIVE(open)(JNIEnv *env, jclass self, jint width, jint height, jfloat framesPerSecond,
                                     jfloat quality, jint maxKilobitsPerSecond, jintArray colors) {
    jint color[4];
    (*env)->GetIntArrayRegion(env, colors, 0, 4, color);
    x264_param_t param;
    if (x264_param_default_preset(&param, "superfast", NULL) < 0) return 0;
    param.i_log_level = X264_LOG_NONE;
    param.i_csp = X264_CSP_NV12;
    param.i_width = width;
    param.i_height = height;
    param.i_fps_num = (uint32_t) (framesPerSecond * 1000 + 0.5f);
    param.i_fps_den = 1000;
    param.i_timebase_num = 1;
    param.i_timebase_den = 1000000;
    param.b_vfr_input = 1;
    param.i_keyint_max = (int) (framesPerSecond * KEYFRAME_SECONDS + 0.5f);
    param.i_bframe = 0; /* So the frames come out in the order they show. */
    param.b_repeat_headers = 0;
    param.b_annexb = 1;
    param.rc.i_rc_method = X264_RC_CRF;
    param.rc.f_rf_constant = quality;
    param.rc.i_vbv_max_bitrate = maxKilobitsPerSecond;
    param.rc.i_vbv_buffer_size = maxKilobitsPerSecond;
    param.vui.i_colorprim = color[0];
    param.vui.i_transfer = color[1];
    param.vui.i_colmatrix = color[2];
    param.vui.b_fullrange = color[3];
    if (x264_param_apply_profile(&param, "high") < 0) return 0;

    Encoder *encoder = calloc(1, sizeof *encoder);
    if (!encoder) return 0;
    encoder->width = width;
    encoder->height = height;
    encoder->line = malloc((size_t) width * 4);
    if (encoder->line && x264_picture_alloc(&encoder->picture, X264_CSP_NV12, width, height) == 0) {
        encoder->x264 = x264_encoder_open(&param);
    }
    if (!encoder->x264) {
        destroy(encoder);
        return 0;
    }
    return (jlong) (intptr_t) encoder;
}

/* The sequence (7) or picture (8) parameters that a player needs before the first frame. */
JNIEXPORT jbyteArray JNICALL NATIVE(parameters)(JNIEnv *env, jclass self, jlong handle, jint type) {
    x264_nal_t *nals;
    int count;
    if (x264_encoder_headers(from(handle)->x264, &nals, &count) < 0) return NULL;
    for (int i = 0; i < count; i++) {
        if (nals[i].i_type != type) continue;
        jbyteArray bytes = (*env)->NewByteArray(env, nals[i].i_payload);
        if (bytes) (*env)->SetByteArrayRegion(env, bytes, 0, nals[i].i_payload, (const jbyte *) nals[i].p_payload);
        return bytes;
    }
    return NULL;
}

/*
 * A decoder's memory is slow to read, so each line is copied whole, and only once. With 2 bytes per sample, a frame has
 * 10 bits and the high byte comes last. H.264 for a TV has 8 bits, which are the ones in that byte.
 */
static void copy_luma(Encoder *encoder, const uint8_t *from, int stride, int bytes) {
    for (int y = 0; y < encoder->height; y++, from += stride) {
        uint8_t *to = encoder->picture.img.plane[0] + (intptr_t) y * encoder->picture.img.i_stride[0];
        if (bytes == 1) {
            memcpy(to, from, encoder->width);
        } else {
            memcpy(encoder->line, from, (size_t) encoder->width * 2);
            for (int x = 0; x < encoder->width; x++) to[x] = encoder->line[x * 2 + 1];
        }
    }
}

/* step: the bytes from one sample to the next. Most decoders put blue and red side by side, some apart. */
static void copy_chroma(Encoder *encoder, const uint8_t *blue, const uint8_t *red, int stride, int step, int bytes) {
    int side_by_side = step == 2 * bytes && (red - blue == bytes || blue - red == bytes);
    const uint8_t *first = blue < red ? blue : red;
    size_t span = (size_t) (encoder->width / 2 - 1) * step + bytes;
    uint8_t *blues = encoder->line, *reds = encoder->line + (size_t) encoder->width * 2;
    if (side_by_side) {
        blues = encoder->line + (blue - first);
        reds = encoder->line + (red - first);
    }
    for (int y = 0; y < encoder->height / 2; y++) {
        intptr_t row = (intptr_t) y * stride;
        uint8_t *to = encoder->picture.img.plane[1] + (intptr_t) y * encoder->picture.img.i_stride[1];
        if (side_by_side) {
            memcpy(encoder->line, first + row, (size_t) encoder->width * bytes);
        } else {
            memcpy(blues, blue + row, span);
            memcpy(reds, red + row, span);
        }
        for (int x = 0; x < encoder->width / 2; x++) {
            to[x * 2] = blues[x * step + bytes - 1];
            to[x * 2 + 1] = reds[x * step + bytes - 1];
        }
    }
}

/* layout: where the brightness, blue and red start, the bytes per line of each kind, and the step between colours. */
JNIEXPORT void JNICALL NATIVE(fill)(JNIEnv *env, jclass self, jlong handle, jobject luma, jobject blue, jobject red,
                                    jintArray layout, jint bytes) {
    Encoder *encoder = from(handle);
    jint at[6];
    (*env)->GetIntArrayRegion(env, layout, 0, 6, at);
    copy_luma(encoder, (const uint8_t *) (*env)->GetDirectBufferAddress(env, luma) + at[0], at[3], bytes);
    copy_chroma(encoder, (const uint8_t *) (*env)->GetDirectBufferAddress(env, blue) + at[1],
                (const uint8_t *) (*env)->GetDirectBufferAddress(env, red) + at[2], at[4], at[5], bytes);
}

/*
 * Encodes the filled frame, or with a time below 0 one of those still inside. Returns the bytes in out, 0 when nothing
 * is ready, or a number below 0 when it failed. about: the frame's time, 1 for a keyframe, and how many are still inside.
 */
JNIEXPORT jint JNICALL NATIVE(encode)(JNIEnv *env, jclass self, jlong handle, jlong time, jobject out,
                                      jlongArray about) {
    Encoder *encoder = from(handle);
    x264_nal_t *nals;
    x264_picture_t result;
    int count;
    encoder->picture.i_pts = time;
    int size = x264_encoder_encode(encoder->x264, &nals, &count, time < 0 ? NULL : &encoder->picture, &result);
    if (size > (*env)->GetDirectBufferCapacity(env, out)) return -1;
    if (size > 0) memcpy((*env)->GetDirectBufferAddress(env, out), nals[0].p_payload, size);
    jlong said[3] = {size > 0 ? result.i_pts : 0, size > 0 && result.b_keyframe,
                     x264_encoder_delayed_frames(encoder->x264)};
    (*env)->SetLongArrayRegion(env, about, 0, 3, said);
    return size;
}

JNIEXPORT void JNICALL NATIVE(close)(JNIEnv *env, jclass self, jlong handle) { destroy(from(handle)); }
