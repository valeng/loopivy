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
    int source_width, source_height; /* Of the decoder's frames. The same, or larger. */
    uint8_t *line;                   /* Two lines of a decoder's frame. */
    uint8_t *samples;                /* One line of it with 8 bits, and blue and red side by side. */
    float *sums;                     /* A line of the smaller picture while it is made. */
} Encoder;

static Encoder *from(jlong handle) { return (Encoder *) (intptr_t) handle; }

static void destroy(Encoder *encoder) {
    if (encoder->x264) x264_encoder_close(encoder->x264);
    x264_picture_clean(&encoder->picture);
    free(encoder->line);
    free(encoder->samples);
    free(encoder->sums);
    free(encoder);
}

/*
 * sizes: the width and height of the video, and those of the decoder's frames.
 * colors: primaries, transfer and matrix by their numbers in the H.264 standard, and 1 for the full range.
 */
JNIEXPORT jlong JNICALL NATIVE(open)(JNIEnv *env, jclass self, jintArray sizes, jfloat framesPerSecond, jfloat quality,
                                     jint maxKilobitsPerSecond, jintArray colors) {
    jint size[4], color[4];
    (*env)->GetIntArrayRegion(env, sizes, 0, 4, size);
    (*env)->GetIntArrayRegion(env, colors, 0, 4, color);
    x264_param_t param;
    if (x264_param_default_preset(&param, "superfast", NULL) < 0) return 0;
    param.i_log_level = X264_LOG_NONE;
    param.i_csp = X264_CSP_NV12;
    param.i_width = size[0];
    param.i_height = size[1];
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
    encoder->width = size[0];
    encoder->height = size[1];
    encoder->source_width = size[2];
    encoder->source_height = size[3];
    encoder->line = malloc((size_t) size[2] * 4);
    encoder->samples = malloc((size_t) size[2]);
    encoder->sums = malloc((size_t) size[0] * sizeof(float));
    if (encoder->line && encoder->samples && encoder->sums &&
        x264_picture_alloc(&encoder->picture, X264_CSP_NV12, size[0], size[1]) == 0) {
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

/* A decoder's frame. stride: from one line to the next. step: from one blue sample to the next, and the same for red. */
typedef struct {
    const uint8_t *luma, *blue, *red;
    intptr_t luma_stride, chroma_stride;
    int step, bytes;
} Frame;

typedef void (*ReadLine)(Encoder *encoder, const Frame *frame, int y, uint8_t *to);

/*
 * A decoder's memory is slow to read, so each line is copied whole, and only once. With 2 bytes per sample, a frame has
 * 10 bits and the high byte comes last. H.264 for a TV has 8 bits, which are the ones in that byte.
 */
static void read_luma(Encoder *encoder, const Frame *frame, int y, uint8_t *to) {
    const uint8_t *from = frame->luma + y * frame->luma_stride;
    size_t width = (size_t) encoder->source_width;
    if (frame->bytes == 1) {
        memcpy(to, from, width);
    } else {
        memcpy(encoder->line, from, width * 2);
        for (size_t x = 0; x < width; x++) to[x] = encoder->line[x * 2 + 1];
    }
}

/* Most decoders put blue and red side by side, some apart. */
static void read_chroma(Encoder *encoder, const Frame *frame, int y, uint8_t *to) {
    const uint8_t *blue = frame->blue + y * frame->chroma_stride, *red = frame->red + y * frame->chroma_stride;
    int width = encoder->source_width / 2, step = frame->step, bytes = frame->bytes;
    uint8_t *blues = encoder->line, *reds = encoder->line + (size_t) encoder->source_width * 2;
    if (step == 2 * bytes && (red - blue == bytes || blue - red == bytes)) {
        const uint8_t *first = blue < red ? blue : red;
        blues = encoder->line + (blue - first);
        reds = encoder->line + (red - first);
        memcpy(encoder->line, first, (size_t) width * step);
    } else {
        size_t span = (size_t) (width - 1) * step + bytes;
        memcpy(blues, blue, span);
        memcpy(reds, red, span);
    }
    for (int x = 0; x < width; x++) {
        to[x * 2] = blues[x * step + bytes - 1];
        to[x * 2 + 1] = reds[x * step + bytes - 1];
    }
}

/*
 * Adds a line of "from" dots to the sums of a line of "to" dots, which are fewer. Seen in small units, an old dot is
 * "to" of them wide and a new one "from", so an old dot belongs to one new dot or to two.
 */
static void add_line(const uint8_t *line, int channels, int from, int to, int weight, float *sums) {
    for (int c = 0; c < channels; c++) {
        const uint8_t *sample = line + c;
        float *sum = sums + c;
        int part = 0, room = from;
        for (int x = 0; x < from; x++, sample += channels) {
            if (room > to) {
                part += *sample * to;
                room -= to;
            } else {
                *sum += (float) weight * (float) (part + *sample * room);
                sum += channels;
                part = *sample * (to - room);
                room += from - to;
            }
        }
    }
}

/* Each new dot becomes the average of all that it covers. channels: 1 for the brightness, 2 for blue and red. */
static void fill_plane(Encoder *encoder, const Frame *frame, ReadLine read, int channels) {
    uint8_t *to = encoder->picture.img.plane[channels - 1];
    int stride = encoder->picture.img.i_stride[channels - 1];
    int width = encoder->width / channels, height = encoder->height / channels;
    int from_width = encoder->source_width / channels, from_height = encoder->source_height / channels;
    if (width == from_width && height == from_height) {
        for (int y = 0; y < height; y++) read(encoder, frame, y, to + (intptr_t) y * stride);
        return;
    }
    size_t samples = (size_t) width * channels;
    float share = 1.0f / ((float) from_width * (float) from_height);
    int room = from_height;
    memset(encoder->sums, 0, samples * sizeof(float));
    for (int y = 0; y < from_height; y++) {
        read(encoder, frame, y, encoder->samples);
        if (room > height) {
            add_line(encoder->samples, channels, from_width, width, height, encoder->sums);
            room -= height;
            continue;
        }
        add_line(encoder->samples, channels, from_width, width, room, encoder->sums);
        for (size_t x = 0; x < samples; x++) to[x] = (uint8_t) (encoder->sums[x] * share + 0.5f);
        to += stride;
        memset(encoder->sums, 0, samples * sizeof(float));
        if (height > room) add_line(encoder->samples, channels, from_width, width, height - room, encoder->sums);
        room += from_height - height;
    }
}

/* layout: where the brightness, blue and red start, the bytes per line of each kind, and the step between colours. */
JNIEXPORT void JNICALL NATIVE(fill)(JNIEnv *env, jclass self, jlong handle, jobject luma, jobject blue, jobject red,
                                    jintArray layout, jint bytes) {
    Encoder *encoder = from(handle);
    jint at[6];
    (*env)->GetIntArrayRegion(env, layout, 0, 6, at);
    Frame frame = {
        .luma = (const uint8_t *) (*env)->GetDirectBufferAddress(env, luma) + at[0],
        .blue = (const uint8_t *) (*env)->GetDirectBufferAddress(env, blue) + at[1],
        .red = (const uint8_t *) (*env)->GetDirectBufferAddress(env, red) + at[2],
        .luma_stride = at[3],
        .chroma_stride = at[4],
        .step = at[5],
        .bytes = bytes,
    };
    fill_plane(encoder, &frame, read_luma, 1);
    fill_plane(encoder, &frame, read_chroma, 2);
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
