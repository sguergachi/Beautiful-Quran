package com.beautifulquran.domain

/**
 * The Latin spelling under a word that another riwāya recites differently.
 *
 * The spelling the reader shows follows Hafs. [of] writes both words by the one
 * rule that spelling follows, and takes the rule's answer for the reading's word
 * only when its answer for the Hafs word is the spelling already shown. Otherwise
 * the shown one stays: the opening letters of a chapter, and sounds Latin has no
 * sign for (imālah, an eased hamza).
 */
object RiwayaLatin {

    /**
     * [latin], the spelling shown for [hafs], as [reading] is recited. [opensVerse]
     * is for a verse's first word, whose article is said in full (al-).
     */
    fun of(hafs: String, reading: String, latin: String, opensVerse: Boolean): String {
        // The word before says this slot too, and is spelt so.
        if (reading.isEmpty()) return ""
        if (latin.isEmpty() || reading == hafs) return latin
        val print = hafs.replace("۞", "")
        val asHafs = inHafsMarks(print, reading.replace("۞", "")) ?: return latin
        val shown = spell(print, opensVerse)
        val recited = spell(asHafs, opensVerse)
        return if (recited != shown && fold(shown) == fold(latin)) recited else latin
    }

    /** ad-Duri's print has its own way to write some sounds; this puts them the Hafs print's way. */
    private fun inHafsMarks(hafs: String, reading: String): String? {
        // 81:24 keeps the print's ḍād and sets the ẓāʾ it is recited with above it.
        var word = reading.replace("ضظ", "ظ")
        SECOND_HAMZA.forEach { (eased, full) -> word = word.replace(eased, full) }
        LEADING_ALIF.find(word)?.let { alif ->
            val (prefix, vowel, mark, after) = alif.destructured
            val print = LEADING_PRINT.find(hafs)
            val opening = print?.groupValues?.get(2)?.takeIf { print.groupValues[1] == prefix }
            val alifOf = when {
                prefix.isEmpty() && vowel.isEmpty() && mark.isEmpty() && after.isEmpty() -> null
                opening == "ٱ" -> "ٱ"
                opening != null -> opening + vowel.ifEmpty { print.groupValues[3] }
                prefix.isEmpty() && mark.isNotEmpty() && print == null -> "ٱ"
                else -> null
            }
            if (alifOf != null) word = prefix + alifOf + word.substring(alif.range.last + 1)
        }
        if (EASED.containsMatchIn(word)) return null
        word = STOLEN_KASRA.replace(word) { it.value.dropLast(1) + KASRA }
        word = LEANT.replace(word) { it.value.dropLast(1) + FATHA }
        // A letter said as the doubled one after it (لَبِثتُّمۡ is labittum).
        return MERGED.replace(word, "")
    }

    private class Letter(val base: Char, var marks: String) {
        val vowel: String
            get() {
                val said = marks.mapNotNull { VOWELS[it] }.joinToString("")
                // The small meem stands for the nūn of a tanwīn.
                return if (said.length == 1 && (SMALL_MEEM in marks || LOW_MEEM in marks)) said + "n" else said
            }
        val doubled get() = SHADDA in marks
        val dagger get() = DAGGER in marks
        val closed get() = SUKUN in marks
        val hamza get() = base in HAMZAS || HAMZA_ABOVE in marks || HAMZA_BELOW in marks
    }

    private fun letters(word: String): List<Letter> {
        val letters = ArrayList<Letter>(word.length)
        val text = SEATLESS_HAMZA.replace(word) { "ء" + it.groupValues[1] }.replace("أٓ", "آ")
        for (char in text) {
            if (char in UNSOUNDED) continue
            if (char in MARKS) letters.lastOrNull()?.let { it.marks += char } else letters += Letter(char, "")
        }
        return letters.filter { SILENT !in it.marks }
    }

