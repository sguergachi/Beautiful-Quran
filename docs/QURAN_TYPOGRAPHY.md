# Setting the mushaf: the rules

What a Qur'ān page is, typographically, and what we are therefore not free to
change. Each rule says where it comes from, what we do about it, and — where we
have measured the mushaf ourselves — the number that settles it.

The measurements are ours: taken with HarfBuzz and fontTools over the QCF V2
page faces and `data/quran.db`, sampling every page or every twelfth page
depending on the cost. They are reproducible with the tools in `tools/`.

---

## 1. The page is the unit, not the verse

The Madinah mushaf is 604 pages of 15 lines, and every copy breaks at the same
word. A reader who has memorised by page expects the page to end where it has
always ended. The page assignment in `data/quran.db` (`qcf_page`) is therefore
authority; `qcf_line` remains the source composition from which the larger
reader hand is reflowed within that boundary.

*Pages 1–2 are the exception: al-Fātiḥah and the opening of al-Baqarah are set
in decorated frames with fewer lines, as a centred medallion — shorter lines
at the crown and foot, the block in the middle of the page.*

**We follow the page boundary.** `MushafCatalog` builds the same 604 leaves
straight from those columns, and `tools/fetch_mushaf_lines.py` cross-checks the
words on every page against quran.com's published layout. For the reader's
larger hand, `reflowMushafPage` balances those same words over two additional
visual lines inside each leaf; it never moves a word to another page and keeps
every chapter opening as a hard boundary. Pages 1–2 are not reflowed: the
print's own line breaks *are* the circle, and stretching them into even rows
destroys it. Line geometry is cached by those reflowed words and the page
face, not by row number — the same slot is a different token list after the
face lands.

## 2. One hand for the whole book

The type size is a property of the book, not of the page. A leaf whose type
grew or shrank against its neighbour reads as a fault, however well each leaf
is set on its own.

**We follow it.** `MUSHAF_DESIGN_LINE_EM` fixes one size for all 604 pages;
nothing sizes type per page or per line. `MUSHAF_TYPE_SCALE` applies the same
17/15 enlargement to that fitted hand on every leaf. Each page's unchanged
content is then balanced over two more visual lines, so the larger type wraps
instead of being narrowed back into the original fifteen rows. The
seventeenth row uses the paper below the text. The Arabic folio now replaces
the part number in the running head, so its entire former 16 dp band and 0.20-line
foot go to the text. The height-bound hand grows with that larger well;
leading grows with it, and the dial keeps its own 8 dp of air below the text.
Both number scripts flank the centred chapter: Western at the left,
Arabic-Indic at the right, with equal end columns. A single script stays at
the left with the chapter at the right. The running head keeps its gutter.
English shares the same full-height frame and running-head folio; its hand
grows into the reclaimed well while its verses keep their own pagination.
Extra Arabic rows go to the densest chapter section that still has words to
spare; a short section cannot acquire empty rows. A section gets only the rows
its words fill (`mushafSectionRows`): the page faces' advances carry the
print's justification, so a print line holds about 1.2 display rows of words,
and a full page spends both extra rows. A page of short chapters does not.
Handed them anyway, page 604 spread al-Falaq and an-Nās over four and five
rows that justification opened into gaps an em wide. A row no section fills
is left off and the foot stays paper; the leading does not change. A section
that ends its chapter fills its rows to an ordinary page's density
(`MUSHAF_ROW_END_FILL`) and lets its last stand short, as the print does. A
section running on to the next page keeps the print's rows and takes a spare
one only while its rows stay 90% full. On a height-bound screen (a row longer
than about 17 em), an ordinary page can need fewer than seventeen rows, and
gets them rather than rows stretched apart.

## 3. Every full line is flush

A mushaf line runs margin to margin. The calligrapher fills it — this is the
whole art of the page — and a digital setting must do the same. The one line
that may stand short is a chapter's last, where the text simply runs out.

Quran.com's own reading view sets `text-align: justify; text-align-last:
justify`, i.e. flush including the final line of each element.

**We follow it.** Lines reach the measure by space and by letterform (rule 4),
and where neither alone suffices the letters are held at their bound and the
space carries the rest. A narrow glyph run does not prove a chapter has ended:
reflowed full rows on page 5 were incorrectly centred by that heuristic.
`mushafLineMayStandShort` checks the chapter's actual final ayah and word.
Only a known chapter ending or an opening medallion may use the short-line
fallback; all other rows fill both margins. The geometry cache includes that
permission so it cannot reuse a centred ending's fit for a full row.

## 4. The line is filled by the letterform, not by the space

This is the deepest difference between Arabic and Latin setting. Latin
justification stretches word spaces. Arabic justification elongates letters —
*kashīda* — because the script is built on horizontal strokes whose length is
flexible by design. Reading University's TypoArabic research names the three
historical means as letterform variation, density change, and word
configuration; word spacing is not among them. Skilled scribes adjusted
proportion and spacing invisibly *before* resorting to visible elongation.

Note the distinction the same research draws: *kashīda* is the calligraphic
elongation of a stroke; *taṭwīl* (U+0640) is a straight extension character, a
technological artifact rather than a feature of the script.

**The words are spelled as the King Fahd Complex spells them.** The Hafs face
is drawn for the Complex's own text, so a spelling it does not expect draws
wrong. quran-json seated a dagger alef on a taṭwīl in 1,117 words the Complex
leaves bare. Where the letter before it does not join (ا د ذ ر ز و ء) the stroke
hung off the next letter and read as a broken connection (فَٱدَّـٰرَ, 2:72);
elsewhere the alef fell past the end of the word (جَنَّـٰتٖ) or into the fatḥa
(وَإِيَّـٰيَ). It also wrote the imālah dot of 11:41 as U+065C, which the face
draws as a large ringed disc. `official_spelling` in `tools/build_db.py` corrects
both, and `WORD_2_72` joins the one word quran-json broke in two (فَٱدَّٰرَٰءۡتُمۡ),
whose hamza had lost its sukūn. Compared word by word with the Complex's text, what
still differs is the wide kāf of كَلَّا, which the print itself does not always use.

Digital Khatt, the Mushaf's fallback face, is encoded differently again: see
`digitalKhattSpelling`.

**We follow it as far as the medium allows.** We cannot kashida — the QCF faces
carry each word as one drawn glyph — so a line reaches the measure by narrowing
or stretching the whole letterform, bounded at 0.80 and 1.15. The word space is
chosen first and given up only within bounds (rule 5).

## 5. The word space is chosen, never left over

Measured over 5,707 word joins, the page faces leave 0.044 em of air between
words at the median, and **negative** air at a quarter of them — Arabic letters
nest. So the space between words does not come from the font. It is entirely
the renderer's, and it must be *decided*.

Deciding it by subtraction — fit the line, divide what remains — is what
produces both failures at once. Measured over 738 lines under that rule: 36.6%
of lines fell under 0.10 em, the tightest tenth went **negative** (one word's
ink inside the next), and the loosest hundredth reached 1.17 em, a river.

**Our rule.** The page is set on one word space, `MUSHAF_WORD_GAP_EM` = 0.18 em.
A line too wide closes it to 0.13 em before any letter is touched; a line too
narrow opens it to 0.30 em before any letter is stretched. Past those, the
letterform gives — and past *that*, on a line that still will not reach its
margin, the letters stop at 1.15 and the space opens to 0.45 em rather than let
the line stand short (rule 3). Result over the same lines: 52% of the page keeps
its letterforms exactly as drawn.

The QCF renderer additionally measures each join's visible white (§6). Loose
display rows now widen their letterforms at a white level of 0.65 em, down
from 0.85. A known chapter ending is justified only while its white stays
under 0.9 em (`MUSHAF_SHORT_JUSTIFY_WHITE_EM`, down from 1.25); past that it
stands short and centred, set as the rows around it are — letters at 1.15,
white levelled to 0.65 em — not at its own width with a 0.18 em box gap, which
read a size smaller and let nested pairs touch. Full rows spend the remaining
width on space after reaching the letterform stretch limit. These levels
include the paper inside the two glyph profiles, not just a box gap.
The collision floors stay at 0.24 em along a shared channel and 0.20 em at the
closest stroke, so tightening the page does not weld neighboring words.

## 6. The space is measured between ink, not between boxes

A word's advance box is not where its ink is: these faces have side bearings
that vary enormously, and one word's ink routinely overhangs its box by 0.32 em.
Spacing by advance therefore *looks* uneven even when it is arithmetically
equal — on one measured line it put visual gaps of 0.21, **−0.48**, 0.27, 0.40,
0.20 and 0.17 em, two words overlapping while their neighbours drifted apart.

**We follow it.** Lines are laid out from the ink bounds of each word, measured
from the page's own face. On device this took the variation in word gaps on a
page from sd 5.7px to sd 1.8px.

## 7. Words are never broken, and never reordered

No hyphenation. Words stay in the print's order, on the print's page. A word
is never split across a line end, and the sequence is never shuffled. If a
display row still will not fit, rule 4 applies.

What *does* move is the display row. `reflowMushafPage` regroups those same
tokens inside the leaf so the larger hand fits two extra visual lines. It never
moves a word to another page. Pages 1–2 are not regrouped: their printed
breaks *are* the medallion.

**We follow it.** A token is never cut or reordered. Page boundaries stay put.
Display rows may regroup the print's tokens inside a leaf (except pages 1–2);
those rows are then only scaled or spaced.

## 8. The verse mark belongs to the line

The circled ayah number is set *in* the line and takes its own space in the
justification, with air either side. It is not punctuation hung off the last
word: glued to the word it took the gap on one side only, and the page read
lopsided around every verse.

**We follow it.** The mark is its own cell of the line, and it is levelled with
the rest — but not on a word's terms. The clearance floors exist so that two
words never read as one; a closed gold roundel carries no letterform and cannot
weld to anything, so it is held only far enough off not to touch
(`MUSHAF_MARK_MIN_WHITE_EM`). And the levelling reads the paper a join carries
down the rows its two sides share, of which a mark — a short glyph sitting on
the baseline — shares about half what a word does, missing the open band above
and below it that the eye plainly sees. Measured over forty pages, both faults
together set the mark's ink 0.373 em from its neighbours where two words stood
0.132 em apart: the roundel stood further from its own verse than the words of
that verse stood from each other. `MUSHAF_MARK_WHITE_K` levels it at 0.85 of the
line's white, which sets it the same distance as a word.

A share alone is a straight line, and on a sparse line — one verse ending and the
next beginning on the same measure, four or five words to fill it — a straight
line still opens the mark too far: every join on such a line is set wide, and
because the roundel is short and round the white above and below it joins the
white beside it and reads as a hole in the verse. Past
`MUSHAF_MARK_WHITE_KNEE_EM` (0.42 em) the mark keeps only
`MUSHAF_MARK_WHITE_SLOPE` (0.45) of each further em, so it still opens as its
line opens — an absolute cap was tried first and read worse, the mark pinned at
0.1 em beside words set half an em apart — but it is never the widest join on
its own line. Below the knee nothing moves: over a hundred pages the median mark
join is unchanged and only the top of the distribution comes in, 0.277 em at the
95th percentile to 0.222.

## 9. Leading is set by the ink, not by the nominal size

These faces mark up to 1.368 em above the baseline and 0.747 em below: a line
of this book stands 2.12 em tall whatever leading is claimed for it. Measured
over 817 adjacent line pairs, 8% need more room than the printed page's own
1.85 em leading gives — the print can afford that leading only because the
calligrapher composed each page so that a descender never falls above an
ascender. A renderer cannot rearrange a line and must therefore leave room.

**We follow it.** `MUSHAF_LINE_INK_EM` = 2.20 caps the type against the paper
each line is given, including the reader's own text-size nudge.

## 10. Headers and the basmalah are centred; nothing else is

The chapter's ʿunwān and the basmalah beneath it are display lines, set in the
middle of the measure. Quran.com's page data marks them as distinct line types
for exactly this reason (`surah_name`, `basmallah`, `ayah`).

**We follow it.** The band and the basmalah are centred; ayah lines are flush.

**And the panel is ruled to one line's ink, not to one line's slot.** A slot is
a line's ink and the leading around it. Ruling the panel to the whole slot —
0.94 of it, so three percent of air a side — left it hard against its
neighbours: measured on the last leaf of the Qur'an, where three chapters open,
the line above each panel closed to 10–16 px of air while the basmalah below
stood at 23. Cramped, and visibly tighter on one side than the other.

Ruled to the ink alone (`MushafPanelBand` = 0.72) the slot's own leading becomes
the panel's air, half above and half below, equal by construction: 23–29 px
above and 36 px below on the same leaf, and what is left is glyph slack — the
line above may end on a descender or an ayah mark where the basmalah below does
not. Against a token gap that slack was the whole difference; against a seventh
of a line it is not something the eye picks out.

The name comes down with the band (`MushafPanelType` = 0.95, under the page's
own hand rather than the step above it the deeper band could carry), because the
cartouche is a quarter shallower and a name set larger than its band stops
fitting inside it.

The title is measured at its full natural line height and hung from one
shared writing line: the zone from alef top to baseline is centred for Arabic,
and the capital-height zone for Latin. A shared tail allowance keeps the line
clear of its neighbours. Long descenders hang into open paper rather than
raising each name by its own ink bounds. Visible overflow protects the full
glyphs. No top or bottom rule crosses the name: developer settings offer
Cartouche panel (the default) and Cloud collar, both in the same chapter slot.
See [the banner research and geometry](MUSHAF_BANNERS.md).

Nothing else moves. The slot is the same slot, so an opening still costs the
grid one line and the hand is still the one hand of all 604 pages (§2); only the
rules inside the slot come in. This is the same law the English leaf sets the
same panel by — see §13.7, which rules its band to one line's *measured* ink and
centres it in a box of that plus `EnglishLeafPanelAir` on each side. One panel,
one grammar, whichever language the leaf is set in.

## 11. The basmalah is written in the page's own hand

It is not body text and not a stand-in from another face: the QCF set carries it
as a single drawn glyph (`QCF2BSML`, U+00F3), as it carries each chapter's
header (U+00F2). Set in a different face it arrives in a different hand from
every line beneath it.

**We follow it.** See `MUSHAF_BASMALAH_GLYPH`; its size is matched to the page's
hand by ink height, not by nominal size.

## 12. Illumination is gold; the text is ink

Verse marks, the chapter band and the marks of juzʾ, ḥizb and sajda are
illumination and carry gold. The revelation itself is ink. A running head is a
finding aid, not illumination, and takes ink at low strength — gold on cream
has too little contrast to read.

**We follow it.** See `LocalQuranAccents.gold` and the running head's ink.

---

## 13. The English leaf

The same book, in the reader's language. Rules 1–12 are about the Arabic page;
this section is the whole of what changes when the leaf is set in English, and
nothing here overrides them — the Arabic leaf is unaffected.

*Code: `domain/EnglishLeaf.kt` (what a leaf carries), `domain/EnglishLeafFit.kt`
(what it is set in), `ui/reader/MushafEnglishSheet.kt` (how it is drawn). The web shares the book,
the alignment and the ink's plan, and sets the page itself (WEB.md).
Measurements: `tools/measure_english_leaves.py`.*

### 13.1 The book paginates itself

The translation has no pagination of its own — no printing of it breaks where
every other printing breaks. It borrowed the mushaf's for a while: an English
leaf carried the verses that **began** on the Arabic leaf of the same number, so
page 255 in English opened where page 255 opened.

**That boundary is gone, and it was the whitespace.** A borrowed boundary is
still a boundary: every Madinah page ended on a remainder, and once the type was
large enough that a page took two or three leaves, roughly half of every leaf in
the book *was* a remainder. Measured, 365 of 1,254 leaves came out under 70%
full — a reader met a third of a blank page every other turn. The verses are
now packed continuously, straight through the Arabic page breaks, and the same
type gives 1,145 leaves at 91% full with 77 short ones instead of 365.

What is still true, and is what the leaf actually rests on: a verse is a
sentence, and a sentence cannot be cut at whatever word the calligrapher reached
at the foot of *his* page. Verses are set whole across the Arabic break, in the
mushaf's own order, so the English runs continuously with nothing repeated and
nothing dropped. At the English book's own break it is different — that break is
the book's to place, and §13.4 places it.

Al-Fatihah is the one break the packing keeps — it opens the book on a leaf of
its own, as it stands on a page of its own in every mushaf. Every other chapter
runs on, its panel set inside the leaf where it falls, which is how a printed
translation sets them; starting all 114 on a fresh leaf would leave 39 of them
under a third full.

**The two layouts are still one book, through the verse rather than the page.**
`EnglishBook.leafOfVerse` is exact for all 6,236 verses, so the running head,
the juzʾ, the dial, the reciter's own place on the paper and a reader who
changes language all land on the words they were on. Each leaf records the
Madinah page it *opens* on, and that is what the head and the juzʾ are read
from.

One rule the rest of the reader still has to honour: while the voice is inside a
straddling verse, the leaf the reader is on is the verse's *opening* page, not
the page that word is printed on. That is `MushafCatalog.readingPageOf`, and it
is also why the English leaf does not lead-turn (rule 13.6).

### 13.2 The text is the translation, not the gloss

The scrolling reader's English is QF's authenticated word-by-word gloss, lyricized —
an interlinear aid, and it reads as one ("Indeed this (is) your religion
religion one"). A page of that is a crib. The leaf is a book, so it is set from
the verse translation.

### 13.3 One hand for the whole book, solved from the measure

Rule 2 again, by a different route. The Arabic hand comes from the fixed 16.4 em
line; the Latin one comes from the classical measure — a book line holds around
forty-five characters. The hand is the size at which a leaf's worth of prose
exactly fills the well, and it is *measured* rather than modelled: a reference
block of exactly a leaf's mass (`englishLeafReferenceBlock`) is laid out at a
probe size in the face, measure, rag and line-breaking it will really be drawn
in — real prose of this translation, 74:29-36, whose characters per word and
spread of word lengths are the closest of any run in the Qur'an to the whole of
it — and

```
    H = probe · √( well / measured )
