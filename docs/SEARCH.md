# Quran search

Home search is one offline ranker shared by Android and web. It searches chapter
names and `surah:ayah` references, then ranks Quran results using five grounded
signals rather than a general-purpose language model:

1. **Literal text** — whole word or phrase in the English source belonging to
   the selected layout. Scroll searches the timed word-gloss prose; Mushaf
   searches its flowing English translation. For English queries the other
   English source never contributes a hidden result. A query in Arabic
   searches the Arabic text itself (see "Arabic queries" below) and is shown
   its Arabic ayah. An exact field match leads an
   embedded phrase, reordered multi-word coverage, and a plain substring.
   Unquoted English contractions also match their expansions in either direction:
   `doesn't love` finds `does not love`, including `(does) not love`. Straight
   and curly apostrophes are equivalent. Negative forms, pronoun auxiliaries,
   combined forms such as `wouldn't've`, and irregular forms such as `won't`,
   `can't`/`cannot`, and `let's` share the same ranking and highlight rules.
   Ambiguous `'s` and `'d` on pronouns accept `is`/`has` and `had`/`would`;
   noun possessives such as `Allah's` are not auxiliary contractions.
   Final-word prefixes work through these equivalents too: `doesn't lov`
   finds and highlights `(does) not love`. Complete contractions keep their
   expanded words whole, so `doesn't` never matches `does nothing`.
   Surrounding single quotation marks do not become part of a contraction;
   enclosing the user's query in double quotes still disables expansion.
2. **Thesaurus vocabulary** — when fewer than three grounded results exist, a
   compact Open English WordNet graph supplements them with related words that
   actually occur in this Quran. Synonyms lead precise derivational, similar,
   and narrower terms; ambiguous target words and broad hypernyms are withheld.
   Thus `calm` reaches `peace`, `tranquility`, and `stillness`, not the
   edit-distance neighbor `call` or the unrelated locative sense of `settled`.
3. **QAC roots** — once a literal word matches, other Quran words sharing its
   Quranic Arabic Corpus root enter below the literal result. Semantic matches
   do not seed more roots, avoiding broad chains such as `calm → peace → سلم`.
   This supplies morphology-aware Arabic retrieval without stemming sacred
   text in the app.
4. **Concept vocabulary** — QSAC tag names, primary terms, secondary terms,
   categories, and domains resolve an English concept to its annotated ayahs.
   Direct tag/primary vocabulary leads secondary vocabulary; category and
   domain matches are broader and score lower. Rarer concepts receive a small
   specificity bonus, and ayahs supported by several matching concepts receive
   a bounded corroboration bonus. Visible evidence of the query—or its
   spelling correction—in the ayah translation or word glosses receives a
   small grounding boost, so it leads broader ayahs that only share the tag.
   Multi-word phrases use the same pass: for example, `saving money`, `personal
   finance`, and `budgeting` resolve to `Wealth Management`. Focused aliases
   supplement gaps in the pinned ontology without an extra Quran scan.
5. **Spelling fallback** — a single insertion, deletion, substitution, or
   adjacent transposition, only for queries of four or more characters and
   only when literal, concept, and thesaurus stages all return nothing.

Results are deduplicated per ayah, sorted by descending score, and retain Quranic
order as the tie-break. Changing the reader layout immediately reruns an active
query against its new visible-source policy. The UI then groups that ranked
stream by surah. Literal word hits preserve their word position for the reader flash. Full-ayah phrase
and concept hits resolve to a grounded word gloss when the visible evidence has
one; translation-only auxiliaries such as `could` use the nearest grounded verb.
Word-position alignment deliberately does not reuse broad search substring
ranking: it matches whole gloss tokens and simple inflections, so an adjacent
preposition can never hide inside an unrelated gloss (for example, `in` inside
`indeed`). The nearby-word fallback is additionally restricted to modal verbs.
Translator additions with no Quran-word gloss, such as `[in Hellfire]` in
19:45, are searchable only in Mushaf English results; they never leak into
Scroll gloss results. Because an Arabic-only Mushaf has no honest word target
for translator-supplied text, opening one breathes the complete ayah; it never
pretends that an unrelated Arabic word supplied the addition.
Result snippets color every visible term that helped the result rank: the typed
text, thesaurus terms such as `peace` and `tranquility`, query-related word
glosses, and non-filler words from the matched concept's label and vocabulary.
That vocabulary also grounds navigation, so `hell` can resolve a Hellfire
concept's visible `Fire` gloss and make that same word breathe in the reader. Derived
and concept terms require whole-word or inflection matches: `fire` never colors
or targets the substring in `firewood`. Only the user's typed text retains
word-edge prefix matching, and a prefix colors the complete visible word.
Overlapping terms resolve to the longest precise phrase.
Typed phrases also highlight across parentheses and square brackets: `does not love`
colors `(does) not love` or `does [not] love` as one phrase, preserving the displayed
text and the quiet bracket styling. Quoted phrases retain whole-word matching.
Rooted multi-word glosses such as `The patient` remain one visible phrase and
one animation target; their articles do not spill onto unrelated occurrences
of `the`. Reordered phrases highlight their matching query words individually.
Every displayed result contains gold emphasis: when a semantic or root hit has
no precise visible word, its complete excerpt is gold as ayah-level context.
That does not invent a word target in the reader. An empty source excerpt uses
the match explanation instead. The gloss fallback coalesces adjacent copies of a
shared multi-word gloss, matching the reader's English prose instead of showing
the source phrase once per Arabic word.

