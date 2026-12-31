// JNI bridge from Kotlin (app.focushome.voice.AsrNative) to tinyasr's C API.
// Every call for one model is made from the same thread, as tinyasr asks.
#define _GNU_SOURCE
#include <jni.h>
#include <sched.h>
#include <stdio.h>
#include <stdint.h>
#include <string.h>
#include "tinyasr.h"

static void throw_state(JNIEnv *env, const char *msg) {
    jclass c = (*env)->FindClass(env, "java/lang/IllegalStateException");
    if (c != NULL) (*env)->ThrowNew(env, c, msg);
}

// Pins the calling thread to the fastest cores and returns how many there are (0: unknown).
static int pin_to_big_cores(void) {
    int cap[CPU_SETSIZE], n = 0, max = 0, big = 0;
    for (; n < CPU_SETSIZE; n++) {
        char path[64];
        snprintf(path, sizeof path, "/sys/devices/system/cpu/cpu%d/cpu_capacity", n);
        FILE *f = fopen(path, "r");
        if (f == NULL) break;
        if (fscanf(f, "%d", &cap[n]) != 1) cap[n] = 0;
        fclose(f);
        if (cap[n] > max) max = cap[n];
    }
    cpu_set_t set;
    CPU_ZERO(&set);
    for (int i = 0; i < n; i++) if (max > 0 && cap[i] * 10 >= max * 9) { CPU_SET(i, &set); big++; }
    if (big > 0) sched_setaffinity(0, sizeof set, &set);
    return big;
}

JNIEXPORT jint JNICALL Java_app_focushome_voice_AsrNative_version(JNIEnv *env, jclass cls) {
    return (jint)tinyasr_version();
}

JNIEXPORT jlong JNICALL Java_app_focushome_voice_AsrNative_load(JNIEnv *env, jclass cls, jstring asr, jstring vad) {
    const char *a = (*env)->GetStringUTFChars(env, asr, NULL);
    const char *v = (*env)->GetStringUTFChars(env, vad, NULL);
    char err[512] = {0};
    tinyasr_models *m = tinyasr_load_file(a, v, err, sizeof err);
    (*env)->ReleaseStringUTFChars(env, asr, a);
    (*env)->ReleaseStringUTFChars(env, vad, v);
    if (m == NULL) {
        throw_state(env, err[0] ? err : "Could not load the voice model");
        return 0;
    }
    int big = pin_to_big_cores();
    if (big > 4) big = 4;
    tinyasr_set_threads(m, big > 0 ? (uint32_t)big : 1u);
    return (jlong)(intptr_t)m;
}

JNIEXPORT jlong JNICALL Java_app_focushome_voice_AsrNative_sessionNew(JNIEnv *env, jclass cls, jlong models, jstring lang) {
    const char *l = (*env)->GetStringUTFChars(env, lang, NULL);
    char err[512] = {0};
    tinyasr_session *s = tinyasr_session_new((const tinyasr_models *)(intptr_t)models, l, NULL, 0, 0, err, sizeof err);
    (*env)->ReleaseStringUTFChars(env, lang, l);
    if (s == NULL) {
        throw_state(env, err[0] ? err : "Could not start listening");
        return 0;
    }
    return (jlong)(intptr_t)s;
}

JNIEXPORT jstring JNICALL Java_app_focushome_voice_AsrNative_push(JNIEnv *env, jclass cls, jlong session, jfloatArray pcm, jint n) {
    jfloat *buf = (*env)->GetFloatArrayElements(env, pcm, NULL);
    const char *json = tinyasr_session_push((tinyasr_session *)(intptr_t)session, buf, (size_t)n);
    (*env)->ReleaseFloatArrayElements(env, pcm, buf, JNI_ABORT);
    return (*env)->NewStringUTF(env, json != NULL ? json : "[]");
}

JNIEXPORT jstring JNICALL Java_app_focushome_voice_AsrNative_finish(JNIEnv *env, jclass cls, jlong session) {
    const char *json = tinyasr_session_finish((tinyasr_session *)(intptr_t)session);
    return (*env)->NewStringUTF(env, json != NULL ? json : "[]");
}

JNIEXPORT void JNICALL Java_app_focushome_voice_AsrNative_sessionFree(JNIEnv *env, jclass cls, jlong session) {
    tinyasr_session_free((tinyasr_session *)(intptr_t)session);
}

JNIEXPORT void JNICALL Java_app_focushome_voice_AsrNative_free(JNIEnv *env, jclass cls, jlong models) {
    tinyasr_free((tinyasr_models *)(intptr_t)models);
}
