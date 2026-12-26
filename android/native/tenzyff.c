// Old-video reader for Android (14 Dec) — the native half of LegacyVideo.kt, the Android twin of iOS LegacyVideo.swift.
//
// FFmpeg (LGPL, shared libraries, decoders and demuxers only, no network code) reads DVD VOB / MPEG-2, Windows Media,
// Flash, RealVideo, DivX and camcorder files. This hands the app one picture at a time (I420, already the size the MP4
// will be, deinterlaced with bwdif when the source is interlaced) and the sound as 48 kHz stereo 16-bit PCM. The app's
// own MediaCodec encoders write an ordinary H.264/AAC MP4. Nothing leaves the phone.
//
// Also built for the host by tools/legacy_video_check.sh, so the reader can be checked off the phone.

#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <math.h>
#include <libavformat/avformat.h>
#include <libavcodec/avcodec.h>
#include <libavutil/avutil.h>
#include <libavutil/channel_layout.h>
#include <libavutil/opt.h>
#include <libswscale/swscale.h>
#include <libswresample/swresample.h>
#include <libavfilter/avfilter.h>
#include <libavfilter/buffersrc.h>
#include <libavfilter/buffersink.h>

typedef struct Reader {
    AVFormatContext *fmt;
    AVCodecContext *vc, *ac;
    int vi, ai;
    AVRational vtb, atb, sar;
    int srcW, srcH, outW, outH;
    double start, duration;
    AVFilterGraph *graph;
    AVFilterContext *bsrc, *bsink;
    int graphTried;
    struct SwsContext *sws;
    SwrContext *swr;
    AVChannelLayout outLayout;
    AVPacket *pkt;
    AVFrame *fr, *ff;
    int stage;            // 0 reading packets, 1 flushing the picture, 2 flushing the filter, 3 flushing the sound, 4 done
    int cur;              // decoder that may still hold frames: 0 none, 1 picture, 2 sound
    double lastVideo;
    int audioStarted;
    double audioStart;
    int64_t audioSamples;
    int64_t deinterlaced, videoFrames;
    double progress;
} Reader;

// ---- small helpers -------------------------------------------------------------------------------------------------

static double now_progress(Reader *r) {
    if (r->duration > 0 && r->pkt->pts != AV_NOPTS_VALUE && r->pkt->stream_index == r->vi) {
        double t = (double)r->pkt->pts * av_q2d(r->vtb) - r->start;
        double p = t / r->duration;
        if (p > r->progress) r->progress = p;
    } else if (r->fmt->pb) {
        int64_t size = avio_size(r->fmt->pb), pos = avio_tell(r->fmt->pb);
        if (size > 0 && pos >= 0) { double p = (double)pos / (double)size; if (p > r->progress) r->progress = p; }
    }
    if (r->progress > 0.99) r->progress = 0.99;
    return r->progress;
}

void tff_close(Reader *r) {
    if (!r) return;
    avfilter_graph_free(&r->graph);
    sws_freeContext(r->sws);
    swr_free(&r->swr);
    av_channel_layout_uninit(&r->outLayout);
    av_packet_free(&r->pkt);
    av_frame_free(&r->fr);
    av_frame_free(&r->ff);
    avcodec_free_context(&r->vc);
    avcodec_free_context(&r->ac);
    avformat_close_input(&r->fmt);
    free(r);
}