```

because a block's height goes as the square of the hand — it holds `1/k` more
characters to the line *and* each line stands `k` taller. One step lands it; the
caller takes a second for the rounding that discrete line counts leave behind.

It takes no page: the type depends on the leaf's geometry and the face, and on
nothing the page happens to carry.

At a chapter opening, the English basmalah is placed within its measured slot
so the air from the panel above and to the first prose line below is equal. The
line moves within the slot; its total height stays fixed, so page fit does not
change.

### 13.4 One hand, one leading — and the leaf is not the page

While the page boundary came from the Arabic leaf, a page's mass was fixed at
somewhere between 1,055 and 1,997 characters. Something had to absorb a range of
nearly two to one, and there were only four candidates: the type, the leading,
the foot, or the number of leaves. Three of them were tried:

- **The type gave**, a few percent on the heaviest leaves. That is the one thing
  §13.3 forbids and the first thing a reader notices.
- **The leading gave**, opening and closing between 1.20 and 2.00 em so every
  leaf filled. A page set at 2.00 em then turned into one set at 1.20 — the same
  book in two different hands' worth of air, and a reader turning pages sees a
  change in line spacing long before they notice a page that ends early.
- **The foot gave**: one hand, one leading, and a leaf ended where its content
  ended. Consistent, and it left the median leaf 68% full and the type dictated
  by the heaviest page in the book, which is to say every page was set for the
  worst one.

**It is the leaf count**, and then §13.1 removed the boundary that made it a
range at all. A leaf holds `ENGLISH_LEAF_CAPACITY_CHARS` = 900 characters and is
filled to it — about 1,145 leaves for the book. Every leaf still records the
Madinah page it opens on, so the juzʾ, the running head and the reciter's own
place on the paper go on meaning exactly what they meant.

What the leaf does take over is the **count**. The folio and the page dial
number *leaves*, not Madinah pages, because those are what a reader turns and
lands on — a folio that repeated itself twice a page would be a lie about where
they are, and a dial with 604 stops for 1,390 leaves could not land on most of
them. The dial's chapter comb is rebuilt the same way, from the leaf each
chapter's first verse falls on (`EnglishBook.leafOfVerse`), so every stop on it
still lands where it says. That is `mushafLeafNumber`, and it is the one place
the English book stops sharing the Arabic one's numbering.

The capacity is chosen for the **line**, not for the page. The hand is cut so a
leaf of the capacity fills the well, so the two are one number seen from both
ends — a bigger capacity is a smaller hand, and a smaller hand is more
characters to the line. Because the block goes as `hand²`, **characters to the
line go as the square root of the capacity**.

1,180 characters sets at about 19 sp on a phone and **46 characters — 9 words —
to the line**. It was 940, which set at 20.7 sp and 45 characters, and 45 is
below the bottom of the band a single column reads in at all. See §13.5: that
figure is also what made the rag impossible.

The cost is leaves — about 840 against 1,120 — and with the pagination
continuous the capacity buys nothing but type: the choice is purely how long a
line the hand wants. `tools/measure_english_leaves.py` prints the pagination
side of the sweep.

**A long verse is carried over, as a book carries a paragraph.**

A leaf ends when the next verse will not go on it, and a verse averages three
lines, so the foot of the page was blank by up to that much: **2.7 lines out of
22 on average and 7.4 at the ninety-fifth percentile**, 379 leaves more than
three lines short, 12% of the book's paper. Capacity does not touch it (the
sweep is flat), and neither does breaking the book optimally rather than
greedily — a Knuth-Plass pass over the slack redistributes it (p95 7.4 → 6.2)
without reducing it, because the total is fixed by the verses.

The only thing that removes it is the thing a printed book does: carry the
sentence over. The verse continues at the head of the next leaf and is numbered
where it finishes, and neither half repeats or drops a word.

**And the cut is always the end of a sentence.** A page break inside one is the
one thing a book does not do to prose it can help: the reader carries half a
thought over the fold and reassembles it on the other side. So the book cuts at
the last sentence end that fits the room left (`englishSentenceCut`), not the
last word — 2:96 leaves the leaf on *"…more than those who associate others with
Allah."* and the next opens on *"One of them wishes…"*. A verse with no sentence
end in reach is not cut at all: it goes whole on the next leaf, the way a
paragraph too big for the foot of a page does.

**The rules a book actually keeps.** They are short, and this book keeps them:

1. **The page fills.** The type page is a fixed rectangle and text fills it;
   every page carries the same number of lines. Everything else is an exception
   to this one.
2. **A chapter opens a new page.** A printed book will burn a leaf — a whole
   blank verso, in a book with spreads — rather than start a chapter halfway
   down one. This is the one page break a reader is meant to notice.

   And the book turns **the way its own hand is read**. A mushaf is bound on the
   right; a book of the translation is set in English, read left to right and
   bound on the left. Turning the English leaf the mushaf's way puts every
   chapter's divided ending *after* its opening rather than before it, so a
   reader met a half page each time a chapter began — the pagination correct and
   the direction reading it backwards.

   `mushafTurnsRightToLeft(english)` decides it for the leaf, the rule and the
   folio together, from one value of `english`: which hand *this leaf* is set
   in, not whether an English book exists — it exists in both settings. Two
   definitions that agree until they do not is how these came apart twice.

   Mirroring the rule is not one flip. Two of the dial's walks *relax* their
   marks apart along it, and a walk that assumes the wrong direction does not
   mirror the comb — it forces every seat past its neighbour and piles the whole
   book into half the measure. Verified on the comb in both settings: in English
   the rule reads chapter 8 at its left and 98 at its right; in the mushaf it
   reads 97 at the left and 7 at the right.
3. **The last page of a chapter is the only short page**, which is where all the
   ragged paper in a book lives — but it is not free to be *any* length, and on
   a phone it is less free than in print. A codex shows a spread, so a very
   short closing page sits beside a full one and the white is half of what the
   eye takes in. A phone shows one leaf. A closing page of five lines is four
   fifths of a blank screen, and reads as a fault however correct it is.

   **And nothing is held back to make that ending longer.** Ya-Sin closing on
   two lines looked like a fault, so the page *before* it was run short and the
   two divided — first to a floor of five lines, then evenly, then by the least
   movement that gave the ending two fifths of a leaf. All three were rejected
   on sight, and rightly.

   A page that stops with text still to come is a page *withholding* it. The
   reader can see the words are missing and there is no reason for it: the
   chapter has not ended, the next leaf simply has the rest. That reads as a
   fault every time, because it is one. A chapter's last page stopping short
   reads as an ending, because it is one.

   So the remedy was worse than what it treated in every form it took, and no
   version of it is not: the paper a chapter leaves over has to go somewhere,
   and the only place it can go without lying about the text is the page where
   the text runs out. **Fill every page. Let the chapter end where it ends.**

4. **Widows and orphans move the break, and nothing else does.**

What is *not* on that list is the sentence. This leaf briefly refused to cut a
verse anywhere but at a full stop, reasoning that a listener should not carry
half a thought over a page turn. It is a real argument for a page being recited
aloud, but it is not what a book does: a paragraph runs straight over the break,
mid-clause, and the break is meant to be *invisible* — the eye carries on.
Holding out for a full stop left the foot of an ordinary leaf blank by 1.47
lines and 3.94 at the ninety-fifth percentile, paper spent on a fault the reader
was never going to see.

So the break falls where the line falls. `englishLeafBreak` still moves it off
the middle of a word, because this book does not hyphenate — a word break, not a
sentence break, and it costs at most a word.

**And the widow rule does not apply here either.** A *widow* is a paragraph's
last line alone at the head of a page with white beside it — and a carried verse
is never alone: the rest of it is followed on the same line by the next verse,
and the next, for twenty-three lines. There is no white beside it to look wrong.
Keeping the rule anyway refused a good cut on 239 leaves and held 5,253
characters off the paper, twenty-two leaves' worth, leaving an ordinary leaf
0.27 of a line short where without it the figure is 0.01. So
`ENGLISH_LEAF_MIN_FRAGMENT_CHARS` is a *word*, and that is arithmetic rather
than typography: a cut of nothing sets an empty run and never advances.

Measured over the book, with the chapter rule in force:

```
                            leaves   carries   mean blank   p95
    ordinary leaves            884       624       0.01     0.10
    chapter-final leaves       114         —      11.50       —
    ----                     -----
    whole book                 998
