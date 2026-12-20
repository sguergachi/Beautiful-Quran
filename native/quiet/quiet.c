/* Partial MP3 decode for loudness: Huffman-decoded spectrum up to a band,
 * first channel only (mid in M/S frames), no stereo processing, no IMDCT,
 * no synthesis filterbank. One dB value per granule. */
#define MINIMP3_IMPLEMENTATION
#define MINIMP3_ONLY_MP3
#include "minimp3_quiet.h"
#include <math.h>

/* Returns granules written; *rate gets the sample rate. */
/* *trim gets the samples a gapless player drops from the start (LAME
 * encoder delay + the decoder's 529), 0 without a LAME tag. */
int qs_levels(const uint8_t *mp3, int bytes, float *out_db, int max_out, int *rate, int band_hz, int *trim) {
    int first = 1;
    *trim = 0;
    mp3dec_t dec; memset(&dec, 0, sizeof(dec));
    static mp3dec_scratch_t scratch;
    int n = 0, pos = 0, free_format = 0, frame_size = 0;
    *rate = 0;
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
        int main_data_begin = L3_read_side_info(bs_frame, scratch.gr_info, hdr);
        if (main_data_begin < 0 || bs_frame->pos > bs_frame->limit) { memset(&dec, 0, sizeof(dec)); continue; }
        int ok = L3_restore_reservoir(&dec, bs_frame, &scratch, main_data_begin);
        int grs = HDR_TEST_MPEG1(hdr) ? 2 : 1;
        for (int igr = 0; igr < grs && n < max_out; igr++) {
            L3_gr_info_t *gr = scratch.gr_info + igr * nch;
            double e = 0;
            if (ok) {
                memset(scratch.grbuf[0], 0, sizeof(float) * 576);
                int limit = scratch.bs.pos + gr[0].part_23_length;
                L3_decode_scalefactors(dec.header, scratch.ist_pos[0], &scratch.bs, gr, scratch.scf, 0);
                L3_huffman(scratch.grbuf[0], &scratch.bs, gr, scratch.scf, limit);
                for (int ch = 1; ch < nch; ch++) scratch.bs.pos += gr[ch].part_23_length;
                for (int k = 0; k < bins; k++) e += (double)scratch.grbuf[0][k] * scratch.grbuf[0][k];
            }
            out_db[n++] = ok ? (float)(10.0 * log10(e / bins + 1e-12)) : -120.0f;
        }
        L3_save_reservoir(&dec, &scratch);
    }
    return n;
}
