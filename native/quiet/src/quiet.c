/* Partial MP3 decode for loudness (see include/quiet.h). Built on minimp3
 * (CC0) with minimp3_quiet.patch, which stops Huffman decoding at the band
 * asked for: the spectrum above it is skipped by its bit length, unread. */
#define MINIMP3_IMPLEMENTATION
#define MINIMP3_ONLY_MP3
#define MINIMP3_FLOAT_OUTPUT
#include "minimp3_quiet.h"
#include "quiet.h"
#include <math.h>
#include <stdlib.h>

/* An ID3v2 tag's size, header included; 0 if [mp3] does not open with one. */
static int id3_size(const uint8_t *mp3, int bytes) {
    if (bytes < 10 || memcmp(mp3, "ID3", 3)) return 0;
    int size = ((mp3[6] & 0x7F) << 21) | ((mp3[7] & 0x7F) << 14) | ((mp3[8] & 0x7F) << 7) | (mp3[9] & 0x7F);
    size += 10 + ((mp3[5] & 0x10) ? 10 : 0);
    return size <= bytes ? size : bytes;
}

/* The encoder delay an iTunSMPB comment declares (" 00000000 DDDDDDDD PPPPPPPP ..."),
 * as the app's verse clips and iTunes write it; -1 if absent. */
static int itunsmpb_delay(const uint8_t *tag, int size) {
    for (int k = 0; k + 8 <= size; k++) {
        if (memcmp(tag + k, "iTunSMPB", 8)) continue;
        int field = 0, digits = 0, value = 0;
        for (int i = k + 8; i < size && i < k + 80; i++) {
            int c = tag[i], hex = c >= '0' && c <= '9' ? c - '0' : c >= 'A' && c <= 'F' ? c - 'A' + 10
                : c >= 'a' && c <= 'f' ? c - 'a' + 10 : -1;
            if (hex >= 0) { value = value * 16 + hex; digits++; continue; }
            if (digits) { if (++field == 2) return value; digits = 0; value = 0; }
        }
        return field == 1 && digits ? value : -1;
    }
    return -1;
}

/* minimp3's synthesis of one granule of one channel (mp3d_synth, mono),
 * keeping every [step]th sample: the band is already below the new rate's
 * Nyquist, so there is nothing to filter and the samples left out are never
 * worked out. [bands] holds 32 subbands of 18 slots, [z] the 15 slot pairs
 * carried from the granule before and room for this one's 18 slots. */