Reader *tff_open(const char *path) {
    Reader *r = calloc(1, sizeof(Reader));
    if (!r) return NULL;
    r->vi = r->ai = -1;
    r->lastVideo = -1;
    if (avformat_open_input(&r->fmt, path, NULL, NULL) < 0) { free(r); return NULL; }
    if (avformat_find_stream_info(r->fmt, NULL) < 0) goto fail;

    r->vi = av_find_best_stream(r->fmt, AVMEDIA_TYPE_VIDEO, -1, -1, NULL, 0);
    // 26 Dec: sound only (AIFF, CAF, WMA): no picture, the sound alone is converted (outW = outH = 0 says so).
    if (r->vi < 0) { r->vi = -1; goto sound; }
    AVStream *vs = r->fmt->streams[r->vi];
    const AVCodec *vd = avcodec_find_decoder(vs->codecpar->codec_id);
    if (!vd) goto fail;
    r->vc = avcodec_alloc_context3(vd);
    if (!r->vc || avcodec_parameters_to_context(r->vc, vs->codecpar) < 0) goto fail;
    r->vc->thread_count = 0;   // FFmpeg picks
    if (avcodec_open2(r->vc, vd, NULL) < 0) goto fail;
    r->srcW = vs->codecpar->width; r->srcH = vs->codecpar->height;
    if (r->srcW <= 0 || r->srcH <= 0) goto fail;
    r->vtb = vs->time_base;
    r->sar = vs->codecpar->sample_aspect_ratio;
    if (r->sar.num <= 0 || r->sar.den <= 0) r->sar = vs->sample_aspect_ratio;
    // DVD pixels aren't square (720×480 shown at 4:3 or 16:9): size the MP4 as the picture is meant to look.
    int w = r->srcW;
    if (r->sar.num > 0 && r->sar.den > 0) w = (int)lround((double)r->srcW * r->sar.num / r->sar.den);
    r->outW = w < 2 ? 2 : w / 2 * 2;
    r->outH = r->srcH < 2 ? 2 : r->srcH / 2 * 2;

sound:
    r->ai = av_find_best_stream(r->fmt, AVMEDIA_TYPE_AUDIO, -1, r->vi, NULL, 0);
    if (r->ai >= 0) {
        AVStream *as = r->fmt->streams[r->ai];
        const AVCodec *ad = avcodec_find_decoder(as->codecpar->codec_id);
        int ok = 0;
        if (ad && (r->ac = avcodec_alloc_context3(ad)) && avcodec_parameters_to_context(r->ac, as->codecpar) >= 0
            && avcodec_open2(r->ac, ad, NULL) >= 0) ok = 1;
        if (!ok) { avcodec_free_context(&r->ac); r->ai = -1; }
        else r->atb = as->time_base;
    }
    if (r->vi < 0 && !r->ac) goto fail;   // neither a picture nor a sound it can read
    av_channel_layout_default(&r->outLayout, 2);

    r->start = r->fmt->start_time != AV_NOPTS_VALUE ? (double)r->fmt->start_time / AV_TIME_BASE : 0;
    r->duration = r->fmt->duration > 0 ? (double)r->fmt->duration / AV_TIME_BASE : 0;
    r->pkt = av_packet_alloc(); r->fr = av_frame_alloc(); r->ff = av_frame_alloc();
    if (!r->pkt || !r->fr || !r->ff) goto fail;
    return r;
fail:
    tff_close(r);
    return NULL;
}

/// The size the MP4 will be (the app may round it for its encoder).
void tff_set_output(Reader *r, int w, int h) {
    if (w >= 2 && h >= 2) { r->outW = w / 2 * 2; r->outH = h / 2 * 2; }
}

// ---- pictures ------------------------------------------------------------------------------------------------------

/// Builds the deinterlacer on the first interlaced picture. Returns 1 if it's there.
static int ensure_graph(Reader *r, AVFrame *f) {
    if (r->graphTried) return r->bsrc != NULL;
    r->graphTried = 1;
    r->graph = avfilter_graph_alloc();
    if (!r->graph) return 0;
    char args[256];
    AVRational tb = r->vtb.den > 0 ? r->vtb : (AVRational){1, 90000};
    AVRational sar = (r->sar.num > 0 && r->sar.den > 0) ? r->sar : (AVRational){1, 1};
    snprintf(args, sizeof args, "video_size=%dx%d:pix_fmt=%d:time_base=%d/%d:pixel_aspect=%d/%d",
             f->width, f->height, f->format, tb.num, tb.den, sar.num, sar.den);
    AVFilterContext *bw = NULL;
    if (avfilter_graph_create_filter(&r->bsrc, avfilter_get_by_name("buffer"), "in", args, NULL, r->graph) >= 0
        && avfilter_graph_create_filter(&bw, avfilter_get_by_name("bwdif"), "deint", "mode=send_frame:deint=interlaced", NULL, r->graph) >= 0
        && avfilter_graph_create_filter(&r->bsink, avfilter_get_by_name("buffersink"), "out", NULL, NULL, r->graph) >= 0
        && avfilter_link(r->bsrc, 0, bw, 0) >= 0 && avfilter_link(bw, 0, r->bsink, 0) >= 0
        && avfilter_graph_config(r->graph, NULL) >= 0) return 1;
    avfilter_graph_free(&r->graph);
    r->bsrc = r->bsink = NULL;
    return 0;
}