    private fun spell(word: String, opensVerse: Boolean): String {
        val letters = letters(word)
        val out = StringBuilder()
        var article = false
        var awaitingLam = false
        fun ends(vowels: String) = out.isNotEmpty() && out.last() in vowels
        fun lengthen(long: Char) { out.setLength(out.length - 1); out.append(long) }
        fun daggerAlif() { if (ends("a")) lengthen('ā') else out.append('ā') }

        letters.forEachIndexed { index, letter ->
            val next = letters.getOrNull(index + 1)
            val afterNext = letters.getOrNull(index + 2)
            val vowel = letter.vowel
            val bare = vowel.isEmpty() && !letter.closed && !letter.doubled
            when {
                awaitingLam -> { out.append("l-"); article = true; awaitingLam = false }
                letter.hamza -> if (vowel.isNotEmpty() || letter.base == 'آ' || letter.dagger) {
                    val long = letter.dagger || letter.base == 'آ' ||
                        (vowel == "a" && next?.base == 'ا' && next.marks.isEmpty())
                    if (ends("aiu") && !long) out.append('-')
                    out.append(vowel)
                    if (letter.dagger || letter.base == 'آ') if (vowel == "a") lengthen('ā') else out.append('ā')
                } else if (ends("iu")) out.append('\'')
                letter.base == 'ٱ' -> when {
                    // alladhī, allatī: the lām belongs to the word.
                    next?.base == 'ل' && next.doubled && afterNext != null && afterNext.base in RELATIVE ->
                        out.append(if (out.isEmpty()) "a" else "-a")
                    // al-layl is written with one lām.
                    next?.base == 'ل' && next.doubled -> {
                        out.append(if (out.isEmpty() && opensVerse) "al-" else "l-")
                        article = true
                    }
                    next?.base == 'ل' && next.vowel.isEmpty() -> {
                        if (out.isEmpty() && opensVerse) out.append('a')
                        awaitingLam = true
                    }
                    else -> {
                        val third = if (next?.doubled == true) null else afterNext?.vowel
                        if (out.isNotEmpty()) out.append('-')
                        out.append(if (third == "u") 'u' else 'i')
                    }
                }
                letter.base == 'ا' ->
                    if (vowel.isNotEmpty()) { if (out.isEmpty()) out.append(vowel) } else if (ends("a")) lengthen('ā')
                (letter.base == 'ي' || letter.base == 'ى') && bare -> when {
                    letter.dagger -> daggerAlif()
                    ends("a") -> lengthen('ā')
                    ends("i") -> lengthen('ī')
                }
                letter.base == 'و' && bare -> when {
                    letter.dagger -> if (!ends("a")) out.append('a')
                    ends("u") -> lengthen('ū')
                    ends("a") -> out.append('w')
                }
                letter.base == SMALL_YA -> if (ends("i")) lengthen('ī')
                else -> {
                    val sound = SOUNDS[letter.base] ?: return ""
                    val twice = letter.doubled && index > 0 && !article && sound.length == 1 && !ends("-")
                    val afterFrontVowel = ends("iu") && !twice
                    out.append(sound)
                    if (twice) out.append(sound)
                    if (letter.closed && next != null && afterFrontVowel) out.append('\'')
                    out.append(vowel)
                    if (letter.dagger) if (vowel == "a") lengthen('ā') else out.append('ā')
                }
            }
        }
        return out.toString()
    }

    /** The shown spelling is not even about these: hyphens, breaks, length, and `o` for `u` after a hamza. */
    private fun fold(latin: String) = buildString(latin.length) {
        for (char in latin) when (char) {
            '-', '\'' -> Unit
            'ā' -> append('a')
            'ī' -> append('i')
            'ū', 'o' -> append('u')
            else -> append(char)
        }
    }

