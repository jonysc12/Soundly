#include <jni.h>
#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "audio_dsp_jni.h"

#define EQ_NATIVE(name) Java_com_soundly_player_eq_EqualizerNative_##name
enum { EQ_SLOTS = 14 };

typedef struct SoundlyEqualizer SoundlyEqualizer;
extern SoundlyEqualizer *soundly_eq_create(uint32_t rate, size_t channels, const float *hz, const int32_t *kinds);
extern void soundly_eq_destroy(SoundlyEqualizer *engine);
extern void soundly_eq_tune(SoundlyEqualizer *engine, const float *gains, const float *qs,
                            float preamp, float width, float balance, bool limiter, bool reset);
extern int32_t soundly_eq_process(SoundlyEqualizer *engine, const uint8_t *input, uint8_t *output,
                                  size_t frames, size_t channels, bool float_pcm);

JNIEXPORT jlong JNICALL EQ_NATIVE(create)(JNIEnv *env, jclass cls, jint rate, jint channels,
                                         jfloatArray frequencies, jintArray kinds) {
    if (frequencies == NULL || kinds == NULL ||
        (*env)->GetArrayLength(env, frequencies) != EQ_SLOTS ||
        (*env)->GetArrayLength(env, kinds) != EQ_SLOTS) return 0;
    jfloat hz[EQ_SLOTS];
    jint filter_kinds[EQ_SLOTS];
    (*env)->GetFloatArrayRegion(env, frequencies, 0, EQ_SLOTS, hz);
    (*env)->GetIntArrayRegion(env, kinds, 0, EQ_SLOTS, filter_kinds);
    if ((*env)->ExceptionCheck(env)) return 0;
    return (jlong)(uintptr_t)soundly_eq_create((uint32_t)rate, (size_t)channels, hz, filter_kinds);
}

JNIEXPORT void JNICALL EQ_NATIVE(destroy)(JNIEnv *env, jclass cls, jlong handle) {
    soundly_eq_destroy((SoundlyEqualizer *)(uintptr_t)handle);
}

JNIEXPORT jboolean JNICALL EQ_NATIVE(setTuning)(
    JNIEnv *env, jclass cls, jlong handle, jfloatArray gains, jfloatArray qs,
    jfloat preamp, jfloat width, jfloat balance, jboolean limiter, jboolean reset
) {
    if (handle == 0 || gains == NULL || qs == NULL ||
        (*env)->GetArrayLength(env, gains) != EQ_SLOTS ||
        (*env)->GetArrayLength(env, qs) != EQ_SLOTS) return JNI_FALSE;
    jfloat gain_values[EQ_SLOTS];
    jfloat q_values[EQ_SLOTS];
    (*env)->GetFloatArrayRegion(env, gains, 0, EQ_SLOTS, gain_values);
    (*env)->GetFloatArrayRegion(env, qs, 0, EQ_SLOTS, q_values);
    if ((*env)->ExceptionCheck(env)) return JNI_FALSE;
    soundly_eq_tune((SoundlyEqualizer *)(uintptr_t)handle, gain_values, q_values,
                    preamp, width, balance, limiter != JNI_FALSE, reset != JNI_FALSE);
    return JNI_TRUE;
}

JNIEXPORT jint JNICALL EQ_NATIVE(process)(
    JNIEnv *env, jclass cls, jlong handle, jobject input, jint input_offset,
    jobject output, jint output_offset, jint frames, jint channels, jboolean float_pcm
) {
    if (handle == 0 || frames <= 0 || channels < 1 || channels > 32) return 0;
    const jlong bytes = (jlong)frames * channels * (float_pcm != JNI_FALSE ? 4 : 2);
    const uint8_t *source = direct_range(env, input, input_offset, bytes);
    uint8_t *destination = direct_range(env, output, output_offset, bytes);
    if (source == NULL || destination == NULL) return 0;
    return soundly_eq_process((SoundlyEqualizer *)(uintptr_t)handle, source, destination,
                              (size_t)frames, (size_t)channels, float_pcm != JNI_FALSE);
}