/// One picture into `dst` (I420, outW×outH). Returns 1 written, 0 skipped (a repeated time), -1 failed.
static int emit_video(Reader *r, AVFrame *f, AVRational tb, int filtered, uint8_t *dst, int64_t dstSize, int64_t *ptsUs) {
    // Out of the deinterlacer only pts is in the sink's time base (bwdif doubles it; best_effort keeps the old one).
    int64_t pts = filtered ? f->pts : f->best_effort_timestamp;
    if (pts == AV_NOPTS_VALUE) pts = f->pts;
    double t = pts == AV_NOPTS_VALUE ? r->lastVideo + 1.0 / 30 : (double)pts * av_q2d(tb) - r->start;
    if (t <= r->lastVideo) t = r->lastVideo + 0.001;   // never go back in time
    if (t < 0) t = 0;
    if (t <= r->lastVideo) return 0;
    int64_t ySize = (int64_t)r->outW * r->outH, cSize = (int64_t)(r->outW / 2) * (r->outH / 2);
    if (dstSize < ySize + 2 * cSize) return -1;
    r->sws = sws_getCachedContext(r->sws, f->width, f->height, f->format, r->outW, r->outH, AV_PIX_FMT_YUV420P,
                                  SWS_BICUBIC, NULL, NULL, NULL);
    if (!r->sws) return -1;
    uint8_t *planes[4] = { dst, dst + ySize, dst + ySize + cSize, NULL };
    int lines[4] = { r->outW, r->outW / 2, r->outW / 2, 0 };
    sws_scale(r->sws, (const uint8_t * const *)f->data, f->linesize, 0, f->height, planes, lines);
    r->lastVideo = t;
    r->videoFrames++;
    *ptsUs = (int64_t)llround(t * 1e6);
    return 1;
}

// ---- sound ---------------------------------------------------------------------------------------------------------

/// One stretch of sound into `dst` (48 kHz stereo s16). Returns bytes written (0 none, -1 failed).
static int64_t emit_audio(Reader *r, AVFrame *f, uint8_t *dst, int64_t dstSize, int64_t *ptsUs) {
    if (!r->swr) {
        if (swr_alloc_set_opts2(&r->swr, &r->outLayout, AV_SAMPLE_FMT_S16, 48000, &f->ch_layout, f->format, f->sample_rate, 0, NULL) < 0
            || swr_init(r->swr) < 0) { swr_free(&r->swr); return -1; }
    }
    if (!r->audioStarted) {
        int64_t pts = f->best_effort_timestamp;
        double t = pts == AV_NOPTS_VALUE ? 0 : (double)pts * av_q2d(r->atb) - r->start;
        r->audioStart = t < 0 ? 0 : t;
        r->audioStarted = 1;
    }
    int cap = (int)(dstSize / 4);
    int want = swr_get_out_samples(r->swr, f ? f->nb_samples : 0);
    if (want > cap) want = cap;
    if (want <= 0) return 0;
    uint8_t *out[1] = { dst };
    int got = swr_convert(r->swr, out, want, f ? (const uint8_t **)f->extended_data : NULL, f ? f->nb_samples : 0);
    if (got <= 0) return 0;
    *ptsUs = (int64_t)llround((r->audioStart + (double)r->audioSamples / 48000.0) * 1e6);
    r->audioSamples += got;
    return (int64_t)got * 4;
}

// ---- the pull loop -------------------------------------------------------------------------------------------------

