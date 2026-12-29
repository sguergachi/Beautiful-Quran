package com.beautifulquran.domain

/**
 * The whole platform surface of the shared logic. Anything added here must be
 * something Kotlin's common library cannot do.
 */

/** Canonical decomposition (Unicode NFD): "ā" becomes "a" and a combining macron. */
expect fun normalizeNfd(text: String): String

/** Lowercase hex SHA-256. Synchronous everywhere, which the browser's own is not. */
expect fun sha256Hex(bytes: ByteArray): String

/** Remembers [compute]'s answer per key, computing each once even across threads. */
expect fun <K : Any, V : Any> concurrentMemo(compute: (K) -> V): (K) -> V