```

Which is the shape a book has: 884 leaves full to the character, and
every ragged foot in the Qur'an gathered onto the 114 leaves where a chapter
ends and the white reads as an ending. Against the sentence rule it replaced —
1,055 leaves at 1.47 lines blank *each* — it is 57 fewer leaves, and the waste
on the pages a reader spends their time on is gone rather than reduced.

**And the mark had to be priced.** The capacity is a mass of *specimen* prose
and the specimen carries no verse marks, so the hand is cut against text that
has none. A leaf of the same charged mass therefore fits only if what its marks
really take is covered by `ENGLISH_LEAF_REFERENCE_MARGIN`:

```
    marks × (real cost − charge)  ≤  capacity × (margin − 1)  =  9.4
    charge 3:   marks × 1.61      ≤  9.4    →   six marks, and no more
```

The book averages **6.2 marks to a leaf**, so about half of it was over the
line. An over-full leaf does not spill — it closes its leading and squeezes one
more line in, which is the one thing a single leading exists to prevent. The
leaf that made this visible is in As-Saffat, whose verses are short: nineteen
marks, twenty-four lines where the well holds twenty-three, set measurably
tighter than the leaf before it, and the twenty-fourth line holding the single
word "which".

The real cost is measured off that photograph. The mark's gold is the only gold
on the page, so it isolates by hue: 76 px on every one of the nineteen, and 96
with a space either side. The same photograph gives the advance — total ink
across the twenty-four lines, less the marks, over the 883 characters of
translation — at 20.84 px. So a mark costs **4.61 characters** and is charged 5,
at which the term goes negative and the question stops being asked. It had been
6, then 2.8, then 3; 3 is the one a leaf could not survive.

**The margin had to be swept.** Pricing the mark was necessary and not
sufficient: with it corrected the leaves still wanted 24 lines, because the
specimen the hand is cut against is one unbroken run of prose and a leaf is the
same translation broken by marks, brackets and quotation, which does not pack as
tightly. `ENGLISH_LEAF_REFERENCE_MARGIN` is that difference and it is the *only*
knob that moves it — the capacity cancels, since the reference block is itself
the capacity, so a smaller capacity merely buys a larger hand and the leaf keeps
the same share of the well. Swept on device, three builds, eight leaves each:

```
    1.01    24-25 lines wanted of 23.1    leading closes to 77, and to 74
    1.04    23 lines of 23.4, pitch 79    one leaf in six still closes it
    1.05    22 lines of 23.7, pitch 78    none close it
    1.06    22 lines of 23.7, pitch 78    none close it
```

1.04, because the leaf a reader complains about is the one with white on it, and
above 1.04 every leaf in the book gives up most of a line to buy out the last
leaf in six. What is left is a leading 2.5 % tight on that sixth leaf — the
residue of a character estimate, which does not come out with a constant.

**And the leading cards out, as well as closing.** None of the above makes the
estimate exact, and it cannot be made exact: the margin has to cover the *worst*
leaf or that leaf overflows, so the typical leaf comes out short by the spread
between worst and typical — a line and a half of twenty-three, measured on
device. That is the white a reader actually reports.

`englishLeafFittedLeadingEm` already had the lever. It solved the leading
against the well in one direction only, closing a leaf that ran past the foot on
the argument that a page a hair tighter than its neighbours is a page nobody
notices. True, and the page a line and a half *short* of its foot is one every
reader notices. So it now solves in both directions, between
`ENGLISH_LEAF_MIN_LEADING_EM` and `ENGLISH_LEAF_MAX_LEADING_EM` — a compositor
setting a page short cards it out, adding a little lead between the lines until
the block sits flush, and that is exactly this. A leaf wanting *more* than the
maximum is not a nearly-full page: it is a chapter ending, which is supposed to
stop short, and those keep the book's own leading rather than being stretched
halfway to the foot, which would read as a mistake instead of as an ending.

Measured across eight consecutive leaves of Al-Baqarah, the last line's top:

```
    before carding    1989  1989  1989  1990  2006  2039
    after carding     2011  2033  2033  2034  2034  2050