    private const val FATHA = '\u064e'
    private const val KASRA = '\u0650'
    private const val SHADDA = '\u0651'
    /** The Uthmani print's circle over a letter that is written and not said. */
    private const val SILENT = '\u0652'
    private const val SUKUN = '\u06e1'
    private const val HAMZA_ABOVE = '\u0654'
    private const val HAMZA_BELOW = '\u0655'
    private const val DAGGER = '\u0670'
    private const val SMALL_MEEM = '\u06e2'
    private const val LOW_MEEM = '\u06ed'
    private const val SMALL_YA = '\u06e7'

    private val VOWELS = mapOf(
        FATHA to "a", '\u064f' to "u", KASRA to "i",
        '\u064b' to "an", '\u064c' to "un", '\u064d' to "in",
        '\u0657' to "an", '\u065e' to "un", '\u0656' to "in",
    )
    private val MARKS = VOWELS.keys +
        setOf(SHADDA, SILENT, SUKUN, HAMZA_ABOVE, HAMZA_BELOW, DAGGER, SMALL_MEEM, LOW_MEEM, '\u06ea', '\u06ec', '\u06e8')
    /** Pause signs, madd and the small letters of a drawn-out hāʾ, which the spelling leaves out. */
    private val UNSOUNDED = ('\u06d6'..'\u06dc').toSet() +
        setOf('\u06de', '\u06e9', '\u00a0', '\u0640', '\u0653', '\u06df', '\u06e0', '\u06e4', '\u06e5', '\u06e6')
    private const val HAMZAS = "أإآءئؤ"
    private const val RELATIVE = "ذتآء"
    private val SOUNDS = mapOf(
        'ب' to "b", 'ت' to "t", 'ة' to "t", 'ث' to "th", 'ج' to "j", 'ح' to "ḥ", 'خ' to "kh", 'د' to "d",
        'ذ' to "dh", 'ر' to "r", 'ز' to "z", 'س' to "s", 'ش' to "sh", 'ص' to "ṣ", 'ض' to "ḍ", 'ط' to "ṭ",
        'ظ' to "ẓ", 'ع' to "ʿ", 'غ' to "gh", 'ف' to "f", 'ق' to "q", 'ك' to "k", 'ل' to "l", 'م' to "m",
        'ن' to "n", 'ه' to "h", 'و' to "w", 'ي' to "y", 'ى' to "y",
    )

    /** ad-Duri eases the second of two hamzas; each is still said, so each is spelt. */
    private val SECOND_HAMZA = listOf("أَٰ۟" to "أَءِ", "أَٰى۪" to "أَئِ", "أَى۪" to "أَئِ", "ءَٰا۬" to "ءَأَ", "ءَاٰ۬" to "ءَءَا")

    private const val VOWEL_MARKS = "\u064b-\u0650\u0656\u0657\u065e"
    private const val PREFIX = "^((?:[وفبكلت]\u0651?[\u064e\u0650]){0,3})"
    private val LEADING_PRINT = Regex("$PREFIX([ٱأإ])([\u064b-\u0650]?)")
    private val LEADING_ALIF = Regex("${PREFIX}ا([\u064e-\u0650]?)([\u06ec\u06ea\u06df]?)([\u064e-\u0650]?)")
    private val SEATLESS_HAMZA = Regex("ـ([\u064b-\u0652\u0670]*)[\u0654\u0655]")
    private val EASED = Regex("\u06df|[اىءوي]\u0651?[\u06ec\u06ea]|\u0670\u06ec")
    /** A vowel said in passing: a dot under or over a letter that carries no other. */
    private val STOLEN_KASRA = Regex("[ء-غف-ي]\u0651?\u06ea(?![$VOWEL_MARKS\u0670اىي])")
    /** Imālah (the same dot before an alif) and taqlīl, spelt as the fatḥah they lean from. */
    private val LEANT = Regex("[ء-غف-ي]\u0651?[\u06ea\u06ec\u06ed](?![$VOWEL_MARKS])")
    private val MERGED = Regex("[ثذدت](?=[ء-ي][$VOWEL_MARKS]?\u0651)")
}
