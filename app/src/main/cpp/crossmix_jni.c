#include <jni.h>
#include <math.h>
#include <stddef.h>
#include <stdbool.h>
#include <stdint.h>

#include "audio_dsp_jni.h"

typedef struct CrossmixRenderer CrossmixRenderer;

extern CrossmixRenderer *crossmix_create(uint32_t rate);
extern void crossmix_destroy(CrossmixRenderer *renderer);
extern void crossmix_reset(CrossmixRenderer *renderer);
extern double crossmix_render(CrossmixRenderer *renderer, const uint8_t *input, uint8_t *output,
                             size_t frames, uint8_t channels, uint8_t pcm, uint8_t *controls,
                             size_t controls_len, double media_beat_ms, double musical_beat_ms,
                             double target_delay_ms, uint32_t flags);

#define NATIVE(name) Java_com_soundly_player_crossmix_CrossmixNative_##name

JNIEXPORT jlong JNICALL NATIVE(createRenderer)(JNIEnv *env, jclass cls, jint rate) {
    return (jlong)(uintptr_t)crossmix_create((uint32_t)rate);
}

JNIEXPORT void JNICALL NATIVE(resetRenderer)(JNIEnv *env, jclass cls, jlong handle) {
    crossmix_reset((CrossmixRenderer *)(uintptr_t)handle);
}

JNIEXPORT void JNICALL NATIVE(destroyRenderer)(JNIEnv *env, jclass cls, jlong handle) {
    crossmix_destroy((CrossmixRenderer *)(uintptr_t)handle);
}

JNIEXPORT jdouble JNICALL NATIVE(render)(
    JNIEnv *env, jclass cls, jlong handle, jobject input, jint input_offset,
    jobject output, jint output_offset, jint frames, jint channels, jint pcm,
    jobject controls, jint controls_len, jdouble media_beat_ms, jdouble musical_beat_ms,
    jdouble target_delay_ms, jint flags
) {
    if (handle == 0 || frames <= 0 || channels < 1 || channels > 2 || pcm < 0 || pcm > 3 || controls_len <= 0) return NAN;
    const jlong bytes = (jlong)frames * channels * (pcm < 2 ? pcm + 2 : 4);
    const uint8_t *source = direct_range(env, input, input_offset, bytes);
    uint8_t *destination = direct_range(env, output, output_offset, bytes);
    uint8_t *commands = direct_range(env, controls, 0, controls_len);
    if (source == NULL || destination == NULL || commands == NULL) return NAN;
    return crossmix_render((CrossmixRenderer *)(uintptr_t)handle, source, destination, (size_t)frames,
                           (uint8_t)channels, (uint8_t)pcm, commands, (size_t)controls_len,
                           media_beat_ms, musical_beat_ms, target_delay_ms, (uint32_t)flags);
}

typedef struct CrossmixAnalyzer CrossmixAnalyzer;

extern CrossmixAnalyzer *crossmix_analysis_create(void);
extern void crossmix_analysis_destroy(CrossmixAnalyzer *analyzer);
extern int32_t crossmix_analysis_feed(CrossmixAnalyzer *analyzer, const uint8_t *pcm,
                                      size_t bytes, uint32_t channels, uint32_t rate, bool capture);
extern const float *crossmix_analysis_read(const CrossmixAnalyzer *analyzer, bool pcm, size_t *len);
extern int64_t crossmix_analysis_duration(const CrossmixAnalyzer *analyzer);

JNIEXPORT jlong JNICALL NATIVE(createAnalyzer)(JNIEnv *env, jclass cls) {
    return (jlong)(uintptr_t)crossmix_analysis_create();
}

JNIEXPORT void JNICALL NATIVE(destroyAnalyzer)(JNIEnv *env, jclass cls, jlong handle) {
    crossmix_analysis_destroy((CrossmixAnalyzer *)(uintptr_t)handle);
}

JNIEXPORT jint JNICALL NATIVE(feedAnalyzer)(
    JNIEnv *env, jclass cls, jlong handle, jobject pcm, jint offset, jint length,
    jint channels, jint rate, jboolean capture
) {
    if (handle == 0 || length < 0 || length % 2 != 0) return -1;
    const uint8_t *source = direct_range(env, pcm, offset, length);
    if (source == NULL) return -1;
    return crossmix_analysis_feed((CrossmixAnalyzer *)(uintptr_t)handle, source,
                                  (size_t)length, (uint32_t)channels, (uint32_t)rate, capture != JNI_FALSE);
}

JNIEXPORT void JNICALL NATIVE(readAnalyzerPcm)(
    JNIEnv *env, jclass cls, jlong handle, jfloatArray result
) {
    if (handle == 0 || result == NULL) return;
    size_t len = 0;
    const float *pcm = crossmix_analysis_read((CrossmixAnalyzer *)(uintptr_t)handle, true, &len);
    if (pcm != NULL && len > 0 && len <= (size_t)(*env)->GetArrayLength(env, result)) {
        (*env)->SetFloatArrayRegion(env, result, 0, (jsize)len, pcm);
    }
}

JNIEXPORT jfloatArray JNICALL NATIVE(readAnalysis)(JNIEnv *env, jclass cls, jlong handle) {
    if (handle == 0) return NULL;
    size_t len = 0;
    const float *features = crossmix_analysis_read((CrossmixAnalyzer *)(uintptr_t)handle, false, &len);
    if (features == NULL || len > INT32_MAX) return NULL;
    jfloatArray result = (*env)->NewFloatArray(env, (jsize)len);
    if (result != NULL) {
        (*env)->SetFloatArrayRegion(env, result, 0, (jsize)len, features);
    }
    return result;
}

JNIEXPORT jlong JNICALL NATIVE(analysisDuration)(JNIEnv *env, jclass cls, jlong handle) {
    return crossmix_analysis_duration((CrossmixAnalyzer *)(uintptr_t)handle);
}