Clearing a search keeps the field focused and the keyboard available for the
next query. Back/Escape remains the explicit focus-dismiss action.

The quiet reference line explains each result as `Text match`,
`Related · tranquility`, `Concept · Divine Mercy`, `Same Arabic root`, or
`Spelling match`. The section heading reports the number of relevant ayahs, and
the empty state says when no relevant ayah was found. Both apps begin searching
after a 120 ms pause and begin warming search data when the field gains focus.
Changing the query or selected source hides the previous result generation
immediately, so an old ayah can never open under new query text.
Android warms a compact concept-candidate asset, then materializes only the
literal or relevant semantic ayahs and paints those results while the complete
concept, thesaurus, and root rank is still loading; `refining…` makes that
progressive result explicit. The complete rank replaces it without changing
the query. This keeps literal, spelling, and multi-word concept results below
one second without moving a full-Quran scan back into app startup. Multi-word
literal phrases still choose a candidate token when every word is short, so
queries such as `if he` do not fall through to the cold complete scan. The web paints
its loading cue, builds a cold index on the next task, and yields between scan
chunks. Android checks cancellation throughout both ranking stages, so typing
never waits on an obsolete rank. Within each scan, repeated Quran word glosses
share one relevance calculation for that query while retaining every matching
ayah and word position; thesaurus expansions use the same optimization.

When spelling fallback wins through either Quran text or concept vocabulary,
its actual corrected term is carried with the hit rather than inferred by the
UI. A quiet, regular-weight line above the Quran count says
`Searching instead for corrupt`; correctly spelled searches and quoted, root,
or thesaurus results never show an autocorrection notice.

Opening a positioned hit waits until the reader sheet and its target have both
settled, then breathes the same soft orange fill across every grounded word in
the ayah. For example, a Hell concept result whose visible evidence is
`punishment` and `Fire` carries both word positions into the reader rather than
discarding all but the first. Every highlighted word fades in as one complete
orange shape, briefly crests, fades fully out, then repeats three times. While
it runs, all non-target chapter text eases down to 40% strength and fades back
to full when the breathing locator ends;
Arabic uses a paper cover rather than glyph alpha, so marks stay clean and
every orange target remains full-strength. The
scrolling layout waits for its
verse geometry; Mushaf waits for the requested
leaf to be visible and never depends on the unmounted scrolling list. The
Mushaf gives every visible non-target ayah the same shaped paper cover during
that interval; it does not dim Arabic by changing glyph opacity. The orange
overlay uses a tight glyph-shaped ink spread, making the filled moment
conspicuous without changing font weight or letter placement. Android gloss
overlays paint the base text's existing layout, so centering, line breaks,
and bidirectional phrases stay identical. If
English prose coalesced a gloss shared by several Arabic words, its hidden slot
redirects to the visible phrase; Arabic layouts still breathe over the exact matched
Arabic word. Ayah-level phrase and concept hits are resolved back to the word
gloss behind the visible gold term before navigation, so a preview highlight
such as `hearts` is also the word that breathes in the reader.

## Arabic queries

A query holding Arabic letters runs four tiers over the Arabic text,
whatever English surface the reader shows:

1. **Literal Arabic** — typed Arabic is stripped of tashkeel and matched
   against each word's stripped form. The typed word must begin the word,
   either bare or after stripping a known proclitic: conjunction (و ف),
   preposition (ب ك ل) and article (ال), stacked in that order, with ل + ال
   written لل. `الرحيم` and `رحيم` both find `ٱلرَّحِيمِ`, but `رب` never finds
   `ضرب` or `اقترب`. Typed words under three letters skip proclitic stripping,
   since `له` would otherwise match every `الله`. Ranking is exact word
   (3,200), proclitic + whole word (3,000), word prefix (2,800), proclitic +
   prefix (2,700). Every literal form ranks above the semantic tiers, whose
   concept scores top out near 2,500. Ayah-level phrase matching keeps word
   boundaries, so `الرحمن الرحيم` finds 1:1 mid-ayah.
