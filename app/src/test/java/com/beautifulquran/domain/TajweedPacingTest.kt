package com.beautifulquran.domain

import com.beautifulquran.domain.TajweedPacing.Hold
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Spec for [TajweedPacing]'s gate / cruise / hold model.
 *
 * The gate is the headline behaviour: a word with nothing dramatic in it
 * returns null and takes the plain sweep untouched, so these tests are as much
 * about what is *not* paced as what is.
 *
 * The golden words are the exact Hafs Uthmani orthography shipped in quran.db.
 * **Keep the literals byte-identical** — NFC normalization fuses `ا + ٓ` into a
 * precomposed U+0622 and silently rewrites the weights. (The parser unfuses
 * U+0622 defensively, but the DB itself is always decomposed.)
 */
class TajweedPacingTest {

    /** ad-Duri's print has no ٱ: its wasl is an alef whose first mark is the vowel. */
    @Test
    fun `an ad-Duri word paces as the same word does in Hafs`() {
        for ((duri, hafs) in listOf(
            "ا\u064E\u06ECلضَّآلِّينَ" to dallin,
            "ا\u0650\u06ECلسَّمَآءِ" to "ٱلسَّمَآءِ",
            "جَآ\u06EAءَ" to "جَآءَ",
        )) {
            val a = curveOf(duri)
            val b = curveOf(hafs)
            for (i in 0..20) assertEquals("$duri at $i", b.at(i / 20f), a.at(i / 20f), 0.03f)
        }
    }

    @Test
    fun `an eased ad-Duri hamza is spoken, not a silent wasl`() {
        // Its dot comes before the vowel; the wasl's comes after it.
        val eased = TajweedPacing.voicedLetters("ا\u06EC\u064Eلضَّآلِّينَ")
        assertTrue(eased > TajweedPacing.voicedLetters(dallin))
    }

    // 1:7 — hamzat wasl + assimilated lam are silent, then a madd lazim.
    private val dallin = "ٱلضَّآلِّينَ"

    // 1:7 — dagger alef on the ra is a 2-count madd: nothing dramatic.
    private val sirat = "صِرَٰطَ"

    // 1:7 — marked sukūn noon is iẓhār, so no hold anywhere.
    private val anamta = "أَنۡعَمۡتَ"

    // 2:11 — madd munfasil on the waw, then the silent plural alif.
    private val qalu = "قَالُوٓاْ"

    // Mushaddad noon: the 2-count nasal hum, off unless ghunnah is enabled.
    private val nas = "ٱلنَّاسِ"

    // Two letters: too short to pace at all.
    private val qul = "قُلۡ"

    private fun curveOf(
        word: String,
        spoken: Float = 1f,
        hold: Hold = Hold(),
        prevArabic: String? = null,
    ) = requireNotNull(TajweedPacing.curve(word, spoken, hold, prevArabic))

    @Test
    fun `words with nothing dramatic take the plain sweep`() {
        assertNull(TajweedPacing.curve(sirat))
        assertNull(TajweedPacing.curve(anamta))
        assertNull(TajweedPacing.curve(qul))
        assertNull(TajweedPacing.curve(""))
        assertNull(TajweedPacing.curve("hello"))
    }

    @Test
    fun `a madd lazim sustains the wash`() {
        val curve = curveOf(dallin)
        assertEquals(5, curve.letterCount)
        // The madd owns 20% of the word (cruiseCap 1.25) and barely moves
        // through it, while an equal slice of cruising covers a real distance.
        val held = curve.at(0.60f) - curve.at(0.42f)
        val cruising = curve.at(0.30f) - curve.at(0.12f)
        assertTrue("the wash should all but stop on the madd, moved $held", held < 0.03f)
        assertTrue("cruising should keep moving, moved $cruising", cruising > 0.15f)
        assertTrue("the hold must read as a hold", cruising > held * 5f)
    }

    @Test
    fun `allies holds its alif inside the soft wash rather than beyond the word`() {
        val letters = curveOf("أَوۡلِيَآءَ") // 4:144, alif is slot 5 of 6.
        for (feather in listOf(0f, 0.4f, 1.1092f, 2f)) {
            val wash = letters.forWash(feather)
            for (t in listOf(0.65f, 0.75f)) {
                val centre = wash.at(t) * (1f + feather) - feather / 2f
                assertEquals(letters.at(t), centre, 1e-6f)
                assertTrue("the faded edge must hold on the alif", centre in (4f / 6f)..(5f / 6f))
            }
            assertEquals(0f, wash.at(0f), 0f)
            assertEquals(1f, wash.at(1f), 0f)
        }
        val settling = curveOf("أَوۡلِيَآءَ", spoken = 0.8f).forWash(1.1092f)
        assertEquals(1f, settling.at(0.8f), 0f)
        assertEquals(1f, settling.at(0.9f), 0f)
    }

    @Test
    fun `a wash cut short by a rewind keeps its letters on the voice`() {
        // Spoken for 60% of the hold, then silent; the rewind cuts the window at 70%.
        val whole = curveOf("أَوۡلِيَآءَ", spoken = 0.6f).forWash(1.1092f)
        val cut = whole.cutTo(0.7f)
        for (t in listOf(0.1f, 0.3f, 0.45f, 0.55f, 0.65f)) {
            assertEquals(whole.at(t), cut.at(t / 0.7f), 1e-4f)
            assertEquals(whole.atLetters(t), cut.atLetters(t / 0.7f), 1e-4f)
        }
        // Cut into the letters themselves, it still ends full, in its own shape.
        val early = whole.cutTo(0.4f)
        assertEquals(1f, early.at(1f), 0f)
        assertEquals(whole.at(0.3f), early.at(0.5f), 1e-4f)
        // Nothing to cut.
        assertTrue(whole.cutTo(1f) === whole)
    }

