/* A voice's loudness, pitch and colour, hop by hop (see qs_hops in include/quiet.h). */
#include "quiet.h"
#include <math.h>
#include <stdlib.h>
#include <string.h>

typedef float f4 __attribute__((vector_size(16), aligned(4)));

/* sums[l - 1] += the sum over j < n of x[j] x[j + l], for lags 1..[lags].
 * [lags] is a multiple of 8: eight lags at once share every load. */
static void correlate(const float *x, int n, int lags, float *sums) {
    for (int lag = 1; lag <= lags; lag += 8) {
        const float *y = x + lag;
        f4 s[8] = {{0}};
        int j = 0;
        for (; j + 4 <= n; j += 4) {
            f4 a = *(const f4 *)(x + j);
            s[0] += a * *(const f4 *)(y + j);
            s[1] += a * *(const f4 *)(y + j + 1);
            s[2] += a * *(const f4 *)(y + j + 2);
            s[3] += a * *(const f4 *)(y + j + 3);
            s[4] += a * *(const f4 *)(y + j + 4);
            s[5] += a * *(const f4 *)(y + j + 5);
            s[6] += a * *(const f4 *)(y + j + 6);
            s[7] += a * *(const f4 *)(y + j + 7);
        }
        for (int k = 0; k < 8; k++) {
            float t = s[k][0] + s[k][1] + s[k][2] + s[k][3];
            for (int i = j; i < n; i++) t += x[i] * y[i + k];
            sums[lag - 1 + k] += t;
        }
    }
}

/* One pitch a frame may have: how well the sound repeats at it, and what that scores. */
typedef struct { float hz, lag, clear, score; } pitch;

enum { MIN_HZ = 60, MAX_HZ = 600, WINDOW = 4, CHOICES = 8 };
/* Boersma's path (docs/TARJI.md), costs per 10 ms: a leap of an octave, and falling silent or starting. */
static const float LEAP = 0.35f, TURN = 0.14f, LOW = 0.01f, VOICED = 0.45f, SILENT = 0.03f;

/* The [found] pitches [near] offers, best kept. near[l]: how alike the frame and itself l samples on are. */
static void choose(const float *near, int from, int to, int rate, pitch *found) {
    for (int l = from; l <= to; l++) {
        if (!(near[l] > 0.3f && near[l] >= near[l - 1] && near[l] > near[l + 1])) continue;
        float curve = near[l - 1] - 2 * near[l] + near[l + 1];
        float off = curve < 0 ? 0.5f * (near[l - 1] - near[l + 1]) / curve : 0;
        float lag = l + off, clear = near[l] - 0.25f * (near[l - 1] - near[l + 1]) * off;
        if (lag * MIN_HZ > rate || lag * MAX_HZ < rate) continue;
        if (clear > 1) clear = 1;
        /* The shorter of two as good: twice a period repeats as well as one. */
        float score = clear - LOW * log2f(lag * MAX_HZ / rate);
        int worst = 1;
        for (int k = 2; k < CHOICES; k++) if (found[k].score < found[worst].score) worst = k;
        if (score > found[worst].score) found[worst] = (pitch){ rate / lag, lag, clear, score };
    }
}

/* A sound's colour: the shape of its spectrum, apart from how loud it is, read
 * in BANDS spread as the ear hears them. COLOUR_US of autocorrelation is
 * enough to show the vowel and too little to show the pitch (up to about
 * 400 Hz), so a note may waver or shake and keep its colour. Colours are
 * compared APART hops either side of a hop. */
enum { BANDS = 10, COLOUR_US = 2000, APART = 3 };
static const double BAND_HZ[BANDS] = { 200, 371, 574, 816, 1104, 1446, 1853, 2338, 2914, 3600 };

/* [bands]: dB, their mean taken away, of the sound whose products with itself
 * 0..[lags] samples on are [r]; [waves] holds BANDS rows of cos for lags 1..[lags]. */
static void colour(float own, const float *r, const float *waves, int lags, float *bands) {
    float mean = 0;
    for (int b = 0; b < BANDS; b++) {
        float power = own;
        for (int l = 0; l < lags; l++) power += 2 * r[l] * waves[b * lags + l];
        /* A band 30 dB under the whole is empty: what is left there is noise. */
        if (power < 1e-3f * own) power = 1e-3f * own;
        bands[b] = 3.0103f * log2f(power);
        mean += bands[b] / BANDS;
    }
    for (int b = 0; b < BANDS; b++) bands[b] -= mean;
}

