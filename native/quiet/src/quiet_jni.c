/* The app's door into quiet: com.beautifulquran.playback.QuietLevels. */
#include <jni.h>
#include <stdlib.h>
#include "quiet.h"

/* Fills out with granule levels and meta with {rate, trim}; returns the
 * count, or -1. The MP3 is copied out of the Java heap (a few hundred
 * KB, ~50 µs) rather than pinned, so the collector is never held up. */
JNIEXPORT jint JNICALL
Java_com_beautifulquran_playback_QuietLevels_levels(JNIEnv *env, jclass cls, jbyteArray mp3, jint length,
                                                    jint band_hz, jfloatArray out, jintArray meta) {
    (void)cls;
    if (length <= 0 || length > (*env)->GetArrayLength(env, mp3)) return -1;
    jsize max_out = (*env)->GetArrayLength(env, out);
    if ((*env)->GetArrayLength(env, meta) < 2) return -1;
    uint8_t *bytes = malloc((size_t)length);
    float *levels = malloc(sizeof(float) * (size_t)(max_out > 0 ? max_out : 1));
    if (!bytes || !levels) { free(bytes); free(levels); return -1; }
    (*env)->GetByteArrayRegion(env, mp3, 0, length, (jbyte *)bytes);
    int rate = 0, trim = 0;
    int n = qs_levels(bytes, length, levels, max_out, &rate, band_hz, &trim);
    if (n > 0) (*env)->SetFloatArrayRegion(env, out, 0, n, levels);
    jint info[2] = { rate, trim };
    (*env)->SetIntArrayRegion(env, meta, 0, 2, info);
    free(bytes);
    free(levels);
    return n;
}