    // Reader's shipped tuning (InkEngine.Tuning): the opening snap lives here.
    private val shipped = Hold(cruiseCap = 1.4185f, waqfShare = .5932f, creep = .3f)
    private val shippedFeather = 1.1092f

    @Test
    fun `a connected opening fades in over the word instead of snapping half inked`() {
        // 3:7 Alafasy: زَيۡغٞ's tanwīn hides into ف, so فَيَتَّبِعُونَ holds its
        // opening letter. The word lasts 1.92 s; centring the hold used to
        // throw the edge ~30 % across it in ~100 ms and then park.
        val letters = curveOf("فَيَتَّبِعُونَ", hold = shipped, prevArabic = "زَيۡغٞ")
        val wash = letters.forWash(shippedFeather)
        val wordMs = 1920f
        val first100 = wash.at(100f / wordMs)
        assertTrue("the opening must not snap: ${first100} in the first 100 ms", first100 <= 100f / wordMs * 1.1f)
        // About an unpaced word's plain linear rate while ramping (was ~3x).
        for (step in 1..30) {
            val t = step / 100f
            assertTrue("ramp outran the plain sweep at $t", wash.at(t) <= t * 1.1f)
        }
        // From 30 % on, the hold, the cruise and the settle are untouched.
        val unramped = { t: Float ->
            val x = letters.at(t)
            if (x <= 0f || x >= 1f) x else (x + shippedFeather / 2f) / (1f + shippedFeather)
        }
        // (The lambda is affine only between interior points: stop before the last glide.)
        for (step in 30..85) {
            val t = step / 100f
            assertEquals(unramped(t), wash.at(t), 1e-5f)
        }
        // Paper ink reads the letter curve, which never had the lead-in.
        assertEquals(letters.at(.05f), wash.atLetters(.05f), 0f)
    }

    @Test
    fun `every paced wash opens gently and stays monotone`() {
        val cases = listOf(
            curveOf(dallin, hold = shipped),
            curveOf("ٱلۡمُسۡرِفِينَ", hold = shipped.copy(isAyahFinal = true)),
            curveOf("فَيَتَّبِعُونَ", hold = shipped, prevArabic = "زَيۡغٞ"),
            curveOf("أَوۡلِيَآءَ", hold = shipped),
            curveOf("هَـٰٓؤُلَآءِ", hold = shipped),
        )
        for (letters in cases) for (feather in listOf(0f, .4f, shippedFeather, 1.6f)) {
            val wash = letters.forWash(feather)
            var last = 0f
            for (step in 0..1000) {
                val t = step / 1000f
                val p = wash.at(t)
                assertTrue("not monotone at $t", p >= last - 1e-6f)
                last = p
            }
            // Whatever the ramp's slope, it rejoins the curve by 30 % of the word.
            val slope = wash.at(.02f) / .02f
            assertTrue("opening slope $slope is a snap", slope <= maxOf(1f, wash.at(.3f) / .3f) + 1e-3f)
            assertEquals(0f, wash.at(0f), 0f)
            assertEquals(1f, wash.at(1f), 0f)
        }
    }

    @Test
    fun `voiced letters skip what is written but not said`() {
        assertEquals(2, TajweedPacing.voicedLetters("إِذۡ"))
        assertEquals(2, TajweedPacing.voicedLetters("لَا"))
        assertEquals(3, TajweedPacing.voicedLetters("بَعۡدَ"))
        // ٱل before a sun letter: hamzat wasl and the assimilated lām are silent.
        assertEquals(5, TajweedPacing.voicedLetters(dallin))
        // The plural-waw alif carries the silent U+0652.
        assertEquals(4, TajweedPacing.voicedLetters(qalu)) // ق ا ل و; the final alif is silent
        assertEquals(0, TajweedPacing.voicedLetters(""))
    }

    @Test
    fun `liquid ink holds the closing nun in its own letter slot`() {
        val letters = curveOf("ٱلۡمُسۡرِفِينَ", hold = Hold(isAyahFinal = true,
            waqfShare = .5932f, waqfLengthScale = 1f, creep = .3f))
        for (feather in listOf(.4f, 1.1092f, 2f)) {
            val wash = letters.forWash(feather)
            for (step in 0..100) {
                val time = step / 100f
                assertEquals(letters.at(time), wash.atLetters(time), 0f)
            }
            assertTrue("the closing nun must be filling during its hold", wash.atLetters(.85f) >= 7f / 8f)
            assertTrue("the wide wash has a different coordinate", wash.at(.85f) < 7f / 8f)
            assertEquals(1f, wash.atLetters(1f), 0f)
        }
    }

    @Test
    fun `turning off the madd rule takes the gate with it`() {
        assertNull(TajweedPacing.curve(dallin, 1f, Hold(madd = false)))
    }

    @Test
    fun `ghunnah holds only when it is asked for`() {
        assertNull(TajweedPacing.curve(nas))
        assertNotNull(TajweedPacing.curve(nas, 1f, Hold(ghunnah = true)))
    }