```

Every leaf flush at the foot, within half a line of each other. The price is the
leading: a leaf that holds 23 lines cards to a pitch of 81 px and one that holds
24 closes to 77, so adjacent leaves can differ by 2.5 %. That is the trade the
estimate forces — one leading and a ragged foot, or a flush foot and a leading
that moves — and between them the flush foot is the one a reader is asking for.

**So the estimate is gone.** `buildEnglishBookByLayout` paginates the book by
*measuring* it: `EnglishLeafRuler` is handed half again as much text as a leaf
can hold, lays it out at the book's own hand, leading and measure — the same
`englishProseStyle` the leaf is drawn in, the same marks in the same size — and
says where the well is full. One text layout to a leaf, about a thousand for the
Qur'an, once, off the main thread.

**And a thousand text layouts is not free.** Timed on a device it was **15.4
seconds**, which is not a cost, it is a wait. Two things in it were paying for
nothing:

- **The offer.** The ruler was handed a fixed two dozen verses, so it laid out
  three and a half thousand characters to decide a leaf that holds a thousand,
  and laying out text is the whole expense here. It takes a third more than a
  leaf holds now (`ENGLISH_LEAF_OFFER`), and asks for more only when the layout
  says the offer rather than the well decided the leaf. 15.4 s to 10.2 s.
- **A guard that had never fired.** The ruler checked its own cut by setting the
  leaf again and counting its lines — a second layout of every leaf in the book,
  for a correction that never once applied. It cannot: the cut is the end of a
  line the leaf itself laid out, and everything after it is a mapping back
  through ranges the same leaf recorded. 10.2 s to **4.8 s**.

**And then it is written down.** The pagination is a pure function of the leaf's
size, the hand, the translation and two settings — given the same answers it
breaks in the same places every time — so it is computed once and kept, and
`EnglishBookCache` is that. It is what every ebook reader does: a pagination
cached against the layout it was computed for, read back when that layout
returns, and recomputed for a layout not yet measured. Earlier device measurements: **5,143 ms to paginate, 50 ms to read
back**, and the leaves are the same leaves — 22 lines at a pitch of 77 either
way.

The key is everything the leaves depend on, the database's own file name
included, because the translation is in it and a leaf is a length of
translation. Anything that can move the leaves and is *not* in the key is a book
breaking in the wrong places, so the format carries a version to throw the lot
away with. Four recent configurations are kept, so returning to a previous
translation or leaf size can reuse its measured book. Writes are atomic and
pruning preserves the newest write; the page-setting rules are unchanged.

Three times faster, and — before the cache — still a wait. The answer to the rest is the one an ebook
gives, and this book is already shaped for it: **a chapter opens a leaf**, so the
114 chapters are 114 independent paginations — the spine items of an EPUB.
Nothing in Sad's leaves depends on As-Saffat's, so the chapter being opened can
be paginated in a handful of layouts and the rest follow behind it, the way a
reader computes page numbers behind the book you are already reading.

**The figures have to be right.** A book paginated for a leaf a little larger
than the real one hands every leaf more lines than it has: the leaf sets fewer,
and the last one comes out short with room beside it, which is the fault that
keeps being reported. Everything below turns on getting the well and the measure
exactly, before anything is drawn.

Two ways to have them, and the book uses both. The leaf *remembers its size* —
`SettingsRepository.rememberLeafMetrics` keeps the well and the measure with the
window they were laid out in, so a leaf on a folded phone is never mistaken for
the leaf on an unfolded one. And where nothing is remembered, the figures are
*worked out*: `MushafBelowLeaf` is everything the reading sheet reserves under
the paper with Ink Lab closed — dial, transport and the fixed 48 dp
reciter / Ink Lab band — and the leaf is the window less the system bars less that, which
`englishLeafSlotPx` carries the rest of the way through the page margin, the
grid's bands and the fore-edge. Opening Ink Lab replaces the reciter name with
its tabs and content; that measured extra height takes space from the leaf, so
the English book is repaginated for the open panel. Those temporary metrics are
not remembered: the next launch starts from the closed band the root predicted.
The pager calls the same function to size the leaf it draws, so the two cannot
drift.

Either way `MainActivity` paginates the whole book at the root, before the
reader exists: a thousand text layouts on a background thread while the chapter
list is being read. The reader never sees a book counted into leaves, and never
waits at the door of the mushaf for one.

Measured on a cleared install: the root predicts a well of 1671px and a measure
of 942px, and the leaf, composed later, reports 1671 and 942. Which is why
`LEAF_METRICS_VERSION` and the geometry it stands for are load-bearing — move a
band without bumping it and the sum is wrong on every launch that trusts it.

Which is what an ebook *is*. A printed book breaks in the same place in every
copy because every copy is the same size; a book on a screen breaks where that
screen breaks it, and remembers the screen.

The leaf also keeps its completed fit across visits within the same process.
It reads the exact prose map that paginated the book instead of loading the
same verses again per page. A bounded cache holds twelve fits for their styled
text and layout inputs; it retains no verse tap or wash callbacks. Returning
to a recent leaf therefore does not wait for a new fit. A different hand,
measure, well or text still earns its own measurement.

**And the leaf does not ink until its leaves are the right ones.** `MushafUi`
carries whether the book was measured or counted, and the English sheet fades in
on it. The leaf still *lays out* while it is false — that is how the well and
the measure become known at all, and the book cannot be measured until they are
— it simply sets no words. A page that arrives a moment late is a page; a page
that rearranges itself under the reader a moment after it opens is a fault, and
it is the one thing nobody fails to notice. Measured on device: opening the
mushaf with the figures remembered goes list → two frames of transition → 22
lines, and every frame after is the same 22. On the one launch that has nothing
remembered the leaf stands blank for about a second and then inks, already
right.

**And the ruler measures the leaf, not a copy of it.** The first one built its
own string from the raw translation and measured that. It is the obvious way to
write it and it is wrong, because the leaf's string is not the raw translation:
`englishLeaf` closes whitespace, trims, retains the translator's asides,
snaps its offsets off the middle of words with
`englishLeafBreak`, and sets a verse's mark only on the run that *ends* it. A
ruler that rebuilds that is a second implementation of the leaf, and the two
drift precisely where drift is invisible in a test and obvious on a page: the
cut lands mid-line and the leaf's last line comes out half empty.

So the ruler is handed `EnglishVerseRun`s and builds the candidate leaf through
exactly the code that draws one — `englishLeaf` then `englishLeafBlockTexts` —
and maps the layout's line end back through the leaf's own recorded ranges. No
arithmetic of its own in between. The contract returns null for "the offer all
fitted", and the pagination widens the offer rather than ending a leaf short,
so no leaf is ever decided by how much text it happened to be shown.

**And the cut only ever moves back.** `englishLeafBreak` takes the offset the
ruler measured and moves it to a word boundary outside any bracket, keeping
the translator's aside together. It used to move *forward*, and that one word of
direction was the cause of every short last line in this section's history.

A leaf is measured before it is set, and the offset that comes back is the end
of a line the well has room for. Snapping forward hands the leaf words nobody
measured: they wrap to a line it does not have, and *every* remedy costs a whole
line — the ruler backs off and the page ends a line early, or it does not and
the page overflows and closes its leading. Snapping back can only hand the leaf
less than was measured, so the lines it was given are the lines it keeps and
there is nothing to remedy. The rule is the same rule; only its direction
changed, and the whole apparatus that compensated for it is gone.

**And it maps through where the verse's text begins.** `EnglishLeafVerse.from`
is where the *fragment* begins; `textFrom` is where its `text` does, and on a
carried fragment they differ by one — the fragment starts on the space the leaf
before it broke on, and the text is that trimmed. The ruler measures the leaf's
composed string and maps a character in it back to an offset in the verse, and
mapping through `from` put every offset one character early. Backwards, one
character early is a break that should have stayed put walking back a whole
word: "and the enduring good deeds" kept its "are" or lost it on the strength of
it. (Forwards, the same error gained a word instead — which is why it looked
harmless for as long as the snap went the other way.)

One thing can still overrun and is checked for: a cut landing exactly at a
verse's end makes the leaf draw that verse's *mark*, which may be sitting on the
next line. Then the verse does not end here — the word before it is taken and
the mark goes over the fold with the tail it belongs to.

Ten consecutive leaves after: every one of them 22 lines with the foot beneath
it and no unused line, the last line averaging 0.92 of a median line and six of
the ten within five percent of a full one.

**And the cut is searched for, not inferred.** Say what it is first: *the
largest prefix of the offer whose leaf, as the book draws it, sets no more lines
than the well holds.* Every version before this read an offset off the
candidate — the offer laid out whole — and trusted the leaf to break its lines
in the same places. Mostly it does. Where it does not, the cut lands a word or
two inside the last line and the page shows the room, and no amount of patching
that trust made it safe.

So it is gone. The leaf is drawn, measured, and the answer bisected for over the
offer's word boundaries — the only places a leaf may break — because the leaf's
line count rises along them. Nine measurements a leaf. It is the one formulation
that cannot come out a word short, because a word short is a cut the search
steps past.

The line count the search aims at is a property of the *well* — its height, the
leading, a line's ink — not of any text. It used to be read off the candidate's
own line bottoms, which made the target depend on the page being measured rather
than the page being filled.

Ten consecutive leaves: the last line averaging **1.00** of a median line, five
of them longer than the median, and the two shortest (0.85, 0.91) sitting in
front of a word too long for the room left.

**And the search starts from the candidate.** It is a poor authority and an
excellent guess: where the leaf and it agree — almost everywhere — its answer
*is* the answer, and where they differ it is a word or two out, never a page. So
the search seeds there, doubles outwards until it has straddled the truth, and
bisects what is left. Three or four measurements a leaf instead of nine, for
byte-identical leaves: 22 seconds to paginate becomes **10.7**, against 50 ms to
read it back, once per layout, in the background, with the leaf blank rather
than rearranging.

**And it measures the leaf it will draw, not the one it read the cut off.**
Everything before this measures a *candidate*: the offer laid out whole, with
the cut read off it. The page the book then draws is that prefix — and the two
are only the same page while nothing between them changes a length. They have
differed at every stage of this section's history, by a trim, by a snap, by a
mark drawn on one and not on the other, and the symptom never varied: the leaf
sets fewer lines than it was given text for, and the last of them ends early
with room beside it.

So the leaf is set and its lines counted. One short of what it was promised is
given the next line's worth; one over is pulled back. Two rounds settle it. This
was tried once before and deleted for costing a second layout of every leaf —
which was the right call then and is the wrong one now that the whole book is
measured once and written down (`EnglishBookCache`): 10.4 seconds to paginate
against 50 ms to read it back, paid once per layout, in the background, with the
leaf blank rather than rearranging.

Eight consecutive leaves at the reported geometry afterwards: every ordinary one
between 0.94 and 1.05 of a full last line, where they had run down to 0.61.

One detail is worth naming: **lines are not all the same height.** A line
carrying only a verse mark is set in another face and stands another height, and
that is exactly the line that falls at the foot. So the ruler counts by
`getLineBottom` — where the lines actually land — rather than by a pitch and an
assumed ink.

Measured over ten consecutive leaves of Al-Baqarah: **every leaf exactly 23
lines, standing 1,765 px of a 1,778 px well, on a leading of 1.4107 against the
book's 1.40** — carded by eight tenths of a percent, which is the whole of what
is left. And the last line is a last line: 72 % to 92 % of the median line's
ink, which is ordinary rag, where the leaf that prompted this ran to 55 %.

It is not done to save a line. Cutting a verse costs the reader the end of a
thought to a page turn, so it is done only where leaving it whole would waste
`ENGLISH_LEAF_SPLIT_HOLE_CHARS` — **three lines or more** — which needs a verse
of at least five lines, the top sixth of the book by length. And never within
`ENGLISH_LEAF_MIN_FRAGMENT_CHARS` of either end: one line of a sentence stranded
at a foot or left at a head is a widow, so the break moves back up the verse
until both halves clear two lines, or the verse is not cut at all.

| | whole verses | carried |
|---|---|---|
| leaves | 1,118 | **1,041** |
| blank lines, mean | 2.66 | **1.21** |
| blank lines, p95 | 7.4 | **2.8** |
| leaves more than 3 short | 379 | **30** |
| verses cut, of 6,236 | 0 | **302** |

It also retires the one leaf the book could not set: 2:282 is 1,333 characters
and now runs across two leaves at the book's own hand and leading, instead of
alone on one with the leading closed to fit it.

**The turn onto the second half is led, like any other.** A page turned exactly
when the first word overleaf is spoken is always late — the reader is still
looking at the word being said, and the paper only starts moving once the voice
has left. So the turn begins inside the word *before* the cut, `MushafTurnLeadMs`
= 500 ms early, which is the same lead the Arabic leaf takes at a page boundary.
The English leaf could not take that lead before: its last printed word is
usually mid-sentence, because a verse straddling the Arabic break is set whole,
and leading on it would turn the paper away from the sentence being read. The
book's own cut is the opposite case — the leaf really does stop mid-sentence
there — so it is exactly where the lead belongs. See `mushafLeadCarriedTurn`.

**A carried verse is on two leaves, and the reciter is on one of them.** The ink
and the page turn ask which leaf the voice is on, and answering "the leaf the
verse began on" left the leaf holding the tail recessed and silent for as long
as the first half took to recite — its own words being said aloud with no wash
on them, and a tap on it looking like it had done nothing.
`EnglishBook.leafOfVerse` therefore takes how far through the verse the voice
has come: at 0 it is the leaf the verse opens on, which is what a deep link, the
dial and the chapter comb want, and past a cut it is the leaf that picks the
verse up.

The offsets are estimates — the pagination counts characters, not glyphs — so
the leaf snaps them to a word boundary as it sets them (`englishLeafBreak`).
It only ever moves back and is a pure function of the text, so the leaf that
ends at an offset and the leaf that begins there land on the same character
without either knowing about the other. It never stops inside brackets either,
so a translator's aside stays together.

**The constants are fitted, not guessed.** Eleven real leaves were rendered on
device and their line counts solved for what the layout actually does:

| | guessed | fitted |
|---|---|---|
| characters to the line | — | **39.3** |
| a verse mark, in characters | 6 | **2.8** |
| reference block, against a leaf | ×1.05 | **×1.06** |

The mark is set a size down and its cups are narrow, so charging it 6 characters
spent a third of a line per leaf on paper that was there all along. And the
reference block is one unbroken run of prose where a leaf is not: the specimen
sets 41.6 characters to the line and the book sets 39.3, so the block has to be
6% longer than the leaf it stands for. At 1.05 it was not, the hand came out
small, and 108 leaves ran past their well and closed their leading to hide it.

**Leaves are filled, not evened.** Verses go on the leaf until the next one will
not fit, and then the next leaf starts — the compositor's order, and the reason
no leaf is ever handed out over its capacity.

**An opening is charged the paper it takes — and only that.** The capacity is a
mass of *prose*, and a chapter opening sets none: it sets a panel, the air on
either side of it, and a basmalah. Left uncounted that is paper the pagination
believes is free, and the last leaf of the Qur'an, which opened four chapters
before chapters took leaves of their own, spent fifteen of its lines before a
word of translation was set on it; the leading closed to pay and the lines ran
into one another.

The charge is *measured*, off a device capture of an opening leaf, and this is
the one number in the pagination that a simulation cannot check — the model
believes the leaf is full either way, so the error is only ever visible on
glass. On the reference leaf, at a line pitch of 80 px:

```
                          measured   charged        was
    panel slot             126 px     1.58 lines    2.25 lines  (92 ch)
    basmalah slot          113 px     1.41 lines    1.91 lines  (78 ch)
    ----                   ------     ----------    ----------
                           239 px     2.99 lines    4.16 lines