/// The next picture or stretch of sound.
/// Returns 1 = a picture in `video` (ptsUs in out[0]), 2 = sound in `audio` (ptsUs in out[0], bytes in out[1]),
/// 0 = the end, -1 = failed. out[2] = progress per mille, out[3] = pictures deinterlaced so far.
int tff_next(Reader *r, uint8_t *video, int64_t videoSize, uint8_t *audio, int64_t audioSize, int64_t *out) {
    for (;;) {
        out[2] = (int64_t)(r->progress * 1000); out[3] = r->deinterlaced;
        // Pictures waiting in the deinterlacer.
        if (r->bsink) {
            int e = av_buffersink_get_frame(r->bsink, r->ff);
            if (e >= 0) {
                int w = emit_video(r, r->ff, av_buffersink_get_time_base(r->bsink), 1, video, videoSize, &out[0]);
                av_frame_unref(r->ff);
                if (w < 0) return -1;
                if (w > 0) { r->deinterlaced++; out[3] = r->deinterlaced; return 1; }
                continue;
            }
        }
        // Frames waiting in a decoder.
        if (r->cur == 1) {
            int e = avcodec_receive_frame(r->vc, r->fr);
            if (e >= 0) {
                int interlaced = (r->fr->flags & AV_FRAME_FLAG_INTERLACED) != 0;
                if ((interlaced || r->bsrc) && ensure_graph(r, r->fr)) {
                    int a = av_buffersrc_add_frame(r->bsrc, r->fr);
                    av_frame_unref(r->fr);
                    if (a < 0) return -1;
                    continue;
                }
                int w = emit_video(r, r->fr, r->vtb, 0, video, videoSize, &out[0]);
                av_frame_unref(r->fr);
                if (w < 0) return -1;
                if (w > 0) return 1;
                continue;
            }
            r->cur = 0;
        } else if (r->cur == 2) {
            int e = avcodec_receive_frame(r->ac, r->fr);
            if (e >= 0) {
                int64_t n = emit_audio(r, r->fr, audio, audioSize, &out[0]);
                av_frame_unref(r->fr);
                if (n > 0) { out[1] = n; return 2; }
                continue;   // sound that can't be read is left out; the picture goes on
            }
            r->cur = 0;
        }
        switch (r->stage) {
        case 0: {
            int e = av_read_frame(r->fmt, r->pkt);
            if (e < 0) { r->stage = 1; if (r->vc) { avcodec_send_packet(r->vc, NULL); r->cur = 1; } continue; }
            now_progress(r);
            if (r->vi >= 0 && r->pkt->stream_index == r->vi) { if (avcodec_send_packet(r->vc, r->pkt) >= 0) r->cur = 1; }
            else if (r->pkt->stream_index == r->ai && r->ac) { if (avcodec_send_packet(r->ac, r->pkt) >= 0) r->cur = 2; }
            av_packet_unref(r->pkt);
            continue;
        }
        case 1:
            r->stage = 2;
            if (r->bsrc && av_buffersrc_add_frame(r->bsrc, NULL) < 0) { /* nothing more comes out */ }
            continue;
        case 2:
            r->stage = 3;
            if (r->ac) { avcodec_send_packet(r->ac, NULL); r->cur = 2; }
            continue;
        case 3: {
            r->stage = 4;
            if (r->swr && r->audioStarted) {
                int64_t n = emit_audio(r, NULL, audio, audioSize, &out[0]);
                if (n > 0) { out[1] = n; return 2; }
            }
            continue;
        }
        default:
            r->progress = 1;
            out[2] = 1000;
            return (r->videoFrames > 0 || (!r->vc && r->audioSamples > 0)) ? 0 : -1;
        }
    }
}

int tff_info(Reader *r, int64_t *info) {
    info[0] = r->outW; info[1] = r->outH; info[2] = r->ac != NULL;
    info[3] = (int64_t)(r->duration * 1000); info[4] = r->srcW; info[5] = r->srcH;
    return 6;
}

// ---- JNI -----------------------------------------------------------------------------------------------------------
#ifdef __ANDROID__
#include <jni.h>

#define FN(name) Java_com_handytools_app_tools_power_LegacyNative_##name

JNIEXPORT jlong JNICALL FN(open)(JNIEnv *env, jclass cls, jstring path) {
    const char *p = (*env)->GetStringUTFChars(env, path, NULL);
    if (!p) return 0;
    Reader *r = tff_open(p);
    (*env)->ReleaseStringUTFChars(env, path, p);
    return (jlong)(intptr_t)r;
}

JNIEXPORT jlongArray JNICALL FN(info)(JNIEnv *env, jclass cls, jlong h) {
    int64_t v[6] = {0};
    if (h) tff_info((Reader *)(intptr_t)h, v);
    jlongArray a = (*env)->NewLongArray(env, 6);
    if (a) (*env)->SetLongArrayRegion(env, a, 0, 6, (const jlong *)v);
    return a;
}

JNIEXPORT void JNICALL FN(setOutput)(JNIEnv *env, jclass cls, jlong h, jint w, jint hh) {
    if (h) tff_set_output((Reader *)(intptr_t)h, w, hh);
}

JNIEXPORT jint JNICALL FN(next)(JNIEnv *env, jclass cls, jlong h, jobject video, jobject audio, jlongArray outArr) {
    if (!h) return -1;
    uint8_t *v = (*env)->GetDirectBufferAddress(env, video);
    uint8_t *a = (*env)->GetDirectBufferAddress(env, audio);
    jlong vs = (*env)->GetDirectBufferCapacity(env, video), as = (*env)->GetDirectBufferCapacity(env, audio);
    if (!v || !a) return -1;
    int64_t out[4] = {0};
    int rc = tff_next((Reader *)(intptr_t)h, v, vs, a, as, out);
    (*env)->SetLongArrayRegion(env, outArr, 0, 4, (const jlong *)out);
    return rc;
}

JNIEXPORT void JNICALL FN(close)(JNIEnv *env, jclass cls, jlong h) {
    if (h) tff_close((Reader *)(intptr_t)h);
}

JNIEXPORT jstring JNICALL FN(version)(JNIEnv *env, jclass cls) {
    char s[160];
    snprintf(s, sizeof s, "FFmpeg %s (%s)", av_version_info(), avcodec_license());
    return (*env)->NewStringUTF(env, s);
}
#endif