    @Test
    fun `no segment outruns the cruise cap`() {
        for (cap in listOf(1.1f, 1.25f, 1.6f)) {
            val curve = curveOf(dallin, hold = Hold(cruiseCap = cap))
            val dt = 0.001f
            var fastest = 0f
            var t = 0f
            while (t < 1f - dt) {
                fastest = maxOf(fastest, (curve.at(t + dt) - curve.at(t)) / dt)
                t += dt
            }
            assertTrue("cap $cap exceeded by $fastest", fastest <= cap + 0.01f)
        }
    }

    @Test
    fun `a cruise cap of one refuses to hurry ordinary letters`() {
        // No slack exists inside a word, so buying a mid-word hold is exactly
        // the same act as speeding its neighbours up. Forbid one, forbid both.
        assertNull(TajweedPacing.curve(dallin, 1f, Hold(cruiseCap = 1f)))
        // The waqf is the one hold that is not borrowed from the neighbours.
        assertNotNull(
            TajweedPacing.curve(sirat, 1f, Hold(cruiseCap = 1f, isAyahFinal = true)),
        )
    }

    @Test
    fun `the verse-closing word sustains its final letter`() {
        // Full share (length scale off): hold lands in the last letter's slot.
        val short = curveOf(
            sirat,
            hold = Hold(isAyahFinal = true, waqfLengthScale = 0f),
        )
        assertEquals(1f, short.at(1f), 0f)
        assertTrue("hold sits in the final slot", short.at(0.5f) > 2f / 3f)
        // Long closer, waqf-only, full share — hard park late in the sweep.
        val long = curveOf(
            dallin,
            hold = Hold(madd = false, isAyahFinal = true, waqfLengthScale = 0f),
        )
        val late = long.at(0.9f) - long.at(0.5f)
        assertTrue("long waqf should park the wash, moved $late", late < 0.08f)
    }

    @Test
    fun `madd aarid waqf parks on the vowel the stop lengthens`() {
        // ٱلرَّحِيمِ stopped on: the reciter sustains the ي of "raḥīīīm" and
        // then closes the م. Opt-in — the default still parks on the closer.
        val rahim = BasmalahWash.WORDS.last()
        val closer = curveOf(rahim, hold = Hold(isAyahFinal = true, waqfLengthScale = 0f))
        val madd = curveOf(
            rahim,
            hold = Hold(isAyahFinal = true, waqfLengthScale = 0f, maddAaridWaqf = true),
        )
        // Both settle, but the madd variant parks earlier in the word — one
        // glyph back — and still crosses the closing letter afterwards.
        assertEquals(1f, closer.at(1f), 0f)
        assertEquals(1f, madd.at(1f), 0f)
        assertTrue(
            "madd ʿāriḍ should park behind the closer (${madd.at(0.5f)} vs ${closer.at(0.5f)})",
            madd.at(0.5f) < closer.at(0.5f),
        )
        val parked = madd.at(0.75f) - madd.at(0.35f)
        assertTrue("the park must be a park, moved $parked", parked < 0.08f)
        assertTrue("and the closer is still crossed", madd.at(1f) - madd.at(0.9f) > 0f)
        // Nothing to move the hold onto: a word closing on its own madd letter
        // paces identically either way.
        val opensOnMadd = "ٱلۡهُدَىٰ"
        assertEquals(
            curveOf(opensOnMadd, hold = Hold(isAyahFinal = true)).at(0.5f),
            curveOf(opensOnMadd, hold = Hold(isAyahFinal = true, maddAaridWaqf = true)).at(0.5f),
            1e-6f,
        )
    }

    @Test
    fun `the waqf share is what pays for the hold`() {
        // A bigger share buys a longer stillness — the run-up is quicker and
        // the wash then sits on the closing letter for more of the word.
        fun stillness(share: Float): Int {
            val curve = curveOf(sirat, hold = Hold(isAyahFinal = true, waqfShare = share))
            val dt = 0.005f
            return (0 until 190).count { i ->
                val t = i * dt
                (curve.at(t + dt) - curve.at(t)) / dt < 0.2f
            }
        }
        assertTrue(stillness(0.7f) > stillness(0.2f))
    }

    @Test
    fun `wasl idgham holds the next word's opening letter`() {
        // 2:8 مَن يَقُولُ — nūn sākinah + yāʾ (يرملون): sustain the yāʾ.
        val yaqulu = "يَقُولُ"
        val man = "مَن"
        assertNull(
            "without a predecessor the opening yāʾ is not dramatic",
            TajweedPacing.curve(yaqulu),
        )
        val curve = curveOf(yaqulu, hold = Hold(madd = false), prevArabic = man)
        // Mid-hold plateau barely moves; an equal late cruise covers real ground.
        val held = curve.at(0.30f) - curve.at(0.12f)
        val cruising = curve.at(0.85f) - curve.at(0.55f)
        assertTrue("wasl should park on the opening letter, moved $held", held < 0.05f)
        assertTrue("the rest of the word should still cruise, moved $cruising", cruising > 0.15f)
        assertTrue("hold sits in the first slot", curve.at(0.4f) < 0.45f)
        assertTrue("hold must read as a hold", cruising > held * 5f)
    }

