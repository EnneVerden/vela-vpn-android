#include <jni.h>
#include <stdlib.h>
#include "_cgo_export.h"

JNIEXPORT jstring JNICALL Java_dev_vela_vpn_Engine_inspect(JNIEnv *env, jobject object, jbyteArray profile) {
    jbyte *data = (*env)->GetByteArrayElements(env, profile, NULL);
    if (!data) return NULL;
    char *result = velaInspect(data, (*env)->GetArrayLength(env, profile));
    (*env)->ReleaseByteArrayElements(env, profile, data, JNI_ABORT);
    jstring text = (*env)->NewStringUTF(env, result);
    free(result);
    return text;
}

JNIEXPORT jint JNICALL Java_dev_vela_vpn_Engine_start(JNIEnv *env, jobject object, jint fd, jbyteArray profile, jstring ip, jstring rules) {
    jbyte *data = (*env)->GetByteArrayElements(env, profile, NULL);
    if (!data) return 1;
    const char *address = (*env)->GetStringUTFChars(env, ip, NULL);
    const char *domains = (*env)->GetStringUTFChars(env, rules, NULL);
    int status = (address && domains) ? velaStart(fd, data, (*env)->GetArrayLength(env, profile), (char *)address, (char *)domains) : 1;
    if (address) (*env)->ReleaseStringUTFChars(env, ip, address);
    if (domains) (*env)->ReleaseStringUTFChars(env, rules, domains);
    (*env)->ReleaseByteArrayElements(env, profile, data, JNI_ABORT);
    return status;
}

JNIEXPORT void JNICALL Java_dev_vela_vpn_Engine_stop(JNIEnv *env, jobject object) {
    velaStop();
}
