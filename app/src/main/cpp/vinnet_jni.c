#include <jni.h>
#include <stddef.h>
#include <stdint.h>

typedef struct MdxSession MdxSession;
typedef struct StreamResampler StreamResampler;
typedef struct RealtimeMixer RealtimeMixer;

int mnn_available(void);

MdxSession *mdx_session_create(
    const char *path, int threads, int n_fft, int hop, int dim_f, int dim_t,
    float compensate, int outputs_vocals);
void mdx_session_destroy(MdxSession *session);
int mdx_session_chunk_size(const MdxSession *session);
int mdx_session_xnnpack_active(const MdxSession *session);
int mdx_session_set_dim_t(MdxSession *session, int new_dim_t);
int mdx_session_calibrate_bias(MdxSession *session, const char *bias_path, int allow_run);
void mdx_pin_worker_thread(void);
int mdx_session_process_i16(
    MdxSession *session, const int16_t *mix_stereo, int16_t *out_inst_stereo, size_t frames,
    int deep_clean, int preserve_bass_air);

StreamResampler *vocal_resampler_create(uint32_t in_rate);
void vocal_resampler_destroy(StreamResampler *r);
void vocal_resampler_reset(StreamResampler *r, uint32_t in_rate);
int vocal_resampler_process_i16(
    StreamResampler *r, const int16_t *in_pcm, size_t in_frames, size_t in_channels,
    int16_t *out_stereo, size_t out_capacity_frames);

RealtimeMixer *vocal_mixer_create(void);
void vocal_mixer_destroy(RealtimeMixer *m);
void vocal_mixer_reset(RealtimeMixer *m);
void vocal_mixer_mix(
    RealtimeMixer *m, uint8_t *samples, size_t sample_count, size_t channels,
    uint32_t sample_rate, int float_pcm, double nominal_start_44k,
    const int16_t *inst_window, size_t inst_frames, int64_t window_start_44k,
    float target_gain);