    @Test
    fun `wasl connect needs nūn or tanween into a noon-rule letter`() {
        val yaqulu = "يَقُولُ"
        // Previous word ends in a plain letter — no connect.
        assertNull(TajweedPacing.curve(yaqulu, 1f, Hold(madd = false), prevArabic = "قَالَ"))
        // Iẓhār (throat) letter — no connect hold.
        assertNull(TajweedPacing.curve("عَلِيمٌ", 1f, Hold(madd = false), prevArabic = "مِن"))
        // Toggle off.
        assertNull(
            TajweedPacing.curve(yaqulu, 1f, Hold(madd = false, connect = false), prevArabic = "مَن"),
        )
    }

    @Test
    fun `wasl idgham into waw holds the waw`() {
        // 2:19 ظُلُمَٰتٞ وَرَعۡدٞ — tanwīn + wāw.
        val waraad = "وَرَعۡدٞ"
        val curve = curveOf(waraad, hold = Hold(madd = false), prevArabic = "ظُلُمَٰتٞ")
        assertTrue("opening wāw holds early", curve.at(0.35f) < 0.4f)
        assertEquals(1f, curve.at(1f), 0f)
    }

    @Test
    fun `wasl connection blooms the next waw during the prior word tail`() {
        // 4:163 نُوحٖ وَٱلنَّبِيِّـۧنَ — the reported tanwīn + wāw handoff.
        val connection = requireNotNull(
            TajweedPacing.connection("نُوحٖ", "وَٱلنَّبِيِّـۧنَ"),
        )
        // Default (long-word) junction: rise over the last 18%, smoothstepped.
        assertEquals(0f, connection.at(0.82f), 0f)
        assertTrue(connection.at(0.91f) in 0.49f..0.51f)
        assertEquals(1f, connection.at(1f), 0f)
        assertEquals(1f / 7f, connection.prefixFraction, 0f)
    }

    @Test
    fun `wasl connection blooms the next meem during the prior word tail`() {
        // 4:165 رُّسُلٗا مُّبَشِّرِينَ — the reported tanwīn + mīm handoff.
        val connection = requireNotNull(
            TajweedPacing.connection("رُّسُلٗا", "مُّبَشِّرِينَ"),
        )
        assertEquals(0f, connection.at(0.82f), 0f)
        assertTrue(connection.at(0.91f) in 0.49f..0.51f)
        assertEquals(1f, connection.at(1f), 0f)
        assertEquals(1f / 6f, connection.prefixFraction, 0f)
    }

    @Test
    fun `short wasl donor starts the next-letter bloom earlier`() {
        // مِن/مَن-scale (~500 ms): claim 75% of the donor so the next opening
        // gets ~375 ms of soft carry-in (speed ceiling), not a half-word pop.
        val start = TajweedPacing.waslPrefixStart(500)
        assertEquals(0.25f, start, 1e-3f)
        assertTrue(
            "short donor bloom window should be at least ~350 ms",
            (1f - start) * 500f >= 350f,
        )
        val connection = requireNotNull(
            TajweedPacing.connection("مِن", "رَّبِّكُم"),
        )
        assertEquals(0f, connection.at(start, start), 0f)
        // smoothstep(0.5) = 0.5 at the window midpoint.
        val mid = start + 0.5f * (1f - start)
        assertEquals(0.5f, connection.at(mid, start), 1e-3f)
        assertEquals(1f, connection.at(1f, start), 0f)
        // Soft onset: a little past the start is still well below linear.
        val early = start + 0.2f * (1f - start)
        assertTrue(
            "smoothstep should lag a linear ramp at the toe",
            connection.at(early, start) < 0.2f * 0.85f,
        )
    }

    @Test
    fun `wasl prefix speed ceiling targets about 480ms when the donor allows`() {
        // 800 ms donor: 480/800 = 0.60 window → start 0.40.
        val start = TajweedPacing.waslPrefixStart(800)
        assertEquals(0.40f, start, 1e-3f)
        assertEquals(
            TajweedPacing.DEFAULT_WASL_PREFIX_MS,
            (1f - start) * 800f,
            1f,
        )
        assertEquals(
            TajweedPacing.DEFAULT_WASL_HANDOFF,
            TajweedPacing.waslPrefixCompletion(800),
            0f,
        )
    }

    @Test
    fun `very short wasl donor hands off an unfinished slower bloom`() {
        // Alafasy 2:207 مَن is 220 ms; the wash floor makes it 254 ms.
        // Its capped 75% tail cannot honestly fit a 480 ms fade, so preserve
        // the initial quarter-word pause and carry partial progress forward.
        val sweepMs = 254
        val start = TajweedPacing.waslPrefixStart(sweepMs)
        val completion = TajweedPacing.waslPrefixCompletion(sweepMs)
        val connection = requireNotNull(
            TajweedPacing.connection("مَن", "يَشۡرِي"),
        )

        assertEquals(0.25f, start, 1e-3f)
        assertEquals(0.75f * sweepMs / TajweedPacing.DEFAULT_WASL_PREFIX_MS, completion, 1e-3f)
        assertEquals(0f, connection.at(start, start, completion), 0f)
        assertTrue("handoff must remain a partial fade", connection.at(1f, start, completion) < 0.5f)
    }

