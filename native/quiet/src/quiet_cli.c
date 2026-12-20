/* quiet FILE.mp3 [BAND_HZ] — one line per granule: seconds<TAB>dB, on the
 * gapless clock. For offline tools that would rather pipe than link. */
#include <stdio.h>
#include <stdlib.h>
#include "quiet.h"

int main(int argc, char **argv) {
    if (argc < 2) { fprintf(stderr, "usage: quiet FILE.mp3 [BAND_HZ]\n"); return 2; }
    FILE *f = fopen(argv[1], "rb");
    if (!f) { perror(argv[1]); return 1; }
    fseek(f, 0, SEEK_END); long size = ftell(f); fseek(f, 0, SEEK_SET);
    uint8_t *data = malloc(size > 0 ? (size_t)size : 1);
    if (!data || fread(data, 1, (size_t)size, f) != (size_t)size) { fclose(f); return 1; }
    fclose(f);
    int cap = (int)(size / 24 + 64);
    float *db = malloc(sizeof(float) * (size_t)cap);
    int rate = 0, trim = 0;
    int n = qs_levels(data, (int)size, db, cap, &rate, argc > 2 ? atoi(argv[2]) : 4000, &trim);
    if (n <= 0 || rate <= 0) { fprintf(stderr, "%s: no MP3 audio\n", argv[1]); return 1; }
    for (int g = 0; g < n; g++)
        printf("%.4f\t%.2f\n", ((g + QS_CENTRE) * QS_GRANULE - trim) / (double)rate, db[g]);
    free(db);
    free(data);
    return 0;
}