static void synth_every(float *bands, float *z, int step, float *out) {
    /* The synthesis window by row (pair i), as mp3d_synth reads it: w0, w1 of taps 0..7. */
    static const float win[15][16] = {
        {-1,26,-31,208,218,401,-519,2063,2000,4788,-5517,7134,5959,35640,-39336,74992},
        {-1,24,-35,202,222,347,-581,2080,1952,4425,-5879,7640,5288,33791,-41176,74856},
        {-1,21,-38,196,225,294,-645,2087,1893,4063,-6237,8092,4561,31947,-43006,74630},
        {-1,19,-41,190,227,244,-711,2085,1822,3705,-6589,8492,3776,30112,-44821,74313},
        {-1,17,-45,183,228,197,-779,2075,1739,3351,-6935,8840,2935,28289,-46617,73908},
        {-1,16,-49,176,228,153,-848,2057,1644,3004,-7271,9139,2037,26482,-48390,73415},
        {-2,14,-53,169,227,111,-919,2032,1535,2663,-7597,9389,1082,24694,-50137,72835},
        {-2,13,-58,161,224,72,-991,2001,1414,2330,-7910,9592,70,22929,-51853,72169},
        {-2,11,-63,154,221,36,-1064,1962,1280,2006,-8209,9750,-998,21189,-53534,71420},
        {-2,10,-68,147,215,2,-1137,1919,1131,1692,-8491,9863,-2122,19478,-55178,70590},
        {-3,9,-73,139,208,-29,-1210,1870,970,1388,-8755,9935,-3300,17799,-56778,69679},
        {-3,8,-79,132,200,-57,-1283,1817,794,1095,-8998,9966,-4533,16155,-58333,68692},
        {-4,7,-85,125,189,-83,-1356,1759,605,814,-9219,9959,-5818,14548,-59838,67629},
        {-4,7,-91,117,177,-106,-1428,1698,402,545,-9416,9916,-7154,12980,-61289,66494},
        {-5,6,-97,111,163,-127,-1498,1634,185,288,-9585,9838,-8540,11455,-62684,65290},
    };
    mp3d_DCT_II(bands, 18);
    memset(z + 15*64, 0, sizeof(float) * 64 * 18);
    float pcm[64];
    for (int t = 0; t < 18; t += 2) {
        const float *x = bands + t;
        float *v = z + t*64, *in = v + 15*64;
        in[4*15] = x[18*16]; in[4*15 + 2] = x[0];
        in[4*31] = x[1 + 18*16]; in[4*31 + 2] = x[1];
        mp3d_synth_pair(pcm, 1, v + 4*15);
        mp3d_synth_pair(pcm + 32, 1, v + 4*15 + 64);
        for (int i = 14; i >= 0; i--) {
            in[4*i] = x[18*(31 - i)];
            in[4*i + 2] = x[1 + 18*(31 - i)];
            in[4*i + 64] = x[1 + 18*(1 + i)];
            in[4*i - 64 + 2] = x[18*(1 + i)];
            if ((15 - i) % step) continue; /* neither of its samples is kept */
            for (int slot = 0; slot < 2; slot++) {
                const float *w = win[14 - i];
                float a = 0, b = 0;
                for (int k = 0; k < 8; k++) {
                    float vz = in[4*i + 2*slot - 64*k], vy = in[4*i + 2*slot - 64*(15 - k)];
                    b += vz*w[2*k + 1] + vy*w[2*k];
                    float d = vz*w[2*k] - vy*w[2*k + 1];
                    a += k & 1 ? -d : d;
                }
                pcm[32*slot + 15 - i] = a * (1.0f/32768.0f);
                pcm[32*slot + 17 + i] = b * (1.0f/32768.0f);
            }
        }
        for (int j = 0; j < 64; j += step) *out++ = pcm[j];
    }
    memmove(z, z + 18*64, sizeof(float) * 64 * 15);
}

/* The hybrid filterbank of one channel's [bands] lowest subbands, the rest being empty. */
static void subbands(float *lines, float *scratch, float *overlap, const L3_gr_info_t *gr, const uint8_t *hdr, int bands) {
    int n_long = (gr->mixed_block_flag ? 2 : 0) << (int)(HDR_GET_MY_SAMPLE_RATE(hdr) == 2);
    if (gr->n_short_sfb) L3_reorder(lines + n_long*18, scratch, gr->sfbtab + gr->n_long_sfb);
    L3_antialias(lines, gr->n_short_sfb ? n_long - 1 : bands - 1);
    static const float window[2][18] = {
        { 0.99904822f,0.99144486f,0.97629601f,0.95371695f,0.92387953f,0.88701083f,0.84339145f,0.79335334f,0.73727734f,0.04361938f,0.13052619f,0.21643961f,0.30070580f,0.38268343f,0.46174861f,0.53729961f,0.60876143f,0.67559021f },
        { 1,1,1,1,1,1,0.99144486f,0.92387953f,0.79335334f,0,0,0,0,0,0,0.13052619f,0.38268343f,0.60876143f }
    };
    if (n_long) L3_imdct36(lines, overlap, window[0], n_long);
    float *rest = lines + 18*n_long, *over = overlap + 9*n_long;
    if (gr->block_type == SHORT_BLOCK_TYPE) L3_imdct_short(rest, over, bands - n_long);
    else L3_imdct36(rest, over, window[gr->block_type == STOP_BLOCK_TYPE], bands - n_long);
    memset(lines + 18*bands, 0, sizeof(float) * 18 * (32 - bands));
    L3_change_sign(lines);
}

/* Every how many samples [qs_read] keeps one: down to 8-12 kHz, whatever the file's rate. */
int qs_step(int rate) { return rate >= 32000 ? 4 : rate >= 16000 ? 2 : 1; }