```

So `ENGLISH_LEAF_OPENING_CHARS` = 64 and `ENGLISH_LEAF_BASMALAH_CHARS` = 58.
They were 92 and 78 — four and a sixth lines charged for three — and every
chapter's leaf came up an eighth of its well short. Half of the excess was a
charge for "the ragged end of the paragraph above", real when a panel could
land halfway down a leaf and a charge for nothing the day chapters started
opening leaves of their own. Sad is the case to look at: it used to stop
mid-verse at *"about My message. Rather,"* with two and a half lines of white
under it, and now carries 38:1–8 whole and fills to the foot.

**One font size for the selected book face, on every leaf.** The measured ruler
cuts the text at that size and carries oversized verses, including 2:282, across
leaves. Page content never selects a smaller font size. The old overflow shrink
was introduced when a sentence had to remain whole; carried verses removed
that restriction, and the shrink fallback is now removed as well.

The leaf is measured as it will be drawn. Its leading can close for rounding
or open within the existing carding range, with a floor of
`ENGLISH_LEAF_MIN_LEADING_EM` = 1.15 so lines cannot overlap. Font size stays the
book's size throughout. The debug justification audit reports the actual
minimum and maximum leaf font sizes and every leaf overflowing its well.
The fitted height is checked again: rounded paragraph heights and fractional
chapter-opening furniture can leave a few pixels past the target. Any such
overrun closes the leading by the measured amount, with at least one pixel of
baseline-pitch change so rounded prose actually moves. Font size stays fixed.

The 2026-10-24 native audit at a 1,006 px measure and 1,824 px well set all
706 Junicode leaves at exactly 49.569916 px. All 15,933 lines stayed within
their leaves, with zero vertical overflows and zero justified edge misses.
The long 2:282 sentence continues across adjacent leaves at that same size.

### 13.5 Justified, with whole words

Every full line reaches both margins; words stay whole (`Hyphens.None`, no
soft hyphens or word joiners). `EnglishJustify` sets it, the way TeX's
micro-typography sets a narrow measure:

- **The whole paragraph is broken at once** (Knuth–Plass). Every setting is
  weighed and the one whose lines stretch least, and most alike, is taken; a
  continuous cost on the change in tightness from one line to the next keeps a
  loose line from sitting on a tight one, which is what the eye reads as a
  river.
- **The line count is the optimum's own.** Lines may close as well as open,
  so a line can take one more word rather than open its spaces; the ruler that
  paginates counts the lines of exactly this setting. The page-fit search keeps
  looking after a prefix overflows, since adding a word can close a line again;
  it stops only when a conservative width bound rules out every longer prefix.
  The height fitter uses the same carried-line setting as the ruler and the
  drawing, so it adjusts the spacing for exactly the lines the leaf displays.
  A line without stretchable gaps keeps its natural width; an oversized lone
  word cannot be counted as fitting by shrink the renderer will not apply.
- **Letters take part of the slack.** Each line may widen or narrow its
  letters by up to 3 % (`TextGeometricTransform.scaleX` — pdfTeX's font
  expansion, Zapf's hz) and open or close their spacing by up to 0.0075 em, so
  a line's slack is shared over its forty letters as well as its seven
  spaces. The space binding a verse mark to its verse stretches with the word
  spaces; it never breaks.
- **A dash never opens a line**; it stays with the word before it.
- **A leaf's last line** is drawn out when the next leaf carries the paragraph
  on, and stands where it ends only at the chapter's end.

The tuning is `EnglishJustify.LEAF`: word spaces aim at 1.2 × the natural
0.186 em, may open 40 % and close 25 % of that before a line counts as loose
or tight. Measured over the whole book on the emulator (`englishJustifyAudit`,
debug builds: `run-as … touch files/justify_audit`), word spaces come to
0.187 / 0.223 / 0.281 / 0.340 em at the 10th / 50th / 90th / 99th percentile,
57 of 15,623 justified lines open past 0.4 em, and every line ends on the
measure to the pixel. Under the first attempt (below) the same book ran
0.212 / 0.288 / 0.423 / 0.575 em with 2,368 lines past 0.4 em; the levers,
in order of what they bought: letting the line count follow the optimum,
letter tracking, then glyph expansion. Letters that may only widen, not
narrow, cost more evenness in the spaces than they save in the letters.

How it is drawn, and why each piece is load-bearing:

- **Breaks and stretch are spans over the text, not a re-layout.** Each break
  replaces its space in place and each line's stretch is a `SpanStyle`
  (`scaleX` over the line, `letterSpacing` on its letters and gaps), so every
  offset the wash, the paper covers and the taps hold still names the same
  letter, and the ink reads its positions off the drawn layout — no
  `justifyShift` correction (that was for platform justification).
- **Positions are words laid end to end**, each word's in-line advance read
  once for the book and corrected by a per-style bias calibrated off
  `ENGLISH_LEAF_SPECIMEN` (a word alone measures ~1.5 px wider than among
  others: kerning and tracking at its edges). A word measures the same
  wherever it falls, so the ruler cutting a leaf out of a longer offer reads
  exactly the positions the leaf cut there will read — the two cannot
  disagree about how many lines a leaf holds.
- **Each drawn line is measured and closed onto the edge** (two passes over
  an unbounded layout) and **the set paragraph never soft-wraps**: the
  platform's line breaker measures a styled run — a quiet bracket, a verse
  mark's isolated figures — a few px wider than it draws it, and broke full
  justified lines early.
- **The pagination cache is keyed by the tuning and algorithm version**
  (`EnglishJustify.cacheKey` in `bookCacheSuffix`): a change to it repaginates
  rather than drawing a leaf cut for another setting. The complete layout and
  prose identity is hashed into a fixed-length filename so the font and tuning
  details cannot exceed the filesystem's name limit.

The ragged setting below is what it replaced, and stays as the fallback for a
paragraph the justifier declines (none in the current book). Its measurements
are the record of why the first justification was taken out, and of what a
rag on this measure can and cannot do.

#### The ragged leaf it replaced

`TextAlign.Start` with word-space breaks chosen by `EnglishRag`, the book
face's kerning, ligatures and old-style figures. Prose tracks at −0.025 em;
the verse ornaments keep natural spacing. The book's hand is calibrated at
natural spacing too, so tightening the letters does not change its type size.

The leaf is set in Junicode, matched to the EB Garamond these rules were
measured in (docs/DESIGN.md, "Type"): it takes the hand Garamond's leaf solves
to, scaled to Junicode's size, with Garamond's line pitch, and its width and
word space are pinned so a leaf holds what Garamond's does (753 leaves to 751
on a Pixel 10). The developer comparison keeps these whole-word rules for both
faces. The book cache includes the face, its font hashes and the constants
that move a line, and the paragraph-break cache includes the full text style
and annotated spans, so a font change cannot reuse the other face's
measurements or chosen breaks. Customize uses the same setter as the live
leaf. The leaf's fonts, including verse figures and basmalah, stay the same
across light and dark themes so pagination stays fixed. The measurements below
record the classic Garamond settings.

The mushaf's own rule is that every full line reaches both margins (rule 3) —
but that is a rule about Arabic, which fills a line by the letterform, and it
is the calligrapher's art. Latin has only the word space to fill with, and on
a measure of about fifty characters that is not enough of a lever: the spaces
open unevenly, the same line's colour changes from one page to the next, and
the reader pays for a straight right edge with rivers of white running down
the page.

**Justification was tried here and taken back out** — the first time, with
the platform's own line-at-a-time justification and only the word space to
stretch. What follows is why; the setting above answers each point. It does
what it promises:
every line on the Ta-Ha leaf ended within 3 px of the last, glyph side bearings
and nothing more. It is paid for by the word space — the loosest line on the
Ad-Dukhan leaf (*We were to warn [mankind] ⟨3⟩ On that*) ran three times the
natural space to reach the margin, because *night* has nowhere to break. Two
ink-mask bugs found while it was in are kept; see below.

#### The rag was a measure problem, and the measure was too short

Everything below this heading was measured at a capacity of 940 — a leaf that
set at **20.7 sp and 45 characters, 8.4 words, to the line**. Read it as a
record of what a line that short does, because the setting that finally fixed
the rag is not in it: the line got longer.

45 characters is below the bottom of the band a single column of prose is
readable in at all — Bringhurst's 45–75, best near 66, the classical two and a
half alphabets. It was reported the way a reader reports it, as *the text feels
hard to read*, with the diagnosis attached: *look at the number of words per
line.*

And it is the same fault as the rag, seen from the other side. **A ragged edge
moves in whole words**, because a whole word is the smallest thing a break can
add or remove. At 8.4 words to the line a word is 12% of the measure, so the
right edge could only ever land on one of eight or nine positions and no line
breaker could do better — which is exactly what the floor measured below says,
and why it says the fault "is not a line-breaking problem". It was not. It was
a measure problem, and the whole of the rag work below is a record of pushing
on the wrong lever.

Lengthening the line shrinks the atom. Swept on device over the Ta-Ha, Baqarah
and Ad-Dukhan leaves, hand and words counted off the pixels:

```
    capacity    hand     words/line   chars/line
        940    20.7 sp       8.4          45     below the readable band
      1,200    18.8 sp       8.7          47
      1,180    19.0 sp       8.6          46     set here
      1,250    18.2 sp       8.8          48
      1,300    17.4 sp       9.5          51
      1,400    16.9 sp       9.9          53     shipped; read as too small
      1,600    15.8 sp      10.5          57
