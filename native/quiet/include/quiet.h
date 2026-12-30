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

/* [qs_levels], and in the same pass the voice itself: with [voice] not NULL,
 * the mid channel under band_hz as samples at rate / qs_step(rate), 8-12 kHz.
 * QS_GRANULE / qs_step(rate) of them for each granule returned, in memory the
 * caller frees (NULL when no frame was found). Sample i is heard at
 *   (i * qs_step(rate) - trim) / rate   seconds.
 * Only the subbands in the band and the samples kept are ever worked out; a
 * granule that cannot be read is silent. */
int qs_read(const uint8_t *mp3, int bytes, float *out_db, int max_out,
            int *rate, int band_hz, int *trim, float **voice);
int qs_step(int rate);

/* What [qs_hops] says of each hop. */
enum {
    QS_RMS,          /* around the hop's centre, over a tapered 40 ms */
    QS_RMS_FRAME,    /* of the four hops ending with it */
    QS_PITCH_HZ,     /* 60 to 600; 0 where the voice has none */
    QS_CLARITY,      /* 0..1, how alike one period and the next are */
    QS_PITCH_LEAD,   /* hops from the centre of what the pitch was read from to the hop's (never above 0) */
    QS_CHANGE,       /* dB the sound's colour differs 60 ms either side: low on one vowel, high between two */
    QS_HOP_FIELDS
};

/* Loudness, pitch and change of colour of [n] samples at [rate], for each whole hop of [hop]
 * samples: QS_HOP_FIELDS floats each. The pitch is the likeliest path through
 * the whole recording (Boersma 1993): each hop offers the lags it repeats at,
 * and leaps between hops cost. A hop judged alone hears a third of a low voice
 * an octave off now and then. Returns the hops written, -1 if out of memory.
 * Every product of two samples is made once. */
int qs_hops(const float *samples, int n, int rate, int hop, float *out);

/* Where in its granule a level is heard, as a share of the granule. The
 * MDCT window spans two granules, so the energy lands late; 0.8 best
 * matched decoded PCM across seven reciters. */
#define QS_CENTRE 0.8

#ifdef __cplusplus
}
#endif
#endif
