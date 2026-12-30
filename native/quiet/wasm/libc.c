/* The few functions of the C library the engine calls, for a build with none
 * (wasm32-unknown-unknown). A verse is read by an instance of its own, thrown
 * away with its memory, so nothing is ever freed. */
#include <math.h>
#include <stdlib.h>
#include <string.h>

extern unsigned char __heap_base;
static size_t top;  /* the first byte not given out */
static size_t last; /* the newest block, which alone can grow where it stands */

/* The size of a block, kept just before it. */
#define SIZE(p) (((size_t *)(p))[-1])

static int reach(size_t end) {
    size_t have = (size_t)__builtin_wasm_memory_size(0) << 16;
    if (end < top) return 0;
    if (end > have && __builtin_wasm_memory_grow(0, (end - have + 0xffff) >> 16) == (size_t)-1) return 0;
    top = end;
    return 1;
}

__attribute__((export_name("alloc"))) void *malloc(size_t n) {
    if (!top) top = (size_t)&__heap_base;
    size_t p = (top + sizeof(size_t) + 15) & ~(size_t)15;
    if (p < top || p + n < p || !reach(p + n)) return NULL;
    last = p;
    SIZE(p) = n;
    return (void *)p;
}

void free(void *p) { (void)p; }

void *calloc(size_t count, size_t each) {
    size_t n;
    if (__builtin_mul_overflow(count, each, &n)) return NULL;
    void *p = malloc(n);
    if (p) memset(p, 0, n);
    return p;
}

void *realloc(void *old, size_t n) {
    if (!old) return malloc(n);
    size_t p = (size_t)old, had = SIZE(p);
    if (n <= had) return old;
    if (p == last) {
        if (p + n < p || !reach(p + n)) return NULL;
        SIZE(p) = n;
        return old;
    }
    void *moved = malloc(n);
    if (moved) memcpy(moved, old, had);
    return moved;
}

int memcmp(const void *a, const void *b, size_t n) {
    const unsigned char *x = a, *y = b;
    for (; n; n--, x++, y++) if (*x != *y) return *x - *y;
    return 0;
}

/* The page's own Math; the engine keeps only a float of each. */
__attribute__((import_module("math"), import_name("log2"))) double page_log2(double);
__attribute__((import_module("math"), import_name("log10"))) double page_log10(double);
__attribute__((import_module("math"), import_name("cos"))) double page_cos(double);
float log2f(float x) { return (float)page_log2(x); }
double log10(double x) { return page_log10(x); }
double cos(double x) { return page_cos(x); }