```

**The rag falls with the line, with no line-breaking change at all** — at 1,400
it measured 4.9% against 940's 6.9%, because the break atom shrank with the
word's share of the measure.

The capacity is **1,180**, which is the far end of a walk: 1,400 was set on the
line alone and read as too small in the hand, 1,250 gave some of it back, and
1,180 gave the rest — 19 sp of type, paid for with the head gutter (§13.4) and
with two characters of line. 46 is a character over the floor, and that is the
whole margin left: this is as large as the hand goes before the line stops
being readable at all, and the measure is fixed.

**The measure is fixed, so the line and the type are the same paper twice.**
Characters to the line go as `1/hand` exactly. There is no setting on a 938 px
measure that gives both a 19 sp hand and a fifty-character line, and the margin
is not a way out: the hand and the line both go as the *square root* of the
measure, so a fore-edge worth taking buys about a percent of each — and the
English leaf's fore-edge is there because a book with no outer margin reads as
a printout. The notches are also close together, because capacity is a square
root: 1,250 → 1,400 is 12% of capacity for 6% of hand. Type that wants to move
perceptibly has to move by more than one notch.

Leading was tested with it and left at 1.40 em. At 1.46 the words to the line
did not move, the rag did not improve, and the 1.50 ceiling that cards a short
leaf out to its foot (§13.4) would have had only a quarter of its headroom
left.

#### How even a rag can be here, measured

The rag reads left-heavy, and it is. On the Ta-Ha leaf the right edge falls
short of the measure by **57 px on average and 90 px at worst, out of 942** —
so the optical right margin is about half again the left, and the block sits
left of the paper it is on.

That is not the breaker's fault, and the floor was measured rather than
assumed. A minimum-raggedness optimizer was run on the device over the same
words, into the same number of lines, with the leaf's own vetted hyphenation
points offered as extra break candidates:

```
                              mean   worst   spread
    the breaker (shipped)       57      90       78
    best arrangement that       50      78       75
    exists, aimed at any
    target from 10–190 px
```

**The lurch is the width of a word.** From a given line start the next
candidate break is a whole word further on, so achievable line lengths are
quantized in roughly 70 px steps, and no arrangement of a 942 px measure into
18 lines lands them all in a narrow band. Aiming the optimizer at a *uniform*
rag depth rather than a minimal one does not help: the spread never falls
below 75 px at any target.

Hyphenation is the only thing that subdivides the quantum, and at the book's
minima this translation offers too few cuts for it to matter — adding every
vetted cut as a candidate changed the floor by nothing. So an even rag here is
a request for one of two other things:

- **Looser minima** — two-letter fragments, which is *de-scends*, refused
  twice on quality and refused again here.
- **More words to a line** — a smaller hand, or a wider measure. Both are
  changes to §13.2/§13.3, not to line breaking.

It is not a line-breaking problem, and no breaker will fix it — the *evenness*.
The *holes* were a line-breaking problem; see below.

#### And an even rag was the wrong thing to want

The leaf was set `LineBreak.Strategy.Balanced` on exactly the reasoning above —
a leaf is a page, and a page fills its lines. Shipped, the reader read it back:
*it feels like the right rag is a straight edge and now the text is left heavy.*

That is what an evened rag does, and it is measurable. Over eight leaves and
116 lines:

```
                          mean rag    reach the      within 20 px    deep holes
                          (of 942)      margin        of the mean    (>1/8)
    Balanced (shipped)     70 (6.9%)   12 (10%)         45 (39%)         11
    HighQuality            70 (6.9%)   12 (10%)         45 (39%)         11
    Simple (greedy)        73 (7.2%)   23 (20%)         34 (29%)         19
```

Two lines in five ended within 20 px of each other and only one in ten reached
the true margin, so the line ends piled into a single band about a word's width
inside the measure. **An even rag is a second margin.** The eye takes the band
for the edge of the block, the true margin beyond it reads as extra paper on
the right, and the whole page hangs left — which is exactly the complaint, and
exactly the opposite of what the setting was chosen to fix.

`HighQuality` is not a middle position: on these leaves it breaks identically
to `Balanced`, line for line.

**So the leaf breaks greedily.** `Simple` fills each line as far as the next
word allows and takes whatever is left over, which doubles the lines that reach
the margin and moves the right edge. The price is 3 px of mean shortfall and
eight more deep holes — and that is the right way round. A deep hole is legible
as a hole; a phantom margin is not legible as anything, it just makes the page
look pinned to the left.

#### Then the holes, refused one at a time

Greedy was right about the rag and wrong about the holes, and a reader said so
of Ar-Rahman's first leaf: *why does the edge have so many holes, especially in
the first three lines?* Line three, *The sun and the moon [move] by precise*,
stopped a quarter of the measure short, because *calculation* bound to its
verse mark just missed — and the platform would not hyphenate it.

Two faults, and both were real:

- **The veto had switched hyphenation off.** The platform hyphenator reads its
  patterns only in a word made wholly of letters; a word with a joiner in it
  breaks at soft hyphens or nowhere. So every word the veto touched lost *all*
  its cuts, the good ones with the bad: *cal-culation*, *Cre-ated*,
  *bal-ance*. And the greedy breaker would not take a cut inside such a word
  even when one was written there — a soft hyphen, or a hard one, the word went
  whole to the next line.
- **Greedy cannot look one line ahead.** Where a long word just misses, a
  compositor carries a short word down from the line above and shares the white
  between two lines. Greedy leaves it all in one.

So the leaf breaks its own lines (`EnglishRag`, `englishRaggedProse`), on a
cost that keeps what greedy got right:

1. **Fewest lines first** — with whole words, the same minimum count greedy
   sets, so pagination and its bisection stand on the same arithmetic.
2. **A shortfall under 1.65 em is free.** Only past that does a line cost, as
   the square of the excess. A line that was fine is never moved to even it
   with its neighbours, which is what drew `Balanced`'s phantom margin.
3. **Ties go to the fuller line**, top down: among equal settings, greedy's.

The breaks replace word spaces with newlines, one character for one, so the
wash and tap offsets stay on the same letters. A long word stays whole even
when breaking it would fill a hole. The ruler and rag reserve the same one
pixel for rounding, and the platform draws the chosen lines at the full measure.

Choosing the rag for every pagination probe made the whole book take tens of
seconds to rebuild while the English leaf waited without ink. With whole
words, greedy wrapping already gives the minimum line count the rag preserves.
The ruler now measures that count directly for its fill and prefix search; the
rag is chosen only when setting a visible leaf. The measured-book gate stays.
Cache format 26 discards pagination made before the tighter prose spacing.

Whole-word breaks alone still left Ar-Rahman's *…by precise* line 216 px short
on a 1,006 px measure: sharing that hole created a worse one above it. The
reader chose slightly tighter letters while keeping the type size. At the
same 51.16 px hand, −0.025 em lets *Created* fit on line one and keeps
*precise calculation* together. The opening leaf's deepest gap falls from
216 to 119 px, without hyphenation, enlarged word spaces, or smaller type.
The chosen setting is measured once before its breaks are cached. If platform
rounding changes the line count, that paragraph keeps the platform's breaks;
the ruler and the drawn page therefore retain the same count.

The earlier hyphenating prototype was measured on the device's own metrics
(EB Garamond at the leaf's hand, the real translation, 88–145 lines a chapter):

```
                         worst hole   holes > 1/8    reach the     hyphens
                           (px)        measure       margin
    greedy, as shipped     186–272      6–16          18–24           0
    the rag                 123–150      0–3          12–23         0–4
```

On the emulator Ar-Rahman's first leaf lost its three-line hole
(*…by precise calcula- / tion ⟨5⟩…*), took most of a line more text, and the
book came out nine leaves shorter. Line one stays short: *Created* does not fit
after *Qur'an ⟨2⟩*, and no arrangement of the lines below it helps.

#### A chapter's last leaf carries two lines, or the break moves

`ENGLISH_LEAF_MIN_FRAGMENT_CHARS` says the widow rule does not apply to this
book, and mid-chapter it is exactly right: a carried verse is never alone,
because the rest of it and then the next verse follow it on the same line.
There is no white beside it to look wrong.

It missed one place. **A chapter's last leaf has white beside it** — all the
way to the foot, because the next chapter opens a leaf of its own (rule 2). So
a chapter that runs a few characters past a leaf boundary sets those few
characters alone on a page, which is the worst page a book can print. Measured
over the book, six chapters did it, and one of them left **six characters** on a
leaf of its own.

The remedy is the compositor's: run the leaf before it short, so the two of them
carry two lines each rather than one carrying a stub. The packer can see it
coming because it knows what each chapter weighs — if filling a leaf to the brim
would leave the chapter under two lines, it takes less. This is the only place
in the book where the break is moved rather than taken where it falls, and it
costs those six chapters about two lines of white, moved one leaf earlier where
it reads as a chapter ending instead of a mistake.

#### The verse mark never opens a line

The mark closes the verse before it. A closing number that opens a line reads as
if it introduced the verse below — *the Knowing* ending a line and `⟨6⟩ Lord of
the heavens` beginning the next, on the Ad-Dukhan leaf. That is not an
aesthetic complaint: it misattributes the number.

The optimal breaker was spending them to score the page. Measured over eight
leaves (124 lines), the mark set with an ordinary word space opened a line six
times, and three of those sat under holes of 80–101 px the mark would have
fitted in. Bound with a narrow no-break space (U+202F) it never does:

```
                              mean   worst   lines over    marks opening
                               rag     rag   1/8 measure         a line
    word space (free)           61     162      7 of 124              6
    no-break word space         72     188     13 of 126              1
    no-break thin space         70     159     11 of 124              0
```

Binding makes the word and its mark one atom, and the rag pays for every pixel
of it, so the space is thin as well as unbreakable — which is what a reference
mark takes in any case. The thin space costs 9 px of mean rag against the free
mark and leaves the worst hole where it was; the full word space costs 11 and
pushes the worst hole to 188. Both are within the rag's own noise, and neither
fixes the left-weighting above — this is a different fault that the same
measurement turned up.

Note what this is *not*: an attempt to tighten the air around the mark. There is
none to tighten. Measured on the page, the gap either side of a mark is 12–13 px
against an ordinary word gap of 12 — the Hafs cups carry no slack, and shrinking
the mark was never the lever.

#### Earlier hyphenation experiments

Hyphenation was also tried to fill greedy's deep holes: a long word the rag
cannot absorb — *righteousness*,
*[fulfillment]*, *obedience* — pushes its neighbours into a deep hole at the
line's end (*…and does* / *righteousness…*, a seventh of the measure empty on
the Ta-Ha leaf that prompted this).

But the breaker's own hyphenation cannot be told that *de-scends* is not a
break, and Compose exposes no frequency or fragment control — while self-set
soft hyphens are ignored with hyphenation off and subsumed with it on. So the
earlier leaf vetoed instead of proposing: TeX US-English patterns proposed
every cut, each cut with fewer than three letters on either side was joined
with a word joiner, and the breaker took the rest under `Hyphens.Auto`.
*right-eous-ness* and *pro-tection* carry over; *de-scends*, *Re-pelled* and
*obe-di-ence*'s middle *di* stay whole.

Measured on device, right-edge shortfall in px of a ~935 px measure — Ta-Ha
20:81, Baqarah's opening, As-Saffat (juz' 30 is chapter endings, short by
rule, and excluded):

```
                        max    mean
    Ta-Ha               134 → 126    53 → 43     …and does right- / eousness…
    Baqarah             122 → 122    51 → 51     untouched: short-word pileups
    As-Saffat           153 → 153    68 → 64     …you won- / der… its one hyphen