    @Test
    fun `long wasl donor still leaves visible fade after handoff`() {
        // Alafasy 2:231 بِمَعۡرُوفٖۚ → وَلَا: the 2.22 s donor has ample
        // room for 480 ms, but pre-forming the whole wāw snaps across a line.
        val sweepMs = 2_220
        val start = TajweedPacing.waslPrefixStart(sweepMs)
        val completion = TajweedPacing.waslPrefixCompletion(sweepMs)
        val connection = requireNotNull(
            TajweedPacing.connection("بِمَعۡرُوفٖۚ", "وَلَا"),
        )

        assertEquals(1f - 480f / sweepMs, start, 1e-3f)
        assertEquals(TajweedPacing.DEFAULT_WASL_HANDOFF, completion, 0f)
        assertTrue(connection.at(1f, start, completion) < 0.5f)
    }

    @Test
    fun `wasl prefix start respects a lab minPrefixMs override`() {
        // Ink Lab "Wasl prefix ms" = 600 on an 800 ms donor → 0.75 window.
        assertEquals(0.25f, TajweedPacing.waslPrefixStart(800, minPrefixMs = 600f), 1e-3f)
        // Very high ceiling still clamped by MAX_WASL_PREFIX_WINDOW (0.75).
        assertEquals(0.25f, TajweedPacing.waslPrefixStart(500, minPrefixMs = 900f), 1e-3f)
    }

    @Test
    fun `long wasl donor keeps a late junction`() {
        // 5 s: 480/5000 < min window 0.18 → still 82% junction.
        assertEquals(0.82f, TajweedPacing.waslPrefixStart(5000), 1e-3f)
        // 2 s: 480/2000 = 0.24 → slightly earlier than the bare 18% tail.
        assertEquals(0.76f, TajweedPacing.waslPrefixStart(2000), 1e-3f)
    }

    @Test
    fun `wasl connection excludes plain endings and izhar`() {
        assertNull(TajweedPacing.connection("قَالَ", "وَرَعۡدٞ"))
        assertNull(TajweedPacing.connection("مِن", "عَلِيمٌ"))
        // Fatḥatan before its carrier alif is still iẓhār before ʿayn.
        assertNull(TajweedPacing.connection("رُّسُلٗا", "عَلِيمٌ"))
        // 4:143 إِلَىٰ هَـٰٓؤُلَآءِ — madd tabiʿi into iẓhār ه, not a nūn rule.
        assertNull(TajweedPacing.connection("إِلَىٰ", "هَـٰٓؤُلَآءِ"))
    }

    @Test
    fun `word-initial madd crawls far enough that the opening letter blooms`() {
        // 4:143 هَـٰٓؤُلَآءِ — madd muttasil on the first letter. The dwell
        // must carry the wash past first-slot mid (0.10, still resting alpha)
        // without freezing a visible edge.
        val curve = curveOf("هَـٰٓؤُلَآءِ")
        val midCrawl = curve.at(0.08f)
        val endCrawl = curve.at(0.20f)
        assertTrue("opening crawl should keep moving, $midCrawl → $endCrawl", endCrawl > midCrawl + 0.05f)
        assertTrue("opening crawl should reach a visible bloom, at $endCrawl", endCrawl > 0.22f)
        val later = curve.at(0.85f) - curve.at(0.55f)
        assertTrue("the rest of the word should still cruise, moved $later", later > 0.15f)
    }

    @Test
    fun `opening crawl stays monotone on a long word`() {
        // 16:22 مُّسۡتَكۡبِرُونَ — 8 letters, first-letter ghunnah. The crawl
        // finishes past the second slot; later cruise must not walk back.
        val word = "مُّسۡتَكۡبِرُونَ"
        val curve = curveOf(word, hold = Hold(ghunnah = true))
        var last = -1f
        for (i in 0..200) {
            val v = curve.at(i / 200f)
            assertTrue("monotone at $i ($last → $v)", v + 1e-6f >= last)
            last = v
        }
        assertTrue("opening crawl still reaches a visible bloom", curve.at(0.30f) > 0.22f)
    }

    @Test
    fun `wasl ikhfa holds the next word's opening letter`() {
        // 2:26 مِن قَبۡلُ — nūn + qāf (ikhfāʾ): sustain the qāf.
        val qablu = "قَبۡلُ"
        assertNull(TajweedPacing.curve(qablu, 1f, Hold(madd = false)))
        val curve = curveOf(qablu, hold = Hold(madd = false), prevArabic = "مِن")
        val held = curve.at(0.30f) - curve.at(0.12f)
        val cruising = curve.at(0.90f) - curve.at(0.55f)
        assertTrue("ikhfāʾ should park on the opening letter, moved $held", held < 0.05f)
        assertTrue("the rest should cruise, moved $cruising", cruising > 0.15f)
    }

    @Test
    fun `wasl iqlab holds the next word's opening ba`() {
        // nūn + bāʾ (iqlāb): hold the bāʾ.
        val bi = "بِسُورَةٖ"
        val curve = curveOf(bi, hold = Hold(madd = false), prevArabic = "مِن")
        assertTrue("iqlāb parks early on bāʾ", curve.at(0.35f) < 0.45f)
        assertEquals(1f, curve.at(1f), 0f)
    }

