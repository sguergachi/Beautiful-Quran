package com.beautifulquran.domain

import java.security.MessageDigest
import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap

actual fun normalizeNfd(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD)

actual fun sha256Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

actual fun <K : Any, V : Any> concurrentMemo(compute: (K) -> V): (K) -> V {
    val solved = ConcurrentHashMap<K, V>()
    return { key -> solved.computeIfAbsent(key, compute) }
}
