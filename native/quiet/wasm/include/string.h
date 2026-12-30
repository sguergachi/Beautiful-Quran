#pragma once
#include <stddef.h>
/* Compiled to wasm's own memory.copy and memory.fill. */
#define memcpy __builtin_memcpy
#define memmove __builtin_memmove
#define memset __builtin_memset
int memcmp(const void *, const void *, size_t);
