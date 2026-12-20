#define MINIMP3_IMPLEMENTATION
#define MINIMP3_ONLY_MP3
#include "../minimp3-src/minimp3.h"
int full_decode(const uint8_t *mp3, int bytes) {
    static mp3dec_t dec; mp3dec_init(&dec); memset(&dec,0,sizeof dec);
    static short pcm[MINIMP3_MAX_SAMPLES_PER_FRAME];
    mp3dec_frame_info_t info; int samples = 0, pos = 0;
    while (pos < bytes) {
        int s = mp3dec_decode_frame(&dec, mp3 + pos, bytes - pos, pcm, &info);
        if (!info.frame_bytes) break;
        pos += info.frame_bytes; samples += s;
    }
    return samples;
}