    @Test
    fun `a nun hummed into the next word is held at the end of its own`() {
        // 19:5 عَاقِرٗا فَهَبۡ, As-Sawaigh: 2160 ms, and the tanwīn hummed from 1120 of them
        // until the fāʾ. The verse's beat is about 200 ms.
        val voice = TajweedPacing.Voice(voicedMs = 2160f, beatMs = 200f)
        val curve = requireNotNull(TajweedPacing.curve("عَاقِرٗا", 1f, Hold(), voice = voice, nextArabic = "فَهَبۡ"))
        val hum = 1120f / 2160f
        assertTrue("its rāʾ is reached as the hum begins, at ${curve.at(hum)}", curve.at(hum) in 0.75f..0.85f)
        assertTrue("the hum holds, moved ${curve.at(0.85f) - curve.at(hum)}", curve.at(0.85f) - curve.at(hum) < 0.13f)
        assertEquals(1f, curve.at(1f), 0f)

        // No voice to go by: its own counts still give the hum the larger part.
        val counted = requireNotNull(TajweedPacing.curve("عَاقِرٗا", 1f, Hold(), nextArabic = "فَهَبۡ"))
        assertTrue("held, moved ${counted.at(0.85f) - counted.at(0.7f)}", counted.at(0.85f) - counted.at(0.7f) < 0.05f)
    }

    @Test
    fun `only an ikhfa or iqlab is hummed in the word before`() {
        assertTrue(TajweedPacing.hums("عَاقِرٗا", "فَهَبۡ"))
        assertTrue(TajweedPacing.hums("مِنۢ", "بَعۡدِ"))
        // Idghām merges, iẓhār is clear, and a vowelled nūn is no nūn sākinah.
        assertFalse(TajweedPacing.hums("رُّسُلٗا", "مُّبَشِّرِينَ"))
        assertFalse(TajweedPacing.hums("وَلِيّٗا", "يَرِثُنِي"))
        assertFalse(TajweedPacing.hums("مِنۡ", "ءَالِ"))
        assertFalse(TajweedPacing.hums("كَانَ", "تَقِيّٗا"))
        // At a stop the caller names no next word, and nothing is hummed.
        assertNull(TajweedPacing.curve("عَاقِرٗا", 1f, Hold()))
    }

    @Test
    fun `wasl connection leaves the donor on its ordinary sweep`() {
        val thulumat = "ظُلُمَٰتٞ"
        assertNotNull(TajweedPacing.connection(thulumat, "وَرَعۡدٞ"))
        assertNull(TajweedPacing.curve(thulumat, 1f, Hold(madd = false)))

        // 4:165 writes fatḥatan on lām before a silent carrier alif.
        val rusulan = "رُّسُلٗا"
        assertNotNull(TajweedPacing.connection(rusulan, "مُّبَشِّرِينَ"))
        assertNull(TajweedPacing.curve(rusulan, 1f, Hold(madd = false)))
    }

    @Test
    fun `waqf length scale protects short closers`() {
        // Same high slider: a short closer must keep more run-up (less stillness)
        // than a long closer that may spend the full share.
        fun stillness(word: String, share: Float, lengthScale: Float = 0.7f): Int {
            val curve = curveOf(
                word,
                hold = Hold(isAyahFinal = true, waqfShare = share, waqfLengthScale = lengthScale),
            )
            val dt = 0.005f
            return (0 until 190).count { i ->
                val t = i * dt
                (curve.at(t + dt) - curve.at(t)) / dt < 0.2f
            }
        }
        // صِرَٰطَ is short; ٱلضَّآلِّينَ is long — at share 0.8 the long word
        // is allowed a larger effective hold when length scale is on.
        assertTrue(
            stillness(dallin, 0.8f) > stillness(sirat, 0.8f),
        )
        // Turning the dial off equalizes effective share by length (long may
        // still look longer only if it also holds a mid-word madd — use waqf-only).
        val shortOff = stillness(sirat, 0.8f, lengthScale = 0f)
        val shortOn = stillness(sirat, 0.8f, lengthScale = 1f)
        assertTrue(
            "length scale 1 should cut short-closer stillness ($shortOn) vs off ($shortOff)",
            shortOn < shortOff,
        )
    }

    @Test
    fun `medium closer keeps more run-up when length scale is high`() {
        // عَظِيمًا — typical medium ayah-final; high waqfShare with full length
        // scale must not spend nearly the whole budget on the last letter.
        val azima = "عَظِيمًا"
        fun runUp(scale: Float): Float {
            val curve = curveOf(
                azima,
                hold = Hold(
                    madd = false,
                    isAyahFinal = true,
                    waqfShare = 0.8f,
                    waqfLengthScale = scale,
                ),
            )
            // Position reached halfway through the clock — more run-up ⇒ lower x
            // when more time is spent later on the hold (higher effective share
            // reaches the final slot earlier). Compare mid-hold stillness instead:
            return curve.at(0.5f)
        }
        // Stronger length scale → smaller effective share → later hold → lower
        // position at the midpoint of the sweep.
        assertTrue(
            "high length scale should leave more of the word for the run-up",
            runUp(1f) < runUp(0f),
        )
    }

    @Test
    fun `a trailing silent letter is crossed on the held letter's glide`() {
        // قَالُوٓاْ: the maddah waw is a 4-count hold and the silent plural alif
        // has no time of its own, so the waw's slot spans both.
        val curve = curveOf(qalu)
        assertEquals(4, curve.letterCount)
        assertEquals(1f, curve.at(1f), 0f)
        // The park lands inside the waw+alif slice (0.6..1.0), not before it.
        assertTrue("anchored in the final slice", curve.at(0.5f) > 0.6f)
    }