2. **Gloss bridge to concepts and related terms** — every literally matched
   word carries its English gloss into the English tiers. The content words
   of the gloss (and a multi-word content phrase) are scored against QSAC
   concept vocabulary, with the most-carried seeds first and at most twelve.
   When fewer than three results exist, the seeds' WordNet related terms are
   scanned the same way an English query scans them. Pronouns, auxiliaries
   and gloss connectives (`his`, `who`, `not`, `said`, `most`, …) never seed.
   `رحمة` thus reaches `Concept · Divine Mercy` ayahs that never contain the
   word. A phrase that no single word matches seeds from each of its
   content words in turn. Particles (`في`, `من`, `الذي`, …) and words under
   three letters never seed, so `في سبيل الله` seeds from `سبيل` and `الله`
   only. Before the QF word gloss has synced, the bundled verse translations
   of the matched ayahs bridge instead. Only words that appear in at least two
   of those verses and half of them, and in at most 200 ayahs across the
   Quran, may seed, so a single verse's other subjects never seed concepts.
3. **QAC roots** — literal Arabic matches seed their root exactly as
   English gloss matches do (`Same Arabic root`).
4. **Spelling fallback** — the same one-edit tier, over stripped Arabic.

Quoted Arabic stays literal: it matches the whole word, bare or behind a
proclitic (`"رحيم"` finds `ٱلرَّحِيمِ`), never a longer word (`"رحم"` does not
find `رحمة`), and runs no semantic, root or spelling tier. Arabic snippets show
the Arabic ayah with the matched surface words gold. A semantic ayah grounds
on the words whose gloss carries the concept or related terms. When no gloss
word does (for example before gloss sync), its excerpt goes gold as a whole
and the whole ayah breathes in the reader.

Android has no cold quick path for Arabic: the quick literal-first pass
queries only the English SQL columns, so an Arabic query waits for the full
index (see PERFORMANCE.md §7b).

## In-chapter search

Starting recitation dismisses an open chapter search. The keyboard loses focus
immediately, and the search field fades with the reader header over 520 ms.
The query and match position clear after that fade, so pausing returns the
ordinary chapter header. The same reciting-session gate holds the header
receded across verse joins and repeat restarts on Android and web.

## Exact quotes

A pair of straight or typographic double quotes around the complete query
disables spelling, thesaurus expansion, roots, concepts, token reordering, and
substring matching. Literal matching still observes the active reader sources.
Contraction expansion is disabled too: `"doesn't"` stays literal, while
unquoted `doesn't` also finds `does not`.
It keeps only a literal whole word or contiguous phrase, ignoring case and
punctuation boundaries:

```text
mercy                 literal, concept, root, thesaurus, then spelling ranking
"mercy"               literal word/phrase only
"day of judgment"     that contiguous phrase only
```

Quoted `"2:255"` is text search; unquoted `2:255` remains the direct ayah jump.

## Concept asset

`data/search_concepts.json` is a deterministic 560 KB adaptation of
[QSAC — Quran Semantic Annotation Corpus 1.0](https://github.com/dev-ahmadbilal/quran-semantic-annotation-corpus),
plus [Open English WordNet 2025](https://en-word.net/), both licensed CC BY 4.0.
It contains 338 ontology concepts, 16,309 assignments covering all 6,236 ayahs,
and 10,426 focused thesaurus entries linked only to vocabulary present in the
packaged Quran. It deliberately omits QSAC's copies of Arabic text and English
translation and WordNet definitions/examples; the app continues to render its
canonical `quran.db` rows.

The source revision and hashes are pinned. To deliberately update it:

```bash
python3 tools/build_search_concepts.py
```

The generator rejects unknown tags, duplicate ayahs, either source's hash
drift, or any ayah-key mismatch with `quran.db`. Android packages the JSON plus
a generated 179 KB concept-only candidate view; the candidate view starts
decoding on focus and the complete vocabulary loads only after first results.
The web build copies the canonical complete file and fetches/caches it on first
search. Attribution is retained in
`data/search_concepts.LICENSE.md`.

## Tests

Pure Android and web tests lock quote parsing, phrase ranking, semantic-before-
spelling tiers, root expansion, concept retrieval, parity, and the Arabic
tiers (literal clitic matching, gloss and verse-translation bridges, related
terms, quoted-literal Arabic, and surface-word snippet gold).
`SearchConceptRepositoryTest` also checks the committed asset's concept,
assignment, and complete-ayah counts plus a known vocabulary/ayah witness.