JNIEXPORT jboolean JNICALL Java_com_soundly_player_vocal_VinnetNative_available(
    JNIEnv *env, jclass cls) {
    return mnn_available() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jlong JNICALL Java_com_soundly_player_vocal_VinnetNative_mdxCreate(
    JNIEnv *env, jclass cls, jstring path, jint threads, jint n_fft, jint hop,
    jint dim_f, jint dim_t, jfloat compensate, jboolean outputs_vocals) {
    if (!path) return 0;
    const char *name = (*env)->GetStringUTFChars(env, path, NULL);
    if (!name) return 0;
    MdxSession *s = mdx_session_create(
        name, threads, n_fft, hop, dim_f, dim_t, compensate, outputs_vocals ? 1 : 0);
    (*env)->ReleaseStringUTFChars(env, path, name);
    return (jlong)(intptr_t)s;
}

JNIEXPORT void JNICALL Java_com_soundly_player_vocal_VinnetNative_mdxDestroy(
    JNIEnv *env, jclass cls, jlong handle) {
    mdx_session_destroy((MdxSession *)(intptr_t)handle);
}

JNIEXPORT jint JNICALL Java_com_soundly_player_vocal_VinnetNative_mdxChunkSize(
    JNIEnv *env, jclass cls, jlong handle) {
    return mdx_session_chunk_size((const MdxSession *)(intptr_t)handle);
}

JNIEXPORT jboolean JNICALL Java_com_soundly_player_vocal_VinnetNative_mdxXnnpackActive(
    JNIEnv *env, jclass cls, jlong handle) {
    return mdx_session_xnnpack_active((const MdxSession *)(intptr_t)handle) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_com_soundly_player_vocal_VinnetNative_mdxSetDimT(
    JNIEnv *env, jclass cls, jlong handle, jint new_dim_t) {
    if (!handle || new_dim_t < 32) return JNI_FALSE;
    return mdx_session_set_dim_t((MdxSession *)(intptr_t)handle, (int)new_dim_t)
        ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL Java_com_soundly_player_vocal_VinnetNative_mdxPinWorkerThread(
    JNIEnv *env, jclass cls) {
    mdx_pin_worker_thread();
}

JNIEXPORT jboolean JNICALL Java_com_soundly_player_vocal_VinnetNative_mdxCalibrateBias(
    JNIEnv *env, jclass cls, jlong handle, jstring bias_path, jboolean allow_run) {
    if (!handle) return JNI_FALSE;
    const char *bp = NULL;
    if (bias_path) bp = (*env)->GetStringUTFChars(env, bias_path, NULL);
    int res = mdx_session_calibrate_bias(
        (MdxSession *)(intptr_t)handle, bp, allow_run ? 1 : 0);
    if (bias_path && bp) (*env)->ReleaseStringUTFChars(env, bias_path, bp);
    return res ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_com_soundly_player_vocal_VinnetNative_mdxProcessChunk(
    JNIEnv *env, jclass cls, jlong handle, jobject mix_buf, jobject out_buf, jint frames,
    jboolean deep_clean, jboolean preserve_bass_air) {
    if (!handle || !mix_buf || !out_buf || frames <= 0) return JNI_FALSE;
    jlong mix_cap = (*env)->GetDirectBufferCapacity(env, mix_buf);
    jlong out_cap = (*env)->GetDirectBufferCapacity(env, out_buf);
    jlong need = (jlong)frames * 2 * (jlong)sizeof(int16_t);
    if (mix_cap < need || out_cap < need) return JNI_FALSE;
    const int16_t *mix_ptr = (const int16_t *)(*env)->GetDirectBufferAddress(env, mix_buf);
    int16_t *out_ptr = (int16_t *)(*env)->GetDirectBufferAddress(env, out_buf);
    if (!mix_ptr || !out_ptr) return JNI_FALSE;
    return mdx_session_process_i16(
        (MdxSession *)(intptr_t)handle,
        mix_ptr,
        out_ptr,
        (size_t)frames,
        deep_clean ? 1 : 0,
        preserve_bass_air ? 1 : 0)
        ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jlong JNICALL Java_com_soundly_player_vocal_VinnetNative_resamplerCreate(
    JNIEnv *env, jclass cls, jint in_rate) {
    return (jlong)(intptr_t)vocal_resampler_create((uint32_t)in_rate);
}

JNIEXPORT void JNICALL Java_com_soundly_player_vocal_VinnetNative_resamplerDestroy(
    JNIEnv *env, jclass cls, jlong handle) {
    vocal_resampler_destroy((StreamResampler *)(intptr_t)handle);
}

JNIEXPORT void JNICALL Java_com_soundly_player_vocal_VinnetNative_resamplerReset(
    JNIEnv *env, jclass cls, jlong handle, jint in_rate) {
    vocal_resampler_reset((StreamResampler *)(intptr_t)handle, (uint32_t)in_rate);
}

JNIEXPORT jint JNICALL Java_com_soundly_player_vocal_VinnetNative_resamplerProcessI16(
    JNIEnv *env, jclass cls, jlong handle, jobject in_buf, jint in_offset, jint in_frames,
    jint in_channels, jobject out_buf, jint out_capacity_frames) {
    if (!handle || !in_buf || !out_buf || in_offset < 0 || in_frames <= 0 ||
        in_channels < 1 || in_channels > 2 || out_capacity_frames <= 0) {
        return 0;
    }
    jlong in_cap = (*env)->GetDirectBufferCapacity(env, in_buf);
    jlong out_cap = (*env)->GetDirectBufferCapacity(env, out_buf);
    jlong in_bytes = (jlong)in_frames * in_channels * (jlong)sizeof(int16_t);
    jlong out_bytes = (jlong)out_capacity_frames * 2 * (jlong)sizeof(int16_t);
    if ((jlong)in_offset + in_bytes > in_cap || out_bytes > out_cap) return 0;
    const uint8_t *in_raw = (const uint8_t *)(*env)->GetDirectBufferAddress(env, in_buf);
    int16_t *out_ptr = (int16_t *)(*env)->GetDirectBufferAddress(env, out_buf);
    if (!in_raw || !out_ptr || (((uintptr_t)(in_raw + in_offset)) % sizeof(int16_t)) != 0) return 0;
    return vocal_resampler_process_i16(
        (StreamResampler *)(intptr_t)handle,
        (const int16_t *)(in_raw + in_offset),
        (size_t)in_frames,
        (size_t)in_channels,
        out_ptr,
        (size_t)out_capacity_frames);
}

JNIEXPORT jlong JNICALL Java_com_soundly_player_vocal_VinnetNative_mixerCreate(
    JNIEnv *env, jclass cls) {
    return (jlong)(intptr_t)vocal_mixer_create();
}

JNIEXPORT void JNICALL Java_com_soundly_player_vocal_VinnetNative_mixerDestroy(
    JNIEnv *env, jclass cls, jlong handle) {
    vocal_mixer_destroy((RealtimeMixer *)(intptr_t)handle);
}

JNIEXPORT void JNICALL Java_com_soundly_player_vocal_VinnetNative_mixerReset(
    JNIEnv *env, jclass cls, jlong handle) {
    vocal_mixer_reset((RealtimeMixer *)(intptr_t)handle);
}

JNIEXPORT void JNICALL Java_com_soundly_player_vocal_VinnetNative_mixerMix(
    JNIEnv *env, jclass cls, jlong handle, jobject buffer, jint offset, jint length,
    jint sample_rate, jint channels, jboolean float_pcm, jdouble nominal_start_44k,
    jobject inst_window, jint inst_frames, jlong window_start_44k, jfloat target_gain) {
    if (!handle || !buffer || offset < 0 || length <= 0 || channels < 1 || channels > 2) return;
    const int width = float_pcm ? sizeof(float) : sizeof(int16_t);
    if (length % (width * channels) != 0) return;
    jlong capacity = (*env)->GetDirectBufferCapacity(env, buffer);
    uint8_t *samples = (uint8_t *)(*env)->GetDirectBufferAddress(env, buffer);
    if (!samples || (jlong)offset + length > capacity || ((uintptr_t)(samples + offset) % width) != 0) return;

    const int16_t *inst_ptr = NULL;
    size_t valid_inst_frames = 0;
    if (inst_window && inst_frames > 0) {
        jlong inst_cap = (*env)->GetDirectBufferCapacity(env, inst_window);
        jlong inst_need = (jlong)inst_frames * 2 * (jlong)sizeof(int16_t);
        if (inst_cap >= inst_need) {
            inst_ptr = (const int16_t *)(*env)->GetDirectBufferAddress(env, inst_window);
            if (inst_ptr) valid_inst_frames = (size_t)inst_frames;
        }
    }

    vocal_mixer_mix(
        (RealtimeMixer *)(intptr_t)handle,
        samples + offset,
        (size_t)(length / width),
        (size_t)channels,
        (uint32_t)sample_rate,
        float_pcm ? 1 : 0,
        nominal_start_44k,
        inst_ptr,
        valid_inst_frames,
        (int64_t)window_start_44k,
        target_gain);
}