    @Test
    fun `curve rests at full ink after the spoken span`() {
        val curve = curveOf(dallin, spoken = 0.6f)
        assertEquals(1f, curve.at(0.6f), 1e-4f)
        assertEquals(1f, curve.at(0.8f), 0f)
    }

    @Test
    fun `degenerate spoken fractions are floored`() {
        // A near-zero voiced share must not compress the word into a blink.
        val curve = curveOf(dallin, spoken = 0.01f)
        assertTrue(curve.at(0.1f) < 1f)
        assertEquals(1f, curve.at(0.25f), 1e-4f)
    }

    @Test
    fun `curves are monotone and bounded with exact endpoints`() {
        val holds = listOf(
            Hold(),
            Hold(ghunnah = true),
            Hold(cruiseCap = 2f),
            Hold(creep = 0f),
            Hold(creep = 0.3f),
            Hold(isAyahFinal = true),
            Hold(isAyahFinal = true, waqfShare = 0.8f),
            Hold(isAyahFinal = true, cruiseCap = 1f),
        )
        for (word in listOf(dallin, sirat, anamta, qalu, nas, "هَـٰٓؤُلَآءِ", "مُّسۡتَكۡبِرُونَ")) {
            for (spoken in listOf(0.4f, 0.75f, 1f)) {
                for (hold in holds) {
                    val curve = TajweedPacing.curve(word, spoken, hold) ?: continue
                    var last = -1f
                    for (i in 0..200) {
                        val v = curve.at(i / 200f)
                        assertTrue("monotone at $i for $word", v >= last)
                        assertTrue("bounded at $i for $word", v in 0f..1f)
                        last = v
                    }
                    assertEquals(1f, curve.at(1f), 0f)
                    assertEquals(1f, curve.at(2f), 0f)
                }
            }
        }
    }

    // 39:60 — each reciter's timed words before the closer, then what is heard of
    // لِّلۡمُتَكَبِّرِينَ from its start: the ي begins, the ن begins, the voice ends
    // (phoneme CTC on the everyayah files).
    private class Closer(val name: String, val words: List<Long>, val yeh: Int, val noon: Int, val end: Int)
    private val zumar60 = listOf(
        "وَيَوۡمَ", "ٱلۡقِيَٰمَةِ", "تَرَى", "ٱلَّذِينَ", "كَذَبُواْ",
        "عَلَى", "ٱللَّهِ", "وُجُوهُهُم", "مُّسۡوَدَّةٌۚ", "أَلَيۡسَ",
        "فِي", "جَهَنَّمَ", "مَثۡوٗى", "لِّلۡمُتَكَبِّرِينَ",
    )
    private val mutakabbirin = "لِّلۡمُتَكَبِّرِينَ"
    private val closers = listOf(
        Closer("Alafasy", listOf(820, 1500, 380, 1110, 1020, 410, 990, 1190, 3120, 830, 440, 1820, 840), 1840, 4000, 4090),
        Closer("Al-Husary", listOf(1220, 2140, 760, 1660, 1460, 740, 1700, 2817, 2073, 3220, 930, 2050, 1164), 3200, 4960, 4976),
        Closer("AbdulBaset", listOf(930, 1630, 550, 1310, 1100, 540, 1180, 2188, 1432, 1750, 600, 1870, 902), 2240, 2640, 2640),
        Closer("Al-Minshawi", listOf(892, 1350, 490, 1080, 970, 380, 990, 1934, 1316, 1970, 520, 1610, 720), 2000, 2480, 2550),
        Closer("As-Sudais", listOf(700, 1250, 210, 940, 600, 540, 550, 1530, 1570, 680, 300, 1090, 580), 1360, 1960, 2130),
        Closer("Ar-Rifai", listOf(690, 1500, 370, 900, 980, 400, 760, 1190, 1940, 880, 400, 1400, 630), 1640, 2440, 2740),
    )
    private fun beatOf(c: Closer) = TajweedPacing.beatMs(zumar60.zip(c.words))
    private val shippedCloser = shipped.copy(ghunnah = true, isAyahFinal = true, waqfLengthScale = 1f)

    /** When the ink reaches [x] of the word, in ms from its start. */
    private fun reaches(curve: TajweedPacing.Curve, x: Float, ms: Int): Int =
        (0..ms).first { curve.at(it / ms.toFloat()) >= x }

    @Test
    fun `a closing word holds its madd for as long as the reciter does`() {
        for (c in closers) {
            val voice = TajweedPacing.Voice(c.end.toFloat(), beatOf(c))
            val curve = requireNotNull(TajweedPacing.curve(mutakabbirin, 1f, shippedCloser, zumar60.last(), voice))
            val yeh = reaches(curve, 7f / 9f, c.end)
            val noon = reaches(curve, 8.5f / 9f, c.end)
            assertTrue("${c.name} reaches the ي at $yeh, heard at ${c.yeh}", kotlin.math.abs(yeh - c.yeh) < 500)
            assertTrue("${c.name} inks the ن at $noon, heard at ${c.noon}", kotlin.math.abs(noon - c.noon) < 250)
            assertTrue("the ن is not done before the voice", curve.at(.95f) < 1f)
        }
    }