```

Good breaks only, and no short end the setting did not already have — while
unvetoed hyphenation, measured alongside, breaks *Re-pelled* and *de-scends*
after two letters on the same leaves. The former table implementation was checked against its own source: the trie
reproduced pyphen's raw cuts over 400 corpus words, with word-level veto tests.
That implementation, its pattern table, generator and tests have been removed;
the reader chose whole words.

Two things were tried and reverted, and the leaf records them so nobody
re-tries them blind:

- **No-break keeps for short words.** Gluing a word of two letters or fewer
  to its neighbour removes a break the paragraph optimizer was using, and the
  hole left behind (*…and We made* / *an appointment…*, a quarter of the
  measure empty) reads worse than the short end removed — with hyphenation
  behind it no less, because even the hyphenated head (*an appoint-*) will
  not fit after an already-full line.
- **The breaker's own hyphenation unvetoed.** It fills the same holes and was
  measured alongside (worst hole 153 → 104 px on As-Saffat), but it breaks
  *Re-pelled* and *de-scends* after two letters and strands more short ends
  doing it. The veto keeps the filling and refuses the fragments.

Hyphenation used to be off here, called load-bearing: a hyphenated word sets
its fragments on two lines, and `ShapedWordBloom.ColorReveal` took the union
bounds of the range's glyph path — so a tinted wash over a broken word swept
the width of the whole line. `InkReveal` was taught to advance one wash
across a range's line fragments in order, because the verse wash below needs
exactly that; the tinted layers were not. ColorReveal paints the same
reading-order wash now, so anyone hyphenating further (the web leaf still
sets `hyphens: none` — a hyphenated word would split a per-word wash node the
old way) must bring the same per-fragment wash there first.

**And the paper masks needed the lesson twice more.** A hyphenated line breaks
inside a word, so its last offset is also the first offset of the line below,
and a selection path taken up to it spills onto that line — where it starts at
the margin. `getBounds()` unions the two and hands back a box the width of the
measure, so the paper cover for the verse *after* a hyphenated break lay over
the verse before it as well and that fragment, dimmed twice, all but vanished.
That was latent from the day hyphenation landed and it is a ragged-page bug,
not a justified one — justification only hyphenated more lines, so it surfaced
at once. `lineSelectionBounds` keeps only what is inside the line's own band.

Then the hyphen itself, which is drawn without being written: no verse's range
reaches it, so the cover that ends a hyphenated line stopped one glyph short and
left the hyphen at full ink over dimmed prose. Its advance was measured in the
leaf's own hand and added to that cover — the hyphen belongs to the word it
broke, and to the ink over it. The same figure is subtracted from the stretch in
`justifyShift`, which is dormant while the page is ragged and correct if it is
ever justified again.

### 13.6 The ink is on the word you are hearing

The reciter's timings name Arabic words, and this page prints none of them. For
a while the leaf refused to bridge that and washed by proportion — word three of
seven meant three sevenths of the characters. It is a true statement about where
the voice is, and it is not what a reader hears: the reciter says ٱلْكِتَٰبُ and
the ink is somewhere in the middle of "about which".

The link is recoverable. Every Arabic word carries its own gloss — the
interlinear crib the scrolling reader lyricizes — and the translation is a
translation of the same sentence, so the two share most of their content words.
`EnglishWordAlignment` aligns the gloss stream to the translation and returns
printed spans with their spoken Arabic owners. Inflections share a key; a small
vocabulary bridges differences such as gaze/vision, slaves/servants and
bosoms/chests. “Private parts,” “head covers” and “All-Aware”/“Acquainted”
remain whole meanings. The vocabulary also covers irregular verbs, divine
titles and transliterated names. A printed compound joins only when the gloss
names that single meaning: “Accepting of repentance” can name one Tawwab,
while “acceptor” and “of repentance” remain separate when Arabic says two
words. Rahman and Rahim retain distinct owners when both occur.

Three rules make it usable:

- **One continuous forward wash, with no skipped words.** Published translation
  uses readable pacing for the smallest reordered phrases. Reliable content
  anchors define Arabic intervals; crossing intervals merge until they close.
  Their English washes together over that phrase's voiced time. A meaning can
  therefore appear later than its Arabic word. This is the user's explicit
  October 24 clarification of the earlier immediate-meaning policy. The October 25 clarification uses steady movement through connected speech,
  holding the exact reached prefix in measured quiet. Word ranges partition
  geometry without restarting velocity; already laid ink never lifts.
  Presentation distance counts visible character slots, so crossing a printed
  space consumes no audio time and the next word begins at zero reveal. The
  typeset spaces, line breaks, font size and glyph geometry stay unchanged.
  Normalized source whitespace retains the prior continuous projection.
  A later October 25 clarification gives compatible literal matches priority
  at their spoken ends, ideally 100 media milliseconds earlier. A shared
  continuous pace joins those endpoints without stopping at each word. It
  preserves the current movement through complete reordered and terminal
  residual word units; an impossible deadline is deferred rather than forcing
  a rush or changing ownership. This is presentation timing, not a new setting
  of the line or a clock calibration.
  Word-card English keeps its existing linear occurrence clock, including the
  pause before the next owner's onset; this readable policy is translation-only.
- **Boundaries sit between words.** Adjacent ranges tile the printed sentence,
  including punctuation. A missing English equivalent can own no semantic
  span. Weak grammar can join a neighboring phrase but cannot expand its
  source interval. Page cuts project the whole-verse plan without restarting it.
- **One semantic alignment and one presentation plan.** `EnglishVerseAlignments`
  retains the known Arabic owners for taps, holds and repeats. The cached
  presentation plan is shared by drawing and carried-leaf follow. It uses one
  cumulative union of all speech in a safe forward run, subtracting measured
  quiet once and freezing there without snapping to an English word. The
  first-voice and terminal fences remain. Verses containing backward source
  repeats conservatively retain their legacy occurrence policy.
  If adjacent presentation source intervals still overlap, the whole verse
  explicitly keeps the legacy occurrence bands and their complete voiced
  source union. This conservative fallback leaves ambiguous weak-clause
  attachment for a later reviewed map; it does not certify phrase timing.

Repeated content must keep its occurrence. Equal counts within a sentence pair
exact forms first, then inflected or equivalent forms in occurrence order,
including possessives; “sons” cannot steal
another “sons” later in the family list. Different forms such as “approached”
and “Approaching” stay distinct. A duplicated gloss consisting of a grammatical
prefix and one printed head is a shared phrase: 24:30's duplicated “their gaze”
assigns “vision” to Arabic word 5. Real printed repetitions stay separate.

Unmatched text still uses the guarded, interpolated forward alignment.
Translator additions cannot claim literal anchors. Existing context and
partial-gloss guards keep differently translated meanings from being dragged
onto a later literal occurrence. A unique meaning reused in English can match
within its surrounding anchors' sentence, without acquiring another clause's
word. Reflexive objects retain their named owner; an implicit noun in “evil
deeds” travels with the verified noun meaning only if no separate deed is
named in that clause. Ambiguous repeated forms, omitted meanings
and vocabulary outside the shared keys remain approximate. The published
translation therefore does not promise exact semantic timing for every word.

Verification combines annotated verse regressions, an independent literal-word
diagnostic over the live QF cache's 6,236 verses, QAC root/lemma meaning checks,
and actual Android playback.
The diagnostic is agreement on recognizable literal correspondences, not a
semantic accuracy certificate. See [ENGLISH_ALIGNMENT.md](ENGLISH_ALIGNMENT.md)
for the measured result and its limits.

Measured on 2:2 (Alafasy) with the app playing: tap "no" and the reciter starts
at 1,776 ms against لَا's 1,760; "doubt" → 2,142 against رَيْبَ's 2,140;
"guidance" → 4,989 against هُدًى's 4,970; "the Book" → 862 against ٱلْكِتَٰبُ's
860. And the wash holds nearly still for the 2.26 s the reciter spends on فِيهِ,
whose English is the three characters ", a", then crosses " guidance" in the
0.3 s of هُدًى — which is the shape of the recitation, not of the sentence.

Verses still to come wait under the same recess as the Arabic leaf's; verses
already read hold their ink; the packs are the very same `AyahInkPack`.

**And it blooms one word at a time, which is the whole point.** The scrolling
reader gives the word being said an `InkReveal` over its own glyphs, on its own
letter sweep, with the engine's own feather; the words behind it hold full ink
and draw nothing; the words ahead sit under paper. That is this app's ink. The
leaf could not copy it while it had no alignment, so it swept one continuous
front across the sentence instead — and a front crossing a paragraph is not a
word blooming, however narrow its edge is made. Two attempts at the edge width
(a line of the page, then 1.6 word-widths of the sentence) both missed for the
same reason: the shape was wrong, not the size.

Presentation ranges follow English order on the calibrated shared media clock.
The plan is built for the whole verse from its immutable alignment and timing
snapshot, then projected through the page cut. Base covers and paper material
paint each printed word from the same continuous character edge. Completed
words keep their ink when their wet material retires. First-pass glimmer uses
that presentation edge; repeat tint retains semantic owners and stays clipped
to laid ink. Range projection and word exposure endpoints are cached with the
paragraph; frames read the plan rather than solving it again. The animated edge
interpolates between exact source/printed letter anchors instead of rounding
each frame to a whole letter. Every wash retains `Tuning.washFeather`.

**Bands that abut must not reach past their boxes.** A paper cover is drawn
`PaperCoverPad` (4 dp) wider than its own line box, to catch ink that overhangs
it. That is right where a bloom covers a word with whitespace either side, as
in the scrolling reader: the reach lands on the space and nothing shows. These
bands touch, so the reach put paper over the same strip of prose twice, and an
8 dp notch of half-erased text travelled along with the voice — the shimmer at
the wash's edge. The leaf passes `coverPad = 0`; adjacent unread word covers
merge across their intervening spaces without overlapping. Band edges are also kept out of
the middle of a word (`englishBandEdge`), because two abutting covers meeting
inside a letter is a hard cut down it — the alignment's own boundaries are word
ends already, but a carried verse or one with its asides hidden is a shorter
string than the shares were measured against.

The owned ranges also give the recess its place. **A verse seeked into rises out
of the paper rather than appearing on it:** tapping the middle of a sentence
retains the continuous prefix already reached, and drawing it at full strength
on the next frame made the sentence flash on. The cover rides that prefix and
lifts over `Tuning.recessMs`, which is precisely what the Arabic leaf does with
its already-read words; the word being said never carries it, because it is
revealed by its own bloom. Measured on device: a mid-sentence tap that used to
complete in a single frame takes ~370 ms of rise.

**English follows spoken time, without Arabic letter pacing.** Each band's
clock runs from its first Arabic owner to the next band's first occurrence,
the first repeat, or the final spoken segment's end. First-pass ink
finishes before a re-say starts its tint; it does not stretch across that
repeat. As in scroll view, one continuous animation follows the spoken duration
at the playback speed, bounded by the known spoken end. Position polls never
interrupt it; transport changes re-anchor it. This includes source words reordered into
earlier English: in 24:2 the last English band keeps washing while Arabic
finishes “a group of the believers.” Pauses freeze the edge, speed changes
follow the media clock, and a carried band crosses its first fragment before
its second. Voice ownership follows that edge; the carried-page turn previews
the same clock by its existing 500 ms lead at the current playback speed.
Re-says keep their semantic word location, independently of the retained first
wash, so the voice stays on the leaf carrying the repeated phrase.
The leaf never reads `sweepProgress`, which carries the two corrections
that make the Arabic wash right and the English one wrong: the tajweed letter
map (`TajweedPacing.Curve`) and the wasl carry-in. Both are statements about
where inside an Arabic *word* the time is going. A word holding a madd spends
about half its dwell parked on one letter (`Hold.waqfShare` is 0.55, `creep`
0.08), and mid-ayah words run ~1 s: drawn on English prose that is half a second
of a sentence frozen where nobody is holding anything, then a sprint to catch
up, which is exactly what "the ink is behind the voice" looks like. The
scrolling reader's English mode refuses the same curve at the source
(`rememberInkMotions(pacing = null)`); the mushaf cannot, because one pack draws
both leaves — so the correction is refused at the *reader*, which is why the
plain clock exists. The shared pack still owns glimmer and semantic repeat
layers; neither can pass the media-driven edge.

The chapter-opening basmalah takes the same rule twice over
(`BasmalahWash.plainProgress`). Its calligraphy wash is doubly Arabic: tajweed
inside each word, and word *bands* measured off the artwork, where the kashida
gives بِسۡمِ over half the width for a half-second syllable. Laid over "In the
name of Allah, the Entirely Merciful, the Especially Merciful" that inks past
the middle of the line while the voice is still on the first word. The prose
line gets even quarters — one per word — crossed linearly, and its own feather
cap (`BasmalahWash.PLAIN_MAX_FEATHER`) so the last quarter stays untouched until
its turn.

**Which English, though, is the reader's to choose.** The leaf is set from the
published translation by default, and `Settings.englishLeafText` will set it
from the word-by-word gloss instead — the same text the scrolling reader has
always shown. The two are not the same trade. The translation reads as a book
and lines up with the recitation only through the alignment above; the gloss
reads as a crib and lines up exactly, because every Arabic word carries its own
English and there is nothing to align. Someone listening to learn the Arabic
wants the second; someone listening to follow the meaning wants the first.

The pagination follows the choice: the two texts are different lengths, so
`EnglishBook` is rebuilt when it changes and the leaves fall differently.

**A tap reads the same map backwards.** It says *where* in the sentence, and
`englishSeekWordPosition` answers with the word whose share of the sentence
covers that point — tap "the Book" and the reciter says ٱلْكِتَٰبُ. Without an
alignment it falls back to plain proportion, which is near but not exact. What
both replaced was worse than approximate: every tap restarted the verse, so a
reader who wanted the last clause of a thirty-second verse heard the whole of it
again.

**The orange repeat rides the same map.** A word the reciter goes back over is
tinted on its own English, one `ColorReveal` per word of the chain, on that
word's own repeat clock — the occurrence being spoken sweeps its orange on, the
ones before it hold theirs, and they release together when the chain completes.
That is the scrolling reader's construction unchanged. The leaf carried no
repeat while it had no alignment, for the honest reason that a repeat is a
statement about one Arabic word and there was no word here to say it of; the
alignment answers that. A repeated word takes the orange *instead of* the
first-pass wash, as it does everywhere else — running both over the same span
would wash it white and tint it at once.

The wet-ink glint stays off. It is the sheen on ink being laid this instant,
and a span of prose is too big a thing to glisten.

It does lead-turn, but only at its own cut (§13.4). The Arabic lead is measured
from the last word *printed* on the page, which is routinely mid-sentence on a
leaf that set that sentence whole; the book's own cut is the one place the leaf
really does stop mid-sentence, so that is where the lead belongs.

### 13.7 The grid

The leaf is one grid, and everything on it lands on the grid.

**Vertically**, both hands share the same frame. `MushafLeafBands` accounts
for its whole height; the text cannot spend a band twice or leave unaccounted
paper at the foot.

```
                head   gutter   well   foot   = slots
    Arabic      0.30     0.50     17     0       17.80
    English     0.30     0.50     17     0       17.80