/* The waves [colour] reads bands with, tapered so that each band is broad. */
static void tune(int rate, int lags, float *waves) {
    for (int b = 0; b < BANDS; b++)
        for (int l = 0; l < lags; l++)
            waves[b * lags + l] = (float)((1 - (l + 1.0) / (lags + 1)) * cos(6.283185307179586 * BAND_HZ[b] * (l + 1) / rate));
}

int qs_hops(const float *samples, int n, int rate, int hop, float *out) {
    static const float TAPER[WINDOW] = { 0.1464f, 0.8536f, 0.8536f, 0.1464f }; /* Hann, over 40 ms */
    const int hops = hop > 0 ? n / hop : 0, halves = 2 * hops;
    const int longest = rate / MIN_HZ + 1, lags = (longest + 8) / 8 * 8;
    const int shortest = rate / MAX_HZ > 2 ? rate / MAX_HZ : 2;
    const int near_by = (int)((long long)rate * COLOUR_US / 1000000);
    const int shades = near_by < lags ? near_by : lags;
    if (hops <= 0) return 0;
    if (shortest >= longest) return -1;
    const size_t all = (size_t)hops * hop;
    /* A tail of zeros: the last frames are paired with what never came. */
    float *x = calloc(all + 2 * lags + 8, sizeof(float));
    double *energy = malloc(sizeof(double) * (all + lags + 2));
    /* Of the last four half hops: their products with what comes each lag later, and that sound's own strength. */
    float *sums = calloc((size_t)lags * WINDOW, sizeof(float));
    float *later = calloc((size_t)lags * WINDOW, sizeof(float));
    float *near = malloc(sizeof(float) * (lags + 2));
    pitch *found = calloc((size_t)hops * CHOICES, sizeof(pitch));
    float *total = malloc(sizeof(float) * CHOICES * 2);
    signed char *from = malloc((size_t)hops * CHOICES);
    float *waves = malloc(sizeof(float) * BANDS * (size_t)(shades + 1));
    float *bands = calloc((size_t)hops * BANDS, sizeof(float));
    float *r = malloc(sizeof(float) * (size_t)(shades + 1));
    int done = -1;
    if (!x || !energy || !sums || !later || !near || !found || !total || !from || !waves || !bands || !r) goto end;
    tune(rate, shades, waves);
    memcpy(x, samples, sizeof(float) * all);
    energy[0] = 0;
    for (size_t i = 0; i <= all + lags; i++) energy[i + 1] = energy[i] + (double)x[i] * x[i];
#define START(half) ((half) * hop / 2)
#define ENERGY(half, l) (float)(energy[START((half) + 1) + (l)] - energy[START(half) + (l)])

    /* Loudness, tapered: a hop cut square holds two periods of a low voice or
     * three as they fall, and would shimmer with it. */
    float loudest = 0;
    memset(out, 0, sizeof(float) * (size_t)hops * QS_HOP_FIELDS);
    for (int h = 0; h < hops; h++) {
        float *o = out + (size_t)h * QS_HOP_FIELDS, sum = 0;
        for (int k = 0; k < WINDOW; k++) {
            int b = 2 * h - 1 + k;
            if (b >= 0 && b < halves) sum += TAPER[k] * ENERGY(b, 0);
        }
        o[QS_RMS] = sqrtf(sum / hop);
        int end = (h + 1) * hop, first = h >= 3 ? end - 4 * hop : 0;
        o[QS_RMS_FRAME] = (float)sqrt((energy[end] - energy[first]) / (4 * hop));
        if (o[QS_RMS] > loudest) loudest = o[QS_RMS];
    }

    /* What pitch each frame may have; the first choice is none. */
    for (int h = 0, b = 0; h < hops; h++) {
        for (; b < halves && b <= 2 * h + 2; b++) {
            float *s = sums + (size_t)(b % WINDOW) * lags, *e = later + (size_t)(b % WINDOW) * lags;
            memset(s, 0, sizeof(float) * lags);
            correlate(x + START(b), START(b + 1) - START(b), lags, s);
            for (int l = 1; l <= lags; l++) e[l - 1] = ENERGY(b, l);
        }
        pitch *f = found + (size_t)h * CHOICES;
        float loud = loudest > 0 ? out[(size_t)h * QS_HOP_FIELDS + QS_RMS] / loudest : 0;
        float hush = 2 - loud / SILENT * (1 + VOICED);
        f[0].score = VOICED + (hush > 0 ? hush : 0);
        for (int k = 1; k < CHOICES; k++) f[k].score = -1e9f;
        float own = 0, w[WINDOW];
        const float *s[WINDOW], *e[WINDOW];
        for (int k = 0; k < WINDOW; k++) {
            int half = 2 * h - 1 + k, inside = half >= 0 && half < halves;
            w[k] = inside ? TAPER[k] : 0;
            s[k] = sums + (size_t)((half + WINDOW) % WINDOW) * lags;
            e[k] = later + (size_t)((half + WINDOW) % WINDOW) * lags;
            if (inside) own += w[k] * ENERGY(half, 0);
        }
        if (own <= 1e-9f) continue;
        for (int l = 0; l < shades; l++) r[l] = w[0] * s[0][l] + w[1] * s[1][l] + w[2] * s[2][l] + w[3] * s[3][l];
        colour(own, r, waves, shades, bands + (size_t)h * BANDS);
        for (int l = 0; l < lags; l += 4) {
#define AT(p) (*(const f4 *)((p) + l))
            f4 pair = w[0] * AT(s[0]) + w[1] * AT(s[1]) + w[2] * AT(s[2]) + w[3] * AT(s[3]);
            f4 other = own * (w[0] * AT(e[0]) + w[1] * AT(e[1]) + w[2] * AT(e[2]) + w[3] * AT(e[3])) + 1e-12f;
#undef AT
            for (int k = 0; k < 4; k++) near[l + 1 + k] = pair[k] / sqrtf(other[k]);
        }
        choose(near, shortest, longest - 1, rate, f);
    }

    for (int h = 0; h < hops; h++) {
        const float *before = bands + (size_t)(h > APART ? h - APART : 0) * BANDS;
        const float *after = bands + (size_t)(h + APART < hops ? h + APART : hops - 1) * BANDS;
        float sum = 0;
        for (int b = 0; b < BANDS; b++) sum += (after[b] - before[b]) * (after[b] - before[b]);
        out[(size_t)h * QS_HOP_FIELDS + QS_CHANGE] = sqrtf(sum / BANDS);
    }

    /* The one path through the verse that scores best: a voice does not leap
     * an octave and back for a moment, however well a moment would bear it. */
    const float steps = 100.0f * hop / rate;
    float *now = total, *was = total + CHOICES;
    for (int h = 0; h < hops; h++) {
        pitch *f = found + (size_t)h * CHOICES, *g = f - CHOICES;
        for (int k = 0; k < CHOICES; k++) {
            from[(size_t)h * CHOICES + k] = 0;
            now[k] = f[k].score;
            if (!h || f[k].score < -1e8f) continue;
            float best = -1e18f, note = f[k].hz > 0 ? log2f(f[k].hz) : 0;
            for (int j = 0; j < CHOICES; j++) {
                if (g[j].score < -1e8f) continue;
                float cost = !j != !k ? TURN : k ? LEAP * fabsf(note - g[j].lag) : 0;
                float value = was[j] - steps * cost;
                if (value > best) { best = value; from[(size_t)h * CHOICES + k] = (signed char)j; }
            }
            now[k] += best;
        }
        /* The frame before is done with its lags in samples: keep notes there for the next. */
        for (int k = 1; k < CHOICES; k++) if (f[k].hz > 0) f[k].lag = log2f(f[k].hz);
        float *t = now; now = was; was = t;
    }
    int at = 0;
    for (int k = 1; k < CHOICES; k++) if (was[k] > was[at]) at = k;
    for (int h = hops - 1; h >= 0; h--) {
        pitch *f = found + (size_t)h * CHOICES + at;
        float *o = out + (size_t)h * QS_HOP_FIELDS;
        if (at) {
            o[QS_PITCH_HZ] = f->hz;
            o[QS_CLARITY] = f->clear;
            o[QS_PITCH_LEAD] = -0.5f * rate / f->hz / hop;
        }
        at = from[(size_t)h * CHOICES + at];
    }
    done = hops;
#undef START
#undef ENERGY
end:
    free(x); free(energy); free(sums); free(later); free(near); free(found); free(total); free(from); free(waves); free(bands); free(r);
    return done;
}
