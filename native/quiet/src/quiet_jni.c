/* The app's door into quiet: com.beautifulquran.playback.QuietLevels. */
#define _GNU_SOURCE
#include <jni.h>
#include <sched.h>
#include <stdio.h>
#include <stdlib.h>
#include "quiet.h"

/* A CPU's relative capacity (1024 = the biggest), or its top frequency when
 * the kernel does not publish capacity; -1 if neither can be read. */
static long cpu_size(int cpu) {
    static const char *paths[] = {
        "/sys/devices/system/cpu/cpu%d/cpu_capacity",
        "/sys/devices/system/cpu/cpu%d/cpufreq/cpuinfo_max_freq",
    };
    for (int i = 0; i < 2; i++) {
        char path[96];
        snprintf(path, sizeof(path), paths[i], cpu);
        FILE *f = fopen(path, "r");
        if (!f) continue;
        long v = -1;
        int read = fscanf(f, "%ld", &v);
        fclose(f);
        if (read == 1 && v > 0) return v;
    }
    return -1;
}

/* Pins the calling thread to the smallest cores: the engine's bursts are a
 * few milliseconds, and a little core at any clock spends far less energy
 * on them than a big one. Returns the mask of CPUs pinned to, 0 if the
 * cores cannot be told apart or the kernel refuses. */
JNIEXPORT jlong JNICALL
Java_com_beautifulquran_playback_QuietLevels_pinToEfficiencyCores(JNIEnv *env, jclass cls) {
    (void)env; (void)cls;
    long size[64];
    long smallest = -1;
    for (int cpu = 0; cpu < 64; cpu++) {
        size[cpu] = cpu_size(cpu);
        if (size[cpu] > 0 && (smallest < 0 || size[cpu] < smallest)) smallest = size[cpu];
    }
    if (smallest < 0) return 0;
    cpu_set_t set;
    CPU_ZERO(&set);
    jlong mask = 0;
    int all = 1;
    for (int cpu = 0; cpu < 64; cpu++) {
        if (size[cpu] <= 0) continue;
        if (size[cpu] == smallest) { CPU_SET(cpu, &set); mask |= (jlong)1 << cpu; }
        else all = 0;
    }
    if (all) return 0; /* one kind of core: nothing to choose */
    return sched_setaffinity(0, sizeof(set), &set) == 0 ? mask : 0;
}

/* The hops (qs_hops) of samples already decoded; null if there are none. */
JNIEXPORT jfloatArray JNICALL
Java_com_beautifulquran_playback_QuietLevels_hops(JNIEnv *env, jclass cls, jfloatArray samples, jint rate, jint hop) {
    (void)cls;
    jfloatArray result = NULL;
    jsize n = (*env)->GetArrayLength(env, samples);
    if (rate <= 0 || hop <= 0 || n < hop) return NULL;
    float *heard = malloc(sizeof(float) * (size_t)n);
    float *hops = malloc(sizeof(float) * QS_HOP_FIELDS * (size_t)(n / hop));
    if (heard && hops) {
        (*env)->GetFloatArrayRegion(env, samples, 0, n, heard);
        int count = qs_hops(heard, n, rate, hop, hops);
        if (count > 0 && (result = (*env)->NewFloatArray(env, count * QS_HOP_FIELDS)))
            (*env)->SetFloatArrayRegion(env, result, 0, count * QS_HOP_FIELDS, hops);
    }
    free(heard); free(hops);
    return result;
}

/* Fills out with granule levels and meta with {rate, trim, how many levels or
 * -1, source samples in a hop}; with voice, returns its hops (qs_hops), else
 * null. The MP3 is copied out of the Java heap (a few hundred KB, ~50 us)
 * rather than pinned, so the collector is never held up. */
JNIEXPORT jfloatArray JNICALL
Java_com_beautifulquran_playback_QuietLevels_read(JNIEnv *env, jclass cls, jbyteArray mp3, jint length,
                                                  jint band_hz, jfloatArray out, jintArray meta, jboolean voice) {
    (void)cls;
    jfloatArray result = NULL;
    jint info[4] = { 0, 0, -1, 0 };
    if (length <= 0 || length > (*env)->GetArrayLength(env, mp3) || (*env)->GetArrayLength(env, meta) < 4) return NULL;
    jsize max_out = (*env)->GetArrayLength(env, out);
    uint8_t *bytes = malloc((size_t)length);
    float *levels = malloc(sizeof(float) * (size_t)(max_out > 0 ? max_out : 1));
    float *heard = NULL, *hops = NULL;
    if (bytes && levels) {
        (*env)->GetByteArrayRegion(env, mp3, 0, length, (jbyte *)bytes);
        int rate = 0, trim = 0;
        int n = qs_read(bytes, length, levels, max_out, &rate, band_hz, &trim, voice ? &heard : NULL);
        if (n > 0) (*env)->SetFloatArrayRegion(env, out, 0, n, levels);
        info[0] = rate; info[1] = trim; info[2] = n;
        if (heard && n > 0 && rate > 0) {
            int step = qs_step(rate), kept = n * (QS_GRANULE / step), slow = rate / step, hop = (slow + 25) / 50;
            hops = malloc(sizeof(float) * QS_HOP_FIELDS * (size_t)(kept / hop + 1));
            int count = hops ? qs_hops(heard, kept, slow, hop, hops) : -1;
            info[3] = hop * step;
            if (count > 0 && (result = (*env)->NewFloatArray(env, count * QS_HOP_FIELDS)))
                (*env)->SetFloatArrayRegion(env, result, 0, count * QS_HOP_FIELDS, hops);
        }
    }
    (*env)->SetIntArrayRegion(env, meta, 0, 4, info);
    free(bytes); free(levels); free(heard); free(hops);
    return result;
}