```

Arabic balances each unchanged Madinah page over seventeen display rows.
English uses the same well for continuous prose and still paginates whole
verses into its own book. Its larger measured well enlarges the hand; the
shared seventeen-unit well does not turn the prose into seventeen Arabic rows.

**Both folios stand in the running head.** Western digits sit at the top left
and Arabic-Indic digits at the top right when both are selected, with the
chapter centred. A single script stays at the left with the chapter at the
right. Each English figure is that leaf's number in the English book, not its
source Madinah page. The number travels with the page and Customize previews
the same placement.

The old English foot protected a lower folio from the measured last line's
descenders: the original report had a 12 px overlap. With that figure moved to
the head, its 30 dp band and the 0.55-unit foot now go to type, as on Arabic.
The dial retains its 8 dp head air, and the English fit retains its 2 dp
rounding allowance. The root's reserved-footer sum matches the reading sheet;
the remembered leaf-metrics version is bumped when that frame changes so an
existing install repaginates against the new well.

Transport playback uses the English leaf's own verse keys, including carried
verses and shared chapter openings. Its printed leaf number never indexes the
Madinah catalogue to choose a chapter.

That last point is why the block is set `LineHeightStyle.Trim.Both`. Untrimmed,
a line box carries half its leading above the first ascent and half below the
last descender — and since the leading is the thing that varies from leaf to
leaf (§13.4), so did that half. Measured on device, the first line of a leaf set
at 2.00 em sat 7 dp lower than the first line of one set at 1.30 em: the head
gutter the grid promised was not the paper the reader saw. Trimmed, the block's
own edges are the ink, and the first line and the last land on the same paper on
every leaf in the book. It also makes the block's height exactly `(n − 1)`
pitches plus one line's ink, which is what the leading is solved from.

**Horizontally**, both hands use the same 10 dp inset for their folio, chapter
labels and text. English's former 5.5% side margins made its column narrower
than the Mushaf grid; it now fills the same measure as Arabic. The root's
pagination and the drawn prose subtract the same inset, and the saved-metrics
version is bumped when the width changes. The chapter ornament follows that
shared text measure.

**The chapter's panel is one line of the page, with a line's air around it.**
The band is one line's own type box, so it stands exactly as deep as a line of
the revelation; on each side of it sits about one of the page's interlines, so
the whole slot comes to around a line and a half.

Both halves are measured rather than chosen as a fraction, because a fraction
was what got it wrong. The prose block is set `Trim.Both`, so its last line
stops at the descender and contributes no trailing white of its own —
everything separating the panel from the text has to come out of the panel's
own slot. Sized as a share of the band, that came to 14 px above and 20 px
below on a page whose lines sit 27 px apart: tighter than the text it divides,
and visibly tighter on one side than the other. Built from the line's ink and
the page's interline it measures 24 px above and 29 px below against a 23–25 px
interline, and what is left is glyph slack — the line above may have no
descender, the line below may open on a capital rather than an ascender.

Half a pitch a side reads better still and is not worth its price: on a leaf of
juzʾ 30 with two chapters opening on it, it took the page's own interline from
27 px down to 20 to pay for itself, which is the rest of the page giving up its
air so the panel can have some.

The panel therefore rides the leading, and is a little deeper on an open leaf
than on a close-set one. That is right rather than a fault — the eye reads the
panel against the lines it sits *among*, not against a panel on some other leaf
it saw ten minutes ago. (Set to a fixed number of ems it was constant across the
book and a line and a half deep on a page set at one line, which read as a plate
dropped onto the paper.)

**The basmalah under it is one line.** Set at the page's own hand it takes two
on a phone measure, and a basmalah broken across a line-end is not a display
line — it is a paragraph of one sentence sitting where a heading should be. So
it is set to the measure: the hand comes down until the line fits, which is the
Latin form of §4's "a line that will not fit is made to fit", by the only lever
this script gives. It is still one size for the whole book, because the measure
does not change from leaf to leaf, and a display line set smaller than the body
is what a printed translation does with it anyway. The size is fitted in two
measured passes using fractional caret advances and subpixel rendering, so the
final line fills the column to within a pixel rather than trusting a rounded
body-size estimate. Half a pixel of slack absorbs shaping's remaining rounding.
The size follows the column width without a body-size cap. Its slot is measured
with the same style and one-line constraint as the drawing. A quarter pitch
of paper separates it from the panel, and its slot places the first prose
baseline one pitch plus that same air below the basmalah's baseline. Cache
format 36 combines this opening with the justified book and discards leaves
measured with the earlier fixed-air slot.

Everything else is unchanged: the page dial, the chapter ornament, the fore-edge
fade, and the right-to-left page turn. It is the same book — only the writing is
the reader's.

---

## What we cannot reproduce

**Kashīda.** The print fills a line by elongating strokes within words. The QCF
faces give us one glyph per word, so our only lever is scaling the whole
letterform. This is the single largest divergence from the print, and it is a
property of the font format, not of our layout.

**Page images.** Quran for Android — the reference most people compare against —
does not set type at all: its pages are images from the quran.com-images
project, so its spacing and letterforms are the calligrapher's and nothing is
computed. Fidelity like that is not available to a renderer that needs to know
where each word is, which we do, for the ink and for the tap.

---

## Sources

- [On Arabic justification, part 1 — TypoArabic, University of Reading](https://research.reading.ac.uk/typoarabic/on-arabic-justification-part-1/)
- [On Arabic Justification — Journal of Electronic Publishing](https://quod.lib.umich.edu/j/jep/3336451.0023.104/--on-arabic-justification?rgn=main;view=fulltext)
- [Kashida — Wikipedia](https://en.wikipedia.org/wiki/Kashida)
- [Uthman Taha Quran — Wikipedia](https://en.wikipedia.org/wiki/Uthman_Taha_Quran)
- [King Fahd Complex for the Printing of the Holy Quran — Wikipedia](https://en.wikipedia.org/wiki/King_Fahd_Complex_for_the_Printing_of_the_Holy_Quran)
- [Rendering Precision: Building a Digital Quran Mushaf — quranportal.io](https://quranportal.io/blog/rendering-the-quran-mushaf-digitally)
- [Page Layout API Guide — Quran Foundation](https://api-docs.quran.foundation/docs/tutorials/fonts/page-layout/)
- [quran_android credits (madani page images)](https://github.com/quran/quran_android)