    @Test
    fun `the same word held longer is held longer in ink`() {
        val husary = closers[1]
        val beat = beatOf(husary)
        fun yehHeld(ms: Int): Int {
            val curve = requireNotNull(TajweedPacing.curve(mutakabbirin, 1f, shippedCloser, null, TajweedPacing.Voice(ms.toFloat(), beat)))
            return reaches(curve, 8f / 9f, ms) - reaches(curve, 7f / 9f, ms)
        }
        // The run-up keeps the reciter's beat, so every added moment is hold.
        assertEquals(1000f, (yehHeld(5976) - yehHeld(4976)).toFloat(), 60f)
        assertEquals(2000f, (yehHeld(6976) - yehHeld(4976)).toFloat(), 60f)
    }

    @Test
    fun `a closing fathatan is held on its alif`() {
        // 17:99 كُفُورٗا, Alafasy: the alif is heard from 920 ms to 1370 ms.
        val curve = requireNotNull(TajweedPacing.curve("كُفُورٗا", 1f, shippedCloser, null, TajweedPacing.Voice(1370f, 200f)))
        assertEquals(920f, reaches(curve, 4f / 5f, 1370).toFloat(), 150f)
    }

    @Test
    fun `a closer's own ghunnah is not taken from the letters before the hold`() {
        // 55:39 جَآنّٞ at a 250 ms beat: ج takes a beat, then the alif is held
        // until the nūn, whose two extra counts and own crossing end the word.
        for (ms in listOf(2000, 3000, 4500)) {
            val curve = requireNotNull(TajweedPacing.curve("جَآنّٞ", 1f, shippedCloser, null, TajweedPacing.Voice(ms.toFloat(), 250f)))
            assertEquals("alif at $ms", 250f, reaches(curve, 1f / 3f, ms).toFloat(), 60f)
            assertEquals("noon at $ms", ms - 700f, reaches(curve, 2f / 3f, ms).toFloat(), 150f)
        }
    }

    @Test
    fun `a verse too short to give a beat still holds its closer`() {
        assertNull(TajweedPacing.beatMs(zumar60.take(2).map { it to 1000L }))
        val curve = requireNotNull(TajweedPacing.curve(mutakabbirin, 1f, shippedCloser, null, TajweedPacing.Voice(3000f, null)))
        assertTrue("reaches the ي by its counts", reaches(curve, 7f / 9f, 3000) in 1500..2300)
    }

    @Test
    fun `a voice only paces the word that closes the verse`() {
        val voice = TajweedPacing.Voice(1200f, 200f)
        for (word in listOf(dallin, sirat, mutakabbirin)) {
            val plain = TajweedPacing.curve(word, 1f, shippedCloser.copy(isAyahFinal = false))
            val heard = TajweedPacing.curve(word, 1f, shippedCloser.copy(isAyahFinal = false), null, voice)
            for (i in 0..20) assertEquals(plain?.at(i / 20f), heard?.at(i / 20f))
        }
    }

    @Test
    fun `closers paced by voice are monotone and bounded at any length`() {
        for (word in listOf(dallin, sirat, anamta, qalu, nas, mutakabbirin, "كُفُورٗا", "أَحَدٌ", "ٱلۡهُدَىٰ", "جَآنّٞ", "مَآءٗ"))
            for (ms in listOf(200f, 900f, 2500f, 12_000f)) for (beat in listOf(null, 60f, 200f, 900f)) for (spoken in listOf(.4f, 1f)) {
                val curve = TajweedPacing.curve(word, spoken, shippedCloser, "مِنۡ", TajweedPacing.Voice(ms, beat)) ?: continue
                var last = 0f
                for (i in 0..400) {
                    val v = curve.at(i / 400f)
                    assertTrue("$word $ms $beat at $i", v >= last && v <= 1f)
                    last = v
                }
                assertEquals(1f, curve.at(spoken), 1e-4f)
            }
    }

    @Test
    fun `only letters tajweed holds are held`() {
        fun count(word: String, stops: Boolean = false, prev: String? = null) =
            TajweedPacing.holds(word, 1000f, null, stops, prev).size
        assertEquals(0, count(qul))
        assertEquals("a natural madd is not a hold", 0, count("قَالَ"))
        assertEquals(1, count("جَآءَ"))
        assertEquals("a ghunnah", 1, count("إِنَّ"))
        assertEquals("a stop lengthens it", 1, count("ٱلۡعَٰلَمِينَ", stops = true))
        assertEquals(0, count("ٱلۡعَٰلَمِينَ"))
        assertEquals("a long madd, then the stop", 2, count(dallin, stops = true))
        assertEquals("idgham with ghunnah", 1, count("يَقُولُ", prev = "مَن"))
        assertEquals("idgham without", 0, count("رَّبِّهِمۡ", prev = "مِّن"))
    }

    @Test
    fun `a hold is what the reciter's beat leaves over`() {
        fun held(ms: Float, beat: Float?) = TajweedPacing.holds("جَآءَ", ms, beat).single()
        // ja' takes its beat, then the madd, then the hamza's beat.
        val drawn = held(3000f, 200f)
        assertEquals(200f, drawn.startMs, 1f)
        assertEquals(2800f, drawn.endMs, 1f)
        // Drawn out longer, only the hold grows.
        assertEquals(drawn.startMs, held(5000f, 200f).startMs, 1f)
        // Hurried past the beat, the counts share the word and it stays inside it.
        val hurried = held(400f, 200f)
        assertTrue(hurried.startMs > 0f && hurried.endMs < 400f && hurried.startMs < hurried.endMs)
        assertTrue(TajweedPacing.holds("جَآءَ", 0f).isEmpty())
    }
}
