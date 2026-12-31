/* Gives freed memory back to Android. The speech model is large, and the allocator would otherwise keep its space. */
#include <jni.h>
#include <malloc.h>

JNIEXPORT void JNICALL Java_com_phoneagent_app_Ear_purge(JNIEnv *env, jclass c) {
    (void)env; (void)c;
    /* M_PURGE_ALL is Android 14 and newer, M_PURGE older. */
    if (!mallopt(-104, 0)) mallopt(-101, 0);
}
