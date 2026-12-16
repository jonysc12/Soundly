#ifndef SOUNDLY_AUDIO_DSP_JNI_H
#define SOUNDLY_AUDIO_DSP_JNI_H

#include <jni.h>
#include <stdint.h>

static inline uint8_t *direct_range(JNIEnv *env, jobject buffer, jint offset, jlong bytes) {
    if (buffer == NULL || offset < 0 || bytes < 0) return NULL;
    const jlong capacity = (*env)->GetDirectBufferCapacity(env, buffer);
    if (capacity < offset || bytes > capacity - offset) return NULL;
    uint8_t *base = (*env)->GetDirectBufferAddress(env, buffer);
    return base == NULL ? NULL : base + offset;
}

#endif
