/* quiet — an MP3's loudness without decoding it.
 *
 * Portable C11, no dependencies beyond libm: the Android app calls it
 * through JNI (src/quiet_jni.c), offline tools through ctypes or the
 * `quiet` command. One engine, one answer, everywhere. */
#ifndef QUIET_H
#define QUIET_H
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

/* Samples in one MP3 granule (MPEG-1 and MPEG-2 alike). */
#define QS_GRANULE 576

/* Loudness of each granule of an MP3, in dB of its Huffman-coded spectrum
 * up to band_hz, of the mid channel (L+R)/sqrt 2: channel 0 of an M/S
 * frame, both channels' lines summed in an L/R frame. Nothing is
 * synthesised: no IMDCT, no filterbank. A frame that cannot be read holds
 * the level before it.
 *
 * Writes at most max_out values to out_db and returns how many it wrote
 * (-1 if out of memory). *rate gets the sample rate (0 if no frame was
 * found). *trim gets the samples a gapless player drops from the start
 * (LAME encoder delay + the decoder's 529), 0 without a LAME tag.
 *
 * Granule g's level is heard around
 *   (g + QS_CENTRE) * QS_GRANULE / rate - trim / rate   seconds.
 * Thread-safe; allocates ~12 KB per call. */
int qs_levels(const uint8_t *mp3, int bytes, float *out_db, int max_out,
              int *rate, int band_hz, int *trim);

/* Where in its granule a level is heard, as a share of the granule. The
 * MDCT window spans two granules, so the energy lands late; 0.8 best
 * matched decoded PCM across seven reciters. */
#define QS_CENTRE 0.8

#ifdef __cplusplus
}
#endif
#endif