int qs_levels(const uint8_t *mp3, int bytes, float *out_db, int max_out, int *rate, int band_hz, int *trim) {
    return qs_read(mp3, bytes, out_db, max_out, rate, band_hz, trim, NULL);
}

int qs_read(const uint8_t *mp3, int bytes, float *out_db, int max_out, int *rate, int band_hz, int *trim, float **voice) {
    float *heard = NULL;
    int room = 0; /* granules [heard] has space for */
    int first = 1;
    *trim = 0;
    *rate = 0;
    mp3dec_t dec; memset(&dec, 0, sizeof(dec));
    /* Per call, not static: calls may run on several threads at once. */
    mp3dec_scratch_t *heap = malloc(sizeof(mp3dec_scratch_t));
    float *slots = voice ? calloc(64 * (15 + 18), sizeof(float)) : NULL;
    if (!heap || (voice && !slots)) { free(heap); free(slots); return -1; }
#define scratch (*heap)
    int n = 0, pos = id3_size(mp3, bytes), free_format = 0, frame_size = 0;
    /* A gapless player trims what iTunSMPB declares, plus its own decoder delay;
     * a LAME tag, read below, says the same for files LAME wrote. */
    int smpb = pos ? itunsmpb_delay(mp3, pos) : -1;
    if (smpb >= 0) *trim = smpb + 529;
    while (pos < bytes && n < max_out) {
        int i = mp3d_find_frame(mp3 + pos, bytes - pos, &free_format, &frame_size);
        if (!frame_size || pos + i + frame_size > bytes) break;
        const uint8_t *hdr = mp3 + pos + i;
        pos += i + frame_size;
        if (HDR_GET_LAYER(hdr) != 1) continue; /* layer III only */
        if (first) {
            first = 0;
            int nch0 = HDR_IS_MONO(hdr) ? 1 : 2;
            int off = HDR_SIZE + (HDR_TEST_MPEG1(hdr) ? (nch0 == 1 ? 17 : 32) : (nch0 == 1 ? 9 : 17));
            /* Encoders disagree on whether a CRC moves the tag: look at both. */
            int tagged = 0;
            for (int crc = 0; crc <= (HDR_IS_CRC(hdr) ? 2 : 0) && !tagged; crc += 2)
                tagged = off + crc + 4 <= frame_size &&
                    (!memcmp(hdr + off + crc, "Xing", 4) || !memcmp(hdr + off + crc, "Info", 4));
            if (tagged) {
                /* The tag frame carries no audio; a LAME extension gives the encoder delay. */
                for (int k = off; k + 24 <= frame_size; k++) if (!memcmp(hdr + k, "LAME", 4)) {
                    *trim = ((hdr[k + 21] << 4) | (hdr[k + 22] >> 4)) + 529;
                    break;
                }
                continue;
            }
        }
        int hz = hdr_sample_rate_hz(hdr);
        if (!*rate) *rate = hz;
        int bins = (int)((long)band_hz * 1152 / hz) + 1; if (bins > 576) bins = 576;
        qs_pair_cap = (bins + 1) / 2;
        int nch = HDR_IS_MONO(hdr) ? 1 : 2;
        int step = qs_step(*rate), kept = QS_GRANULE / step;
        if (voice && n + 2 > room) {
            int more = room ? room * 2 : 1024;
            float *grown = realloc(heard, sizeof(float) * (size_t)more * kept);
            if (!grown) { free(heard); free(slots); free(heap); return -1; }
            heard = grown;
            room = more;
        }
        bs_t bs_frame[1];
        bs_init(bs_frame, hdr + HDR_SIZE, frame_size - HDR_SIZE);
        if (HDR_IS_CRC(hdr)) get_bits(bs_frame, 16);
        memset(scratch.ist_pos, 0, sizeof(scratch.ist_pos));
        memcpy(dec.header, hdr, HDR_SIZE);
        int grs = HDR_TEST_MPEG1(hdr) ? 2 : 1;
        int main_data_begin = L3_read_side_info(bs_frame, scratch.gr_info, hdr);
        if (main_data_begin < 0 || bs_frame->pos > bs_frame->limit) {
            /* A frame that will not parse still takes its time: keep every
             * later level at its own moment, and start the reservoir afresh. */
            for (int igr = 0; igr < grs && n < max_out; igr++, n++) {
                out_db[n] = n ? out_db[n - 1] : -120.0f;
                if (voice) memset(heard + (size_t)n * kept, 0, sizeof(float) * (size_t)kept);
            }
            memset(&dec, 0, sizeof(dec));
            continue;
        }
        int ok = L3_restore_reservoir(&dec, bs_frame, &scratch, main_data_begin);
        for (int igr = 0; igr < grs && n < max_out; igr++) {
            L3_gr_info_t *gr = scratch.gr_info + igr * nch;
            if (!ok) {
                /* Unreadable without the frames before it: hold the last level
                 * rather than invent a silence. */
                out_db[n] = n ? out_db[n - 1] : -120.0f;
                if (voice) memset(heard + (size_t)n * kept, 0, sizeof(float) * (size_t)kept);
                n++;
                continue;
            }
            /* The level is the mid channel's, (L+R)/sqrt 2: what a listener
             * hears of both speakers. M/S frames code it as channel 0; L/R
             * frames (all of Hani ar-Rifai's, most of As-Sudais's) need the
             * second channel's band too. */
            int lr = nch == 2 && !HDR_IS_MS_STEREO(hdr);
            double e = 0;
            for (int ch = 0; ch < nch; ch++) {
                if (ch == 1 && !lr) { scratch.bs.pos += gr[ch].part_23_length; continue; }
                memset(scratch.grbuf[ch], 0, sizeof(float) * 576);
                int limit = scratch.bs.pos + gr[ch].part_23_length;
                L3_decode_scalefactors(dec.header, scratch.ist_pos[ch], &scratch.bs, gr + ch, scratch.scf, ch);
                L3_huffman(scratch.grbuf[ch], &scratch.bs, gr + ch, scratch.scf, limit);
            }
            const float *a = scratch.grbuf[0], *b = scratch.grbuf[1];
            if (!lr) {
                for (int k = 0; k < bins; k++) e += (double)a[k] * a[k];
            } else if (gr[0].block_type == gr[1].block_type && gr[0].mixed_block_flag == gr[1].mixed_block_flag) {
                for (int k = 0; k < bins; k++) { double m = a[k] + b[k]; e += 0.5 * m * m; }
            } else {
                /* Window shapes differ, so lines do not pair up: the channels'
                 * mean power, which only uncorrelated sound tells apart. */
                for (int k = 0; k < bins; k++) e += 0.5 * ((double)a[k] * a[k] + (double)b[k] * b[k]);
            }
            if (voice) {
                /* Aliasing between bands reaches one past the last with anything in it. */
                int bands = (bins + 17) / 18 + 1; if (bands > 32) bands = 32;
                float *m = scratch.grbuf[0], *r = scratch.grbuf[1], *over = dec.mdct_overlap[0];
                if (!lr) subbands(m, scratch.syn[0], over, gr, hdr, bands);
                else if (gr[0].block_type == gr[1].block_type && gr[0].mixed_block_flag == gr[1].mixed_block_flag) {
                    for (int k = 0; k < 18*bands; k++) m[k] = 0.5f * (m[k] + r[k]);
                    subbands(m, scratch.syn[0], over, gr, hdr, bands);
                } else {
                    /* Two window shapes: each its own way into the bands, which then add up. */
                    float tail[9*32] = {0};
                    for (int k = 0; k < 18*bands; k++) { m[k] *= 0.5f; r[k] *= 0.5f; }
                    subbands(m, scratch.syn[0], over, gr, hdr, bands);
                    subbands(r, scratch.syn[0], tail, gr + 1, hdr, bands);
                    /* The overlap carried so far is already the pair's mean: count it once. */
                    for (int k = 0; k < 576; k++) m[k] += r[k];
                    for (int k = 0; k < 9*32; k++) over[k] += tail[k];
                }
                synth_every(m, slots, step, heard + (size_t)n * kept);
            }
            out_db[n++] = (float)(10.0 * log10(e / bins + 1e-12));
        }
        L3_save_reservoir(&dec, &scratch);
    }
#undef scratch
    free(slots);
    free(heap);
    if (voice) *voice = heard;
    return n;
}
