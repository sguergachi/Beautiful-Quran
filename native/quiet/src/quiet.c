/* Partial MP3 decode for loudness (see include/quiet.h). Built on minimp3
 * (CC0) with minimp3_quiet.patch, which stops Huffman decoding at the band
 * asked for: the spectrum above it is skipped by its bit length, unread. */
#define MINIMP3_IMPLEMENTATION
#define MINIMP3_ONLY_MP3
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

int qs_levels(const uint8_t *mp3, int bytes, float *out_db, int max_out, int *rate, int band_hz, int *trim) {
    int first = 1;
    *trim = 0;
    *rate = 0;
    mp3dec_t dec; memset(&dec, 0, sizeof(dec));
    /* Per call, not static: calls may run on several threads at once. */
    mp3dec_scratch_t *heap = malloc(sizeof(mp3dec_scratch_t));
    if (!heap) return -1;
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
            for (int igr = 0; igr < grs && n < max_out; igr++, n++) out_db[n] = n ? out_db[n - 1] : -120.0f;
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
            out_db[n++] = (float)(10.0 * log10(e / bins + 1e-12));
        }
        L3_save_reservoir(&dec, &scratch);
    }
#undef scratch
    free(heap);
    return n;
}
