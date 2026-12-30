package com.beautifulquran.domain

actual fun normalizeNfd(text: String): String = text.asDynamic().normalize("NFD").unsafeCast<String>()

/** JavaScript runs one thread, so a plain map is already safe. */
actual fun <K : Any, V : Any> concurrentMemo(compute: (K) -> V): (K) -> V {
    val solved = HashMap<K, V>()
    return { key -> solved.getOrPut(key) { compute(key) } }
}

/** FIPS 180-4, by hand: WebCrypto only offers it as a promise. */
actual fun sha256Hex(bytes: ByteArray): String {
    val hash = SHA_START.copyOf()
    val length = ((bytes.size + 8) / 64 + 1) * 64
    val padded = bytes.copyOf(length)
    padded[bytes.size] = 0x80.toByte()
    val bits = bytes.size.toLong() * 8
    for (i in 0 until 8) padded[length - 1 - i] = (bits ushr (8 * i)).toByte()
    val w = IntArray(64)
    for (block in 0 until length step 64) {
        for (i in 0 until 16) {
            val at = block + i * 4
            w[i] = (padded[at].toInt() and 0xff shl 24) or (padded[at + 1].toInt() and 0xff shl 16) or
                (padded[at + 2].toInt() and 0xff shl 8) or (padded[at + 3].toInt() and 0xff)
        }
        for (i in 16 until 64) {
            val a = w[i - 15]
            val b = w[i - 2]
            w[i] = w[i - 16] + (a.rotateRight(7) xor a.rotateRight(18) xor (a ushr 3)) +
                w[i - 7] + (b.rotateRight(17) xor b.rotateRight(19) xor (b ushr 10))
        }
        val s = hash.copyOf()
        for (i in 0 until 64) {
            val e = s[4]
            val a = s[0]
            val t1 = s[7] + (e.rotateRight(6) xor e.rotateRight(11) xor e.rotateRight(25)) +
                ((e and s[5]) xor (e.inv() and s[6])) + SHA_ROUNDS[i] + w[i]
            val t2 = (a.rotateRight(2) xor a.rotateRight(13) xor a.rotateRight(22)) +
                ((a and s[1]) xor (a and s[2]) xor (s[1] and s[2]))
            for (j in 7 downTo 1) s[j] = s[j - 1]
            s[4] += t1
            s[0] = t1 + t2
        }
        for (i in 0 until 8) hash[i] += s[i]
    }
    return hash.joinToString("") { it.toUInt().toString(16).padStart(8, '0') }
}

private val SHA_START = intArrayOf(
    1779033703, -1150833019, 1013904242, -1521486534, 1359893119, -1694144372, 528734635, 1541459225,
)

private val SHA_ROUNDS = intArrayOf(
    1116352408, 1899447441, -1245643825, -373957723, 961987163, 1508970993, -1841331548, -1424204075,
    -670586216, 310598401, 607225278, 1426881987, 1925078388, -2132889090, -1680079193, -1046744716,
    -459576895, -272742522, 264347078, 604807628, 770255983, 1249150122, 1555081692, 1996064986,
    -1740746414, -1473132947, -1341970488, -1084653625, -958395405, -710438585, 113926993, 338241895,
    666307205, 773529912, 1294757372, 1396182291, 1695183700, 1986661051, -2117940946, -1838011259,
    -1564481375, -1474664885, -1035236496, -949202525, -778901479, -694614492, -200395387, 275423344,
    430227734, 506948616, 659060556, 883997877, 958139571, 1322822218, 1537002063, 1747873779,
    1955562222, 2024104815, -2067236844, -1933114872, -1866530822, -1538233109, -1090935817, -965641998,
)
