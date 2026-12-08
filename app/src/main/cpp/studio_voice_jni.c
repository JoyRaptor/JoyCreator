// JNI bridge for the Studio Voice speech cleaner (studio_voice_rnn.c); see StudioVoiceDenoiser.java.

#include <jni.h>
#include <stdint.h>

typedef struct StudioVoice StudioVoice;
StudioVoice *studio_voice_create(const char *model_path, int channels, float mix);
int studio_voice_process(StudioVoice *s, float *samples, int frames);
void studio_voice_free(StudioVoice *s);

#define JFN(name) Java_com_fadcam_ui_faditor_audio_StudioVoiceDenoiser_##name

JNIEXPORT jlong JNICALL
JFN(nativeCreate)(JNIEnv *env, jclass clazz, jstring model, jint channels, jfloat mix) {
    (void) clazz;
    const char *path = (*env)->GetStringUTFChars(env, model, NULL);
    if (path == NULL) return 0;
    StudioVoice *s = studio_voice_create(path, channels, mix);
    (*env)->ReleaseStringUTFChars(env, model, path);
    return (jlong) (intptr_t) s;
}

JNIEXPORT jint JNICALL
JFN(nativeProcess)(JNIEnv *env, jclass clazz, jlong handle, jfloatArray samples, jint frames) {
    (void) clazz;
    jfloat *data = (*env)->GetFloatArrayElements(env, samples, NULL);
    if (data == NULL) return -1;
    int result = studio_voice_process((StudioVoice *) (intptr_t) handle, data, frames);
    (*env)->ReleaseFloatArrayElements(env, samples, data, 0);
    return result;
}

JNIEXPORT void JNICALL
JFN(nativeFree)(JNIEnv *env, jclass clazz, jlong handle) {
    (void) env; (void) clazz;
    studio_voice_free((StudioVoice *) (intptr_t) handle);
}
