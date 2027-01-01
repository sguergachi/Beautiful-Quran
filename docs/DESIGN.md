# Design language

The design brief, in the owner's words: *one sheet of paper, calm and pure,
butter smooth.* Everything below serves that sentence.

**The metaphor is PAPER.** This is the single governing idea, and every
decision answers to it. The app is not a screen showing pages — it *is* a
sheet of paper. Nothing floats above the paper, nothing is layered on top of
it, nothing casts a shadow onto it. When something new must be said, the
paper itself changes: ink spreads across the sheet, the words settle in, and
the same sheet now carries the new message. There are no dialogs, no cards,
no trays — only paper, and ink on paper.

## The sheet

The whole app is **four flat sheets** — Bookmarks, Chapters, Reader, Settings — viewed
one at a time. Navigation glides the next sheet in from the side (a
quarter-width slide softened with a fade, 380 ms); nothing stacks, nothing
floats, nothing casts a shadow.

**The two-page book spread is disabled** in the web reader: only the single
centred page ships. A wide window keeps its reading column on the sheet grid
(maximum 40rem, centred), and the reader's top bar, text rules and More panel
share that column's 38 px rules. The rest of this section records the
disabled two-page book; its code remains in the tree, but Customize no longer
offers it and stored choices normalize to single page. **Settings is a loose sheet**, laid over the
left-hand page, as are repeat and the word viewer, from either leaf: it
comes down onto the page from above the window, a step of the grid smaller
than the page on every side, and is drawn back up off it. It is not a page
of the book and turns nothing. The paper beneath stays where it was, and
closing Settings returns to that paper. Customize carries its own preview
leaf. A control both pages would carry shows once: the page being read keeps
Settings; when Chapters faces its return page, Chapters keeps it. The book
closes from Chapters: a sweep back across it, or the strip of its fore-edge,
whose mark shows only under a
pointer, like the leaves' own.

In **Mushaf** layout the spread is the bound book itself: two facing leaves,
the odd page on the right and the next on the left (1|2 … 603|604), their
fifteen lines on one grid. They turn together — the arrow keys, a drag, or a
strip of either fore-edge whose mark shows only under a pointer; pages run
right to left, so the left edge is the way on. Chapters is then laid over the
left leaf on demand. Its facing page is quiet paper with a gilded medallion,
bilingual chapter title, kept ayah, and return link; choosing it restores the kept folio.

**One grid for the window (web, tablet and desktop spread).** Everything the
book is made of is a power of φ times one module *u*, and *u* is the largest that
fits the window. Across: desk φ, board φ⁻³, the page block's edge φ⁻⁴ + 1,
page φ⁶, and the same again mirrored. Down: desk φ, board φ⁻³, page φ⁷,
board, desk. So the window is 32.743 *u* tall or 41.889 *u* wide, whichever binds
first, and the other way the book is centred with desk to spare. The height
uses the same stable viewport as the shell, so Safari's browser bars leave
the complete book in view. The desk's margin is the page's own head and
fore-edge margin carried outward, and the
gutter's shade is φ³ wide.

**The block has its thickness.** The Quran is 604 pages, 302 leaves, and the
open book shows them as two piles, one under each page, seen as the fanned
edges of their leaves. Pages run right to left, so every leaf read is turned
over onto the right: at the first page the whole block lies on the left, at
the last on the right, and the piles trade leaves in between. Each board
carries a band wide enough for the whole block (1 *u*, plus φ⁻⁴ for the last
few leaves); what a pile does not cover shows the pastedown, the paper lining
the board. So the pages themselves never move as the piles change. On
facing leaves a pile changes only by the leaves that are turned: they leave
it as they lift and join the other as they land, and while they are in the
air they lie on neither. Nothing is added to a pile that was not turned onto
it.

**Chapters is the book's first page.** On facing leaves it stands at the
start, on the left. The page opposite presents the kept reading place with
gilding, the chapter's Arabic and English names, and the ayah. Before the
first reading it carries the book's title page. Pages run right to left, so at the start the whole block
lies on the left, under Chapters. Choosing a chapter turns exactly the leaves that come
before it onto the right, as one pile: none for the first spread, nine
tenths of the book for chapter 60, all of it for the last. Going to Chapters
turns every leaf read back onto the left, and the pile lands *as* Chapters;
leaving it, the pile lifts off with Chapters on its face. So the two piles
are always how far into the book the reader is, and nothing but a turned
leaf changes them. The place being read is kept while Chapters shows, and
the return link on the page opposite it turns back there. A pile is stiffer
and slower than a leaf: it barely curls, and the whole block takes half as long again
to turn. It turns about the middle of its own thickness, so it starts and
lands level with the pages. (Chapters used to lie at the far end, under the
whole left pile, with the reading page left showing beside it: going to it
turned the pages still to be read, and choosing the first chapter turned the
whole block.)

**The golden page.** A page is 1 : φ. Its margins run inner : head :
fore-edge : foot = 1 : φ : φ : φ² in that same module, which leaves a text
block that is itself 1 : φ — the page's own shape set inside it, nearer the
spine and the head, as a bound book sits. The furniture standing in head and
foot (controls, transport) scales with the book through `--furn` (the module
over the phone-sized chrome, floored at 0.85), so icons and labels keep their
drawn proportions on a desk-sized page while hit targets keep their floors.
The two inner margins make a
gutter of 2*u*, wider than the φ*u* fore-edge, so the pages part at the
spine. On a small window head and foot deepen to hold phone-sized furniture
(`--furn` never drops below 0.85). Inner and fore-edge never do: the text
keeps its width. (All four margins used to swell together below
a 1190px window, which kept the block golden but set a small page in margins
sized for a large one.) A Mushaf leaf is that block; recto and verso
mirror. The leaf's controls end on the block's edges and the transport is
centred under it. Chapters and Settings stand in that same block, so a leaf turned
away uncovers text where its own text stood. A scrolling chapter's column is
the block as well, as wide and as near the spine, and so is the title page.

**What the page solves for itself (web Mushaf).** In order: the type grows or
shrinks until the leaf's widest line, at minimum word spaces, fills the
block — never so far that fifteen lines would stand closer than 1.75 times
the type. Each loose line then has its *letters* widened a few percent
(6 by default; Settings → Developer offers 0, 4, 6, 8) toward a word space of
0.3 em before any space is added between words: the stand-in for the print's
elongated letters, and it adds nothing to the text. A line that fills less
than 62% of the measure is centred at an ordinary word space instead of being
justified, as the print centres a chapter's last line. On a phone, leading
is capped at 2.15 times the type and the block sits centred in the sheet.

**Justified, with even word spaces (web Mushaf).** The browser sets the
leaf in Hafs, not in the page's own face, and Hafs sets narrower than the
print — the print fills its line by elongating letters, which the app must
not imitate by adding characters to the revelation. Justifying such lines
out to the full page opened rivers three word-spaces wide. So the text block
is drawn in to its widest line set with minimum word spaces (0.22 em), and
every other line justifies to that. Type fits both the width and the height
of the reading well, shrinking when either dimension would overflow. A verse
mark remains a separate item of the line,
with a smaller share of white on both sides: 0.85 of a word join, softening
above 0.42 em. Opening leaves use a 0.22 em word space. Facing leaves keep
one type size but each its own block width: two blocks of one width matter
less than a sparse page not being all gaps. Running heads and folios follow
the full leaf grid. The head and scripture occupy separate grid rows, with
one rhythm step between them. Both leaves reserve the measured toolbar and
transport heights plus a step of air; control hit-target floors and safe-area
padding cannot intrude into the scripture. A short, wide window may draw its
measured text block below the opening medallion’s 72% width floor, so height
fitting does not reopen word-space rivers.

What remains uneven is line against line — a line the print stretched with
long letters still sets looser than a full one — and only the page faces
would close that.

**The book behaves as paper does.** A page turn is a leaf in the air: it
lifts off one page, swings over its bound edge and lies down on the other,
carrying the old spread's inner page on its face and the new one's on its
back. It furls: paper is not a board, so the free
edge is lifted first and the sheet bows behind it, then is laid flat. What it uncovers is already the new page. A single leaf (phones) is
bound at its right edge and lifts to edge-on. The cover opens the same way:
the closed book slides onto the right-hand page block and the board swings
right over the spine to lie open on the left, its inside becoming the left
half of the spread — nothing fades. The leaf and the board carry their own
shading as they stand up out of the light; nothing casts a shadow on the page
beneath. In the Paper theme the whole sheet carries a faint grain — tooth and
a few fibres at a few percent — because that theme alone is literally paper.
A turn finishes before the latest requested destination lifts; reversing
queues the return rather than snapping the leaf flat. The type is fitted
before lift and keeps its size as it lands. Reduced motion skips every turn.

This bends two rules, narrowly. *One sheet at a time* becomes two, because
they are the two a reader moves between constantly and neither is read in
sequence with the other — the rule against inventing desktop columns for
sequential facts still holds inside each page. And the gutter is shaded,
which is not elevation: nothing floats over anything, the paper itself
curves. The desk, boards and gutter are the only drawn furniture; there is
still no shadow under the book and none between sheets. The closed cover
rests centred on the desk and slides onto the right page before its hinge
opens, so the spine it turns on is the spread's own.

In **Mushaf** layout (an experimental option in developer settings) the
Reader sheet is a full-screen leaf with **no frame** — iBooks, not a gilt box.
The paper runs to the edges
and the text block is the only composed thing on it: a running head, the text
well, a chapter's title band where one opens, and a folio line of type. The
margins are a book's, not a chrome's — a single fore-edge margin plus an edge
gutter deep enough for a circled ayah mark's medallion, which inks about half
its own width past its advance and is sliced by anything narrower.

The Arabic leaf uses seventeen display rows inside each unchanged Madinah
page boundary. English uses the same full-height frame for independently
paginated prose. In both, the page number replaces the part in the running
head. Both scripts put Western digits at the left and Arabic-Indic digits at
the right, with the chapter centred between equal end columns. A single script
stays at the left and the chapter at the right. The former bottom folio band
and foot go to the text; the dial retains its own air below the last line.
Page-number script chooses Arabic-Indic, Western, or both, always quiet ink.

**The folio belongs to the leaf.** Both carry it in the running head, and it
travels with the page during a turn. The English figure counts English leaves.
Customize uses the same placement and scripts.

**The frame is shared.** Running-head labels and text use the same 10 dp inset
in both hands. Each chapter ornament follows the text block it opens. English
pagination measures that same wider column.

**Rank by role, not by taste.** Weight says what a thing is for, so the app
keeps one ladder of ink weights (`QuranInk`) and everything hangs off a rung of
it. The revelation is `scripture`, the darkest mark on the page. Back / play /
forward carry real ink (`secondary`) because they are what a listener reaches
for; chapters, settings, repeat and speed recede (`quiet`) because they choose
what to hear rather than hear it. During recitation, repeat stays lit when
enabled (including a verse range), and speed stays lit away from 1×; their
defaults recede. Running head and folio are `quiet` too, never gold: at
9 sp a gold folio disappears, and gold that must carry a word uses `goldInk`
rather than being faded until it cannot be read.

The rungs are set in **APCA** lightness contrast, not a WCAG ratio, and each
one's alpha is solved separately for every theme. This is not pedantry: a WCAG
ratio scores both polarities the same, so it will happily call a night page and
a paper page equal when the night one is visibly weaker — which is exactly what
had happened. `quiet` metadata written as one alpha read at Lc 41 on cream and
Lc 16 at night, a third of the weight, and below the point where type is
legible at all. `ColorSystemTest` holds every rung to its target.

`furniture` and below are rules, grounds and icon strokes. They sit under the
floor where type stays readable, so a label must never be set in them.

**Gold is illumination, ink is furniture.** On the leaf gold means the ayah
marks, a chapter's name in its ʿunwān panel, and that panel's rules and
shamsas. The running head and folio are wayfinding, so they are ink in both
themes.

Gold is solved per theme so that it illuminates with the same strength on
cream as on Nightfall's near-black — left to one value it loses a quarter of its
presence on paper and gains it back at night. Anything drawn faintly in gold —
the panel's tooled ground above all — is still weighed against the paper it sits
on rather than given a single alpha (`paper.luminance()`), because a wash of
gold is a fraction of a colour that is itself already theme-dependent.

`goldBright` and `goldDeep` are the two ends of the gilding gradient, not
colours anything is set in. What matters for them is the *relief* between the
stops, which is held the same in every theme; their own contrast against the
paper is not a meaningful number and differs widely by design.

The running head is type alone: the leaf's folio and the chapter's
transliterated name. With both number scripts the chapter is centred; with
one it sits at the right. Arabic and English share this arrangement, each
numbering its own leaves. Transliteration, not translated meaning:
a running head is for finding a place, and the transliterated name is how the
book names chapters in Latin everywhere else. It stands off the block by
about a line's pitch.

A chapter opening carries the leaf's illumination: a chapter-seeded tooled
ground and drawn shamsas around a gold title. Developer → Chapter banner offers
Cartouche panel (the default) and Cloud collar. Their centre stays open above
and below the writing, so no rule crowds an ascender or descender. All names
share one writing line at a
size, and a long tail hangs naturally instead of lifting its word. The fixed
chapter slot, full glyphs and basmalah position are shared by the variants and
both reading languages. [The research brief](MUSHAF_BANNERS.md) records the
precedents and geometry.

The page fonts carry no space glyph, so the air between a verse's closing
letter and its circled mark is let out of that letter's own advance (0.10 em).
Printed, a mark never sits hard against the word it closes.

The rule dividing the leaf from the transport carries the reader's place in
the book: one weight end to end, with a rounded thumb a little thicker than
the rule marking where this leaf sits among the 604. A ribbon marks a place;
it does not colour in the pages behind it, so nothing fills. It answers while
pages are turned as well as while they are recited. Furniture, so never gold —
a line drawn along the paper's edge rather than a bar with a handle.

That rule also drives. A leaf carries no ayah rail and no bottom bar, so
without it the only way to page 400 is 393 swipes. There are two things a
reader ever wants from it: *a chapter*, which is most of the book away and
wants one stroke, and *this leaf or the one beside it*, which wants a
fingertip. So the dial has two tiers — chapters, and the leaves inside one
chapter — and the whole design is how the reader moves between them.

The tier is not a reading of how fast the hand happens to be moving. It was,
once, and the cost was plain: the reader had to keep moving fast to stay at
chapters, and could not slow down to look at where they had got to without the
ground changing underneath them. Speed sets nothing now. The tier is something
the reader *does* — they hold still, and it opens.

**Chapters is the default, at any speed.** A hand anywhere on the rule opens it
into the comb of chapter openings, and that comb is nailed to the rule: leaf 1
at the right end, leaf 604 at the left, the whole book laid across the measure
and not moving. So all the way left really is the back of the book and all the
way right is al-Fātiḥah, in one stroke, on any phone width. A comb carried
along under the thumb instead was tried and is wrong twice over: it slides off
its own measure, leaving the last chapter stranded mid-rule with bare line
beyond it and no way to tell the end of the book from the end of the comb; and
after the first stroke that ran past an end, neither end means anything any
more.

The comb is cancellable by the same grammar that backs out of its magnified
trough: pull upward off the rule and a click confirms that it folds away
without turning the leaf.
One pull spends one tier only. A pull out of the leaf trough returns to the
chapter comb; the hand must return to the rule before another upward pull can
cancel that comb. Letting go chooses the chapter the bracket names; the comb's
quiet boundary still applies at lift, so a tiny thumb wobble cannot silently
choose the neighbouring chapter.

A dial release that turns to a different leaf leaves one brief way back on the
same rule: a small ink roundel grows at the old leaf's seat with a back arrow
cut out of its centre, pointing in the direction the comb would travel to
return there. It is the hairline remembering the place, not a floating undo
message. The roundel remains tappable for five seconds, then shrinks and fades
into the rule; tapping it returns to that exact leaf and consumes it.
Taking hold of the dial again also consumes it, and so does turning the leaf
by hand, because a new search supersedes the old landing. The roundel and rule
share one gesture owner: a still release
on the roundel goes back, while movement past touch slop becomes a new dial
stroke. Its generous tap target must never swallow a drag along the rule.

**What the reader has hold of at that tier is the comb itself, not a marker.**
No thumb rides the line while the comb is up — the chapter their finger is in
is drawn as a bracket, one cell of the comb, and that cell is the thing they
are steering. It carries the seat mark's weight and ink — a rounded capsule,
not a thickened hairline — because at that tier the bracket *is* the marker,
and a hairline is not something a reader can believe they have hold of. A marker riding along beside all that was a second
answer to a question the comb had already answered, and it turned the gesture
into dragging a knob past some scenery. A click of haptic marks each opening
crossed, spaced by distance and by time rather than by crossings, because at
the book's scale the openings are three points of screen apart and one tick
each is a buzz. The comb's own teeth are drawn stronger than the trough's
leaves, which looks backwards and is not: the trough's leaves are tall and
spread across a whole measure, while these are hairlines at a hundred and
fourteen to a screen, and at furniture weight they read as a smudge on the rule
rather than as marks a reader can count and aim between — which is the only
thing they are for. Weight here buys legibility at a pitch, not emphasis.

**Hold still, and the cell under your finger opens.** About 1.6 seconds at rest
— long enough to distinguish a deliberate hold from the pauses in an ordinary
scrub — and a click of haptic says so. The bracket stretches into the whole measure and
with leaves standing in it: a rounded trough where the line was. The mark does
not fatten on the way; it only stretches, and recedes from the marker's ink to
furniture's as it goes, because a measure-wide bar at a marker's weight would
read as a fill.
Each of the chapter's leaves flies from where it stood on the book's scale out
to where it stands in the trough, so the opening is a magnification the eye can
follow and not a second drawing fading in over the first. And now a seat mark
appears inside it — the marker the chapter tier did without, because here it is
the right answer: the chapter has become a measure of its own, and a mark
standing in it is the thing the reader scrubs with.

Inside the trough the mapping is **absolute to that chapter**: the right end is
its first leaf, the left end its last, and every place between names one leaf
and keeps naming it. This is the one thing the chapter tier cannot do —
accumulating means the same x means nothing in particular — and it is exactly
what aiming at a page needs. The two disagree at one instant, the click itself,
where the trough's scale would put a different leaf under a hand that has not
moved; so the difference is captured at the click and paid off underneath the
opening animation. The leaf under the thumb when the trough opens is the leaf
that was under it when the hold began.

**Three things close it, and all three are places.** Letting go — the reader
has chosen. Carrying the finger off either end of the trough's measure: the
chapter's leaves stop short of the rule's ends, and what stands beyond the last
of them at each side is the **run-out**, a hand's width of bare rule that is
nothing but the way out. Or coming off the line the finger pressed on at all —
up onto the leaf, down into the transport — which is the **stray**.

The last two are not weighted the same, and the asymmetry is the design. The
end of the measure is somewhere the reader legitimately aims: the chapter's
last leaf sits right against it, and a sweep down to that leaf overshoots. So
the run-out **resists** — crossing it starts a beat rather than firing, and
coming back inside clears the beat, which is what makes an overshoot free.
Across the rule there is nothing to aim at; the line *is* the instrument, so
leaving it counts at once, and it is read as a displacement from the press so
that a slow deliberate lift works as well as a flick. Either way the trough
collapses back into the hairline, and the same pair that let the reader out
keeps it shut until the hand is back on the line and over the measure.

**A hand can insist.** That guard is there to stop an *accident* — a finger
resting in the run-out is over no leaf, so it should not be handed a trough it
did not ask for. But it also means a reader who has just walked out and wants
straight back in gets nothing for holding, and a control whose only answer to a
held finger is silence reads as broken. So a two-second insistent hold
opens the trough from wherever the finger is, guard and all: at that length it
cannot be the tail of a stroke, and there is nothing else a motionless finger
out there could mean. Opening this way takes the line it finds as the line it
was pressed on and suspends the run-out until the hand is back over the
measure — otherwise the resistance, which is far shorter than the hold that
beat it, would take the trough back in the same breath it was given.

**Speed does not close it**, and this is the correction to an earlier rule that
said it did. Moving off at pace looked like "the reader is steering again", but
working quickly inside a long chapter is exactly what the page tier is *for*,
and a tier you fall out of by moving is a tier you have to move gingerly in.
The way out is now a place rather than a pace — and a place can be aimed at,
sat next to, and backed away from, which is why it is given the width of the
run-out instead of the edge of the glass.

The label above the finger says which tier is running, and says it in what it
counts. Its plate is a full-width band of the page's own paper, dissolving
only at the top, so the last lines of script stay covered while the words
follow the comb. In the comb it is the chapter, by number then name on one
line, joined by the same middle dot the trough uses — a reader crossing the
book at this speed is counting chapters, and the number is the thing they are
counting. The
second line is the leaf that chapter opens on, `p.` and its folio, in the
lighter ink everything subordinate takes. No verse appears there: one turning
over by hundreds between frames is noise, and worse, it invites the reader to
aim with it. In the trough the leaf itself is the target, so the label names it
the way the leaf names itself — the chapter, then `p.` and its folio — and
gives the verses standing on it a second line of their own, in that same
lighter ink. The chapter stays at the front of that, because a folio alone
would leave the reader with nothing to check it against.

The label keeps both lines' worth of paper at either tier. Opening the trough
then writes into the second line the first line was already sitting above,
instead of shoving it upward. Type over a thumb must not jump when the comb
does.

The tier machine runs on the **frame clock**, not on pointer events. A finger
that stops moving stops reporting, so an estimate fed only by events freezes at
whatever the last motion was — and since holding still is the entire gesture
that opens the trough, it would never open at all. Ticked every frame,
stillness is a real measurement of zero. Which also means the reader never has
to hunt for a threshold: coming to rest is the gesture, and coming to rest is
something a hand does without being asked.

Both tiers are read the same way: where the finger stands along the measure is
where it stands in the book, or in the chapter. Nothing accumulates, so nothing
drifts — the bracket is under the finger because the comb it is bracketing is
under the finger, and the two ends keep meaning the two ends however long the
reader works at it. On release the trough shuts, the seat mark fades back up
out of it and walks to the landed leaf's own place on the rule in one motion,
and the rule is a place-marker again.

What the hand comes off on is what the tier promised. In the trough the reader
picked a leaf and gets that leaf. In the comb they picked a chapter and get its
opening — anything else would make chapter granularity a lie about what they
were steering. Nothing commits until the hand comes off; the leaf turns on
release, never under the finger.

This does not make it a bar with a handle. At rest it is the line it always
was, byte for byte — the comb and the trough have no existence except under a
hand, and they are that same line resolved rather than a control grown on top
of it. Nor is the trough the progress fill this rule has always refused: it
does not run from an end of the rule, it does not grow with progress, and it
is not there at all until a reader holds still. It is one cell of the comb,
and then that cell magnified — the only way to say *you are inside this
chapter now* to a reader whose own finger is covering the line. Above the
thumb the leaf it will land on is named in type alone — the chapter, and its
verses once the trough is open — with no capsule and no ground: ink on paper,
not a float. The leaf's own folio names a page too, and the two would argue
in the same band, so the folio stands down for as long as the scrub lasts.
During recitation the thumb has receded almost to nothing; a press brings it
straight back, because on a leaf this is the only wayfinding there is and a
control you cannot see is not a control.

The thumb's travel stops short of the paper's edge at both ends while the line
runs the full measure. That inset is not for looks: both ends of this rule lie
inside the system's own back-gesture strip, and a thumb parked there is a thumb
the OS takes the press for — the first leaf and the last would be the two you
could not grab.

Both fore-edges are feathered into the paper, always — solid at the very edge
and gone by the time the measure begins. The band is exactly the paper outside
the text: the margin and the mark gutter, not a hair more. A leaf in a bound
book does not end at a cut line, it turns away from the eye; but the edge of a
page may dissolve and the revelation may not. (Tying the effect to the pager's
offset made it appear halfway through a swipe and vanish again, which reads as
a glitch rather than as the shape of a book.)

Pages 1–2 (al-Fātiḥah and the opening of al-Baqarah) sit in the middle of
the well as the print's medallion: seven rows in a circle (al-Fātiḥah's seven
lines; al-Baqarah's basmalah and six) under the title band. Each line is set
exactly as a full line of the book is — the same letter width and word
spacing — and stands as wide as that makes it, so the print's short and long
lines draw the circle rather than being stretched or squeezed into one. Every row, the band's included, stands on one pitch, the
circle's diameter over its rows, set a tenth tighter than round — one
15.5 em circle for the facing pair, so both pages share it, a little airier
than a full page's leading. The circle, not the band above it, sits in the
middle of the well. All of it follows the one type size, so the shape is the
same on every screen. A full Madinah page fills the well, and any other short
leaf still hangs from the head. A swipe turns the whole leaf (running head, text, folio) the way
iBooks turns a page. Transport is a quiet line of ink on the paper *under* the
page. Reciting hides the status bar, as the scroll layout does; the leaf
reserves its top inset from `statusBarsIgnoringVisibility`, so the page holds
still as the clock goes.

QCF lines are the printed Madinah lines: one size, even
15-line leading, leftover width shared between words
(no U+0020).
Horizontal swipe turns the 604 Madinah pages; the outer stack no longer
steals that gesture. The ayah rail is scroll-only. A chapter-list tap opens
the reader on that chapter's first page. Scroll layout keeps the original
vertical verse sheet.

Hard rules:

- **No borders, no dividers, no cards, no elevation.** Hierarchy comes from
  spacing, size, and ink strength (text alpha) only.
- **Nothing floats.** No FABs, no snackbars, no modal sheets, no dialogs.
  Anything that would traditionally float becomes a line *in* the page
  (error messages), its own sheet (Settings), or an **ink bleed** that
  turns the current sheet into the message (system prompts — see below).
  The deliberate exceptions are quiet controls hosted by the shared
  `FloatingPaperControl` (same enter / exit slide+fade and **10 dp** bottom
  inset): the reader's **return-to-ayah roundel**, and the **return pills**
  — the stack-level **Back-to** pill after a concordance jump and the
  reader's **Back to start** (see "Chapter place"). The web adds one more in
  the same dress, **Reload · new version**, when a newer build is published;
  never over the cover or during a recitation. Return pills are
  controls, not ornament: the NEXT / Open pill's opaque green wash, 44 dp
  stadium, sans `labelLarge` verb and a leading 1.6 dp chevron
  (`ReturnPill`), the destination's reference in green ink, edged with the
  search dials pane's 1 dp hairline (`outlineVariant`; web
  `--ink-rung-hairline`) so floats over the page share one edge. Never gold,
  rim, emboss or a drawn qalam on them — gold is Quranic ornament and the
  reader's ornament budget is spent (Restraint rule). The cover sheet's **floating playback control** reuses that
  same motion over the chapter list while a verse is loaded. The stack stays
  vertical — reciter, quiet green return pill, then transport — and the paper
  runs to the bottom edge of the screen. A 4 dp foot sits under the transport,
  then the phone's navigation inset, so the controls stay above the home
  gesture bar. It does not take the ornaments' 10 dp foot. One vertical rhythm when the paper stack turns between cover and reader.
- **Edges dissolve.** Scrolling content fades out at the top and bottom of
  every sheet — ink fading off the page, not content clipped by a boundary.
- **Taps have no ripple.** Touch feedback is the content's own motion
  (a word lighting, a page turning), never Material ink splash. Tap through
  `quietClickable`; an icon or short text control is a `QuietButton` (Material
  `IconButton` geometry and semantics, no ripple), never `IconButton` /
  `TextButton`. `BeautifulQuranTheme` also provides a null
  `LocalRippleConfiguration`, so a Material component that slips through
  stays quiet.

### Contextual teaching

Feature education stays with the feature it explains. It never takes the full
screen, floats in a card, or dims the whole sheet. The feature's own mark stays
visible; unused paper away from it becomes a clean royal-green vellum field.
This is an **inverse paper spotlight**: pigment covers the area
being defocused while a soft clear window remains around the live feature;
it is never a dark scrim or whole-screen opacity change. A short lesson
takes the quiet reading space beside that window. One simple geometric leader
connects lesson to mark, typography does the rest, and one quiet text action
dismisses it. `ContextualFeatureTip` is the shared primitive. Its placement is
not limited to four screen edges: the caller supplies the spotlight point plus
an angle and a fractional distance along the ray to the first paper edge.
That ray locates the lesson body in unused space and becomes the shader, blur,
and interaction axis. Cardinal directions are ordinary parameter values;
diagonal compositions use the same rendering path.

The first use is the bookmark-note gesture. After the first ribbon unfurls,
the reader first glides that ayah onto its reading line. **Royal green then
bleeds in from the paper edge opposite the ribbon**, holds solid across half
the physical screen from top to bottom, then tapers toward the ruby cloth as a
continuous progressive wash. The selected **02 progressive vellum** study is
the target: a stable pigment body runs into a broad nonlinear alpha veil while
the live scripture remains readable through that transition. One unbounded
diffusion profile replaces separate body and feather boundaries, so there is
no iso-opacity ridge to read as an edge. Paper fibres vary pigment absorption,
and a restrained reservoir gathers behind the lesson copy. Android 13+
draws the independently tapered pigment contours in one runtime-shader pass,
then records each visible ayah into its own GPU layer and crossfades it into a
softly blurred version only through the feather; Android 11–12 keeps a smooth
gradient fallback.
The effect never captures the virtualized list as one layer, so the real verse
and ruby ribbon remain present beneath the translucent veil. Low-amplitude,
domain-warped pigment pooling, fibre absorption, and paper tooth continue from
the body through the transition, becoming most legible in the translucent wash,
with no visible slices, bands, scallops, or drawn contour. The ribbon remains
fully exposed on its own side. The target-facing reservoir has sloping
shoulders and a more pointed apex, while the diffusion veil stays soft.
Parchment type settles partly into that feather: “Add a note —
Press and hold this ribbon,” while a compact area preserved from the spill
uses the reader theme's own paper color as its dismissal button at the
thumb-reachable bottom of the teaching side. An independent soft pigment
contour sits behind that paper cutout without changing the lesson reservoir or
moving its target-relative typography. It never draws a ring or separate
container around the action. Dismissal withdraws the
bleed and returns the ayah in place; no other verse or chrome leaves the reader.
Low-contrast rings breathe around the live ribbon itself—no target dot,
pointer glyph, or competing accent—and never sits at the bleed's feather.
The body-side half-plane absorbs gestures; the spotlight-side half-plane stays
attached to the feature below. For the bookmark lesson, a vertical drag there
dismisses the lesson and continues scrolling the paper. Holding the live ribbon
opens its note editor and completes the lesson; a short tap cannot accidentally
remove the bookmark while the lesson is teaching that hold.

The ayah rail is the second use. On the first settled chapter opening, its live
collapsed stack stays clear at the selected edge while the same vellum occupies
the unused opposite paper. “Find any ayah — Tap, or drag up and down on this rail” sits
across from the spotlight. A tap blooms the existing scrub wheel; a vertical drag
blooms it while selecting an ayah. Either dismisses the lesson. A horizontal edge
swipe stays available to Back; an ordinary page drag or **Got it** also puts the
lesson away. It never opens over active recitation,
chapter-flight motion, or before the initial reading position has settled.

The guide system remains disabled by default while this language is being
refined. Settings → Developer → **Contextual feature guides** enables and
rearms every lesson for its next eligible moment. **Replay feature guides**
provides an explicit reset while also enabling the gate; lessons then appear
on the next chapter opening or newly added bookmark. Neither control touches
bookmarks or notes, and leaving developer mode disables guide presentation
again.
The ten visual studies and selected 02 target live in
`docs/design-studies/contextual-guide/`.
Implementation rules and the required live-target verification checklist live
in [CONTEXTUAL_GUIDES.md](CONTEXTUAL_GUIDES.md).

> **Fixed 2026-07-24: the repeat picker.** It used to be the one live violation
> of the two rules above — a stock `androidx.compose.ui.window.Dialog` with a
> `Surface`, `RadioButton`s and `TextButton`s. It is now
> `ui/reader/RepeatSheet.kt`, hosted by `ReaderScreen` inside the shared
> `InkRevealOverlay`: ink bleeds from the player bar's repeat control and the
> reader sheet becomes the question. Selection is the ink-brush circle plus ink
> strength, Done is one quiet text line, and the margins dismiss. The ayah
> wheels are the same `SearchDialWheel` the cover sheet's search uses — a
> compact centred block, so a range reads as one phrase — and they unfold
> **directly under the choice that asked for them**, pushing the rest of the
> list down, so the numbers belong to that line rather than trailing the sheet.
> Neither dial carries a caption: each writes itself out **on the reading line**,
> so it reads straight across — "67 to 120", and "5 to 9" beside the distance
> that produced it.
>
> Those two dials are not the same instrument, because the reader does not
> arrive with the same knowledge. For a range they have both ayah numbers, so
> both figures are wheels. For "from this ayah" they have *a distance* — "about
> four ayahs on" — and specifically **not** the ayah numbers, so the sides
> swap roles: the **dial on the right takes the distance**, and the **label on
> the left is derived** — the whole range it lands on, "5 to 9", written in the
> same grammar the range dial above it uses and moving as the wheel turns. The
> label leads because it is the answer being checked; the wheel follows because
> it is the question being asked. Asking for what the reader can know and
> writing out what they cannot is the whole design of that line. One word,
> **"ayahs"**, sits over the dial to name what it counts — the only column
> heading left on the sheet, and it earns its place because that wheel is the
> one figure the reading line does not explain. The label's column is measured
> from the widest range *that surah* can spell out, so the dial never shifts as
> the figures gain a digit, and a fifteen-ayah surah never reserves room for
> "286 to 286".
>
> Nothing is drawn under the wheel: no band, no plate, no wash. The reading line
> is the row the numbers fade *towards* — rows dissolve into the sheet as they
> leave the centre, and the centred figure holds full ink in the accent while
> its neighbours sit faint. That is the same "hierarchy from ink and spacing
> only" rule the rest of the page obeys, and it is what keeps the dial part of
> the paper instead of a control resting on it. For that dissolve to work,
> `SearchDialWheel` takes the paper it is standing on as `fadeColor`: this sheet
> is painted in `background`, and fading to `surface` here turned the wheel's
> own dissolve into a visible plate over its top and bottom rows.

### The selection marks (`ui/theme/BrushMarks.kt`, `ui/theme/InkSpot.kt`)

Material's radio buttons, checkboxes and segmented containers are all forbidden
above, so the app draws its own marks. They live in one place and **any surface
may use them** — they are not Settings-only, which is where they started.

| Use | Component |
|---|---|
| Pick one of a few short options, side by side | `InkCircledChoiceRow` |
| Pick one of several longer options, stacked | `InkCircledChoiceColumn` |
| On / off | `InkCheck` — an empty ring that a brush check paints into |
| One of a list whose rows lead with a picture (Reciters leaf) | `Modifier.inkBlockWash` — the row, and all it unfolds, ruled across the page |
| One of a stacked list of rows (reciter, theme, display…) | `SelectRow` → `InkNuqta` — a qalam-cut Arabic dot whose wet ink spreads to its outline (web: `PaperChoiceList`) |
| Circle something that is *not* a plain text choice | `rememberInkBrushCircle` + `Modifier.inkBrushCircleTarget` / `Modifier.inkBrushCircleMark` |
| A short tool or icon strip | `InkSpotChoiceRow` / `InkSpotChoice` — circular vellum ink-drop. Effect alone: `Modifier.inkSpotHighlight` |
| Raw geometry (custom canvases) | `inkBrushCirclePath`, `inkBrushCheckPath` |
| Touch feedback on a pick / toggle | `View.paperSelectHaptic()`, `View.paperToggleHaptic(turningOn)` |

The ink-spot is a circular drop of ink on vellum: a round pooled
centre, a fibre rim, and a capillary halo that fades before the box
edge so nothing clips. It spreads in 170 ms. `fillBox` lays a **pale even gold rounded-rect
wash** under a verse: modest corner rounding, fibre only on the rim,
no central pool, so the type stays readable. It starts at the reader's
finger and wets outward across the already-full verse silhouette with a
soft, fibre-wandered capillary front — it must never zoom from the block's
centre. The pigment settles to its full strength as the front passes;
unmarking draws it back to the unmarking tap. Neighbouring soaks keep a paper gutter.
Recitation wash punches through the blot (unread words fade into the
stain) instead of painting a cream hole of page paper over it. On
Android 13+ that GPU field *is* the stain; older platforms keep a
soft cubic blot.

Every stacked single choice, bar the pictured Reciters leaf, leads with a calligraphic **nuqta**, never a round
radio or a geometric diamond. Its four sides bow slightly like a full-width
qalam impression. Selection is **one drop of ink**, never stacked rings or a
fill-then-darken sequence: the pen lands slightly off centre, the drop runs out
quickly and creeps slowly into the corners (`1 − (1 − t)^k`), and it runs
further along some fibres than others, so its edge is ragged until it meets
the outline. Density is spatial, not a global fade: the landing point deepens
first, a dense core soaks outward behind a pale running front, and the front
ends in a feathered wet fringe. The outline stains only where the ink has
reached it, with the same density as the ink beside it. Letting go lifts the
pigment as a whole (accelerating); the spread never runs backwards.
`InkNuqtaTest` locks this: the drop only grows, is ragged mid-spread and whole
at the settle, is densest where it landed (no ring), and ends solid over the
whole cut.

Every number of the nuqta — its cut (size, side bow, outline weight and ink),
the spread and lift clocks, the drop (landing point, reach, fibre runs, edge
grain, paper seed) and the ink (landing and soaked density, soak lag, wet
fringe) — lives in `NuqtaParams` (web: `NuqtaParams` in
`kit/nuqta.ts`, flattened to the same keys). The **Component kit** (below)
slides all of them live across the Settings and Customize sheets (via
`LocalNuqtaParams` / `NuqtaParamsContext`), and its Copy / Paste text moves
between platforms (web still tunes it inline in Settings → Developer). Ship a tuning by editing the defaults on both
platforms and bumping `SHIPPED_NUQTA_REVISION`.

The circle is a filled calligraphic stroke on an oval centreline: it overshoots
its own join at both ends and bows outward on entry / inward on exit, so the tips
cross like a real hand's loop instead of closing into a ring. Pressure varies
along the stroke (`attack`, `releaseStart`, `bodyAmp`), and it **paints itself**
over `paintMs` rather than appearing.

`BrushCircleParams` / `BrushCheckParams` carry the knobs. Callers that don't care
get the shipped baseline by default; only the Component kit passes its own, and
`SHIPPED_BRUSH_REVISION` / `SHIPPED_CHECK_REVISION` force it to reseed when a
baseline changes.

**Style Kit** (Settings → Developer → Style Kit, Android;
`ui/settings/StyleKitScreen.kt`) has four persistent text tabs: Typography,
Banners, Ink and Tools. A short ink underline and selected semantics identify
the active tab. The compact header uses the theme's strong ink explicitly,
including on Royal green. Each content tab owns its scroll position, and
component Back returns to the Tools tab where it was left.

Typography holds the English and Scroll Arabic comparisons; Banners holds the
chapter ornament choice and a preview in either language. Their preview
summary opens labelled theme, layout and language choices that wrap at the
available width. These are local auditions, never reading preferences; Mushaf
still offers only Arabic or English. The preview scrolls with its controls so
it cannot pin the controls into a narrow strip on short screens. It uses the
reader's own sample at full ink, without Customize's faded frame or notes.
Font and banner selections keep their existing app settings. Scroll samples
use the selected Arabic face at calibrated height, with Hafs verse marks.

Ink reuses the live reader's panel and stores, expanding the dial well to fill
its tab instead of nesting a 220 dp scroll area inside another scroll. The
playbar shortcuts remain for judging motion during recitation. Tools holds
Component kit, Ornaments Lab and the Android 13+ paper-ink study. Other developer
tools stay on Settings.

**Component kit** (Settings → Developer → Style Kit → Component kit, Android;
`ui/settings/ComponentKitScreen.kt`) is where these marks are tuned: one
component per page — nuqta, ink check, brush circle — with the mark held in a
preview that stays put while its dials scroll beneath it. Swipe sideways (or
tap the dots) for the next or previous component; the stack's page-turn swipe
is off while the kit is open, so it leaves by Back. Edits are session-only and
reach the real Settings / Customize controls live. A new tunable component
earns a page here: add a `KitComponent`, a preview and its dials.

**The two platforms are locked to each other by test, not by good intentions.**
`BrushMarksTest` pins all 16 circle knobs, all 15 check knobs and both shipped
revisions to the exact values `web/src/ui/kit/__tests__/brushMark.test.ts` and
`brushCheck.test.ts` pin. Changing a baseline value fails on both sides until
both are changed — which is the point. Retuning is a two-file job, always.

The geometry is split the way `OrnamentGenerator` splits its ornaments: the pure
half (`inkBrushCircleOutline` / `inkBrushCheckOutline`) returns a `BrushOutline`
— the two edges of the filled ribbon as plain `Offset` lists — and `toPath()` is
the only Android-bound step, holding no logic. That is what makes the marks
JVM-testable at all: `androidx.compose.ui.graphics.Path` wraps
`android.graphics.Path`, which is stubbed in unit tests.

Because the mark is derived from each child's own measured bounds rather than the
container's, the same code loops a word in a `Row` and a stacked choice in a
`Column`. That is also why neither container stretches its children to the full
sheet width: `InkCircledChoiceColumn` sets every line to the measured width of
its longest label, so each mark in the stack shares one width and keeps a
hand-drawn ~4:1 loop. Stretched to the sheet, the same stroke came out 10:1 — two
parallel rules with caps, a lozenge rather than a loop. The width is *measured*
from the label text rather than taken from the column's intrinsics so that
`expanded` — the slot each choice can unfold beneath itself, and which is free to
be wider than the labels — can never change the size of the circle.

### Turning the sheet

Sheets turn with a horizontal swipe, handled by one stack-level detector
(`paperStackDrag` in `MainActivity.kt`). A finger stroke is never perfectly
flat, so the detector and the sheets' own vertical scrolling share the
gesture by these rules:

- **The dominant axis wins, decided early.** The moment total travel crosses
  the system touch slop — the same distance at which a scrolling list locks —
  the gesture commits to one axis: horizontal (with a slight vertical bias,
  `|dx| > |dy| × 1.1`, since reading is the primary activity) turns the
  page; otherwise the sheet's content scrolls. Deciding any later means
  vertical scroll claims nearly every swipe and page turns feel dead.
- **Children claim first.** The detector watches the Main pointer pass and
  backs off the instant a child control consumes the gesture, so sliders and
  scrolling lists keep working inside a sheet. A second contact also cancels
  an in-flight sheet pull, so a staggered pinch can never become a page fling.
  A gesture that opened vertical over a static area can still become a page
  turn on a clear, sustained horizontal pull.
- **A short pull resistance** (~14 dp, capped at 4% of the sheet width)
  is subtracted from the drag so the sheet leans before it travels — paper
  has weight — but the sheet starts following the finger almost immediately.
- **One turn per gesture.** Releasing past 15% of the width, or flinging at
  0.30 screen-widths/s, commits the turn; a gesture never advances more than
  one sheet.
- **An open chapter holds on.** Leaving the reader takes a deliberate pull so a
  stray brush while reading never loses the page. The sheet is elastic: it
  follows only part of the finger's travel at first, gives way, and is back
  under the finger further on. Anything short of a turn springs back, and so
  does flinging any sheet back against its own pull. Settings gives way a little
  sooner than Chapters:

  | Pull from an open chapter | to Chapters | to Settings |
  |---|---|---|
  | Turns on release past | 28% of width | 23% |
  | A fling turns, speed (widths/s) and least pull | 1.2, 12% | 1.0, 10% |
  | Follows at first, back under the finger by | 25%, 40% of width | 30%, 34% |

  Android only: the web reader keeps the light feel. Turning *into* the reader
  stays light. `StackPull.kt` holds all three feels and is where swipe eagerness
  is tuned.

Vertical chapter boundaries in the reader are soft stops too. A scroll or
fling may arrive at the opening header or next-chapter footer, but it never
turns that leftover motion into a chapter jump. The reader must begin a fresh
pull from the boundary (or tap its explicit control) to change chapters. Pull
progress follows the finger in both directions, remains cancellable even after
filling completely, and commits only when released while still fully filled.

On release, the next opening carries its exact footer geometry into the header
in 480 ms. It has one paint owner throughout: the footer yields immediately
to the travelling opening, and the laid-out header takes over atomically.
Crossfading two copies of the same ink causes an opacity dip, even with
complementary alphas. The medallion has the same size and strength at both ends.
Outgoing verses accompany the travel; incoming verses settle over 360 ms.
Previous-chapter release preserves the held pull even while content prepares,
then uses a 300 ms exit and a shared 360 ms header/verse arrival. Navigation
updates stay inside the entrance hold so they cannot trigger a second fade.

## The ink bleed

When the app must present something the system would normally raise as a
floating dialog or overlay sheet, it never floats a box. Instead **the sheet
you are already on becomes the message.** Ink bleeds outward from a point of
origin (the play control, a held word, …) as a soft-edged circle, soaking
**that sheet** (not a full-screen layer above the paper stack), and when it
settles the same surface reads as the new content. Closing opens a hole back
to whatever sat beneath — no push, no stack, no window.

While an ink bleed is entering, open, or receding, paper-stack swipes are
disabled. The gesture gate follows the overlay's rendered lifetime rather than
only its requested visibility, so a page cannot turn underneath a closing wash.

The shared composable is `InkRevealOverlay` (`ui/theme/InkReveal.kt`). Surfaces
that use it today / by design:

| Surface | Origin | What settles after the bloom |
|---|---|---|
| Repeat range | Player-bar repeat control | The repeat-mode / range question |
| [Root Word Viewer](ROOT_VIEWER.md) | Long-pressed word | Root, form, and concordance for that word |
| [Tafsir](ANNOTATIONS.md#tafsir) | Tapped commentary under a verse | That verse and all one scholar says of it, with the verses either side |
| [Timings Lab](TIMINGS_LAB.md) | Long-pressed word (developer mode only) | The timing workbench |
| Ornaments Lab | Settings → Developer (developer mode only) | The procedural ornament generator workbench — explore/design/save seeds |
| [Share Send page](SHARE.md) | Share host / gather mode (not on player bar) | Ordered selection + text/image share (video later) |

The spreading ink *is* the paper metaphor here, not a tap ripple (taps still
never ripple — see Motion). Media-session playback controls do **not** need
`POST_NOTIFICATIONS` (Android exempts media sessions), so play never raises a
permission bleed.

## Ink

The word-by-word follow-along experience is the core value of the app. This is
not ornamental polish; it is the product. Every reading mode that follows
recitation must preserve a timed, animated word-by-word ink transition. A
renderer may change how it implements that transition to protect Arabic
shaping, glyph quality, or performance, but it may not degrade the experience
to static highlighting, whole-ayah highlighting, background blocks, or a
non-animated state change.

Highlighting is carried by **the letters themselves** — the Apple Music
lyrics treatment, never a background block:

| State | Ink |
|---|---|
| Plain (no recitation) | 100 % |
| Upcoming (in the active ayah) | 30 % (45 % on Nightfall) |
| **Active (being recited)** | letters ink in one by one (below) |
| Recited | settles to 80 % over 450 ms |
| Non-active ayahs during playback | Scroll: word-level Upcoming ink. Mushaf: earlier visible verses keep full ink; later verses wait under Upcoming paper. |
| Ayah number mark (`﴿N﴾`) | Upcoming ink while the verse is recessed; fades to full over 520 ms when that verse is in focus (gloss, English, and Arabic-only) |

The active word doesn't switch on — it is *written*: a soft alpha band
sweeps across the glyphs (right-to-left for Arabic, left-to-right for the
English lyric), each letter fading from 35 % to full ink as the band passes.
The sweep is timed to the word's own timing segment — exactly the span the
reciter dwells on it, corrected for playback speed — so the last letter
finishes as the voice moves on. It is drawn as a one-word offscreen mask
whose progress is read only at draw time; nothing recomposes per frame
(`Modifier.letterFadeIn` in `ui/theme/Fade.kt`).

If a specialized scripture renderer cannot safely use the per-letter mask
because it harms glyph outlines or mark placement, the fallback is still an
animated word-timed ink fade from upcoming ink to full ink. The fallback must
remain synchronized to the current word's timing segment and must be treated as
a temporary renderer-specific compromise, not a relaxation of the product
principle.

While reciting, the top bar, reciter name, and default repeat/speed controls
recede over ~520 ms (Material ease-in-out): scroll/web chrome fades to 8 %,
and mushaf secondary controls to 5 %. Enabled repeat (one verse, chapter, or
range) and speed other than 1× stay fully lit and tappable alongside
play/pause and rewind/forward. Pause, and the chrome breathes back. Non-active
Scroll verses, their secondary text and verse marks recess to upcoming ink
over the same 520 ms and easing as the controls: the page at rest when play
begins eases back under its paper cover on that clock, while a verse that has
only ever waited, or mounts during playback, keeps the Upcoming floor from its
first frame. The verse giving up the lyric line, already recited, fades back
more slowly, over 850 ms (`InkEngine.INK_DEPARTURE_MS`): the same pace as
read ink dissolving on a rewind, since it is the same effect, so the finished
verse lingers as the next begins.
Mushaf keeps earlier verses inked on the current page as the wash advances, in
both Arabic and English.

In Mushaf, the reciter name and its chevron share the secondary controls'
fade to 5 % while playing and return on pause. The name cannot be tapped
while reciting, and its reserved band keeps its height throughout the fade.

Mushaf matches Scroll's transport sizes: Play/Pause is 34 dp in a 56 dp
button, previous/next are 24 dp, repeat is 22 dp, and speed is 15 sp. The
56 dp row gives the reciter line below it the same clearance as Scroll's
line above. Other playback buttons use 48 dp slots, narrowed to 40 dp below
340 dp screen width so they clear Chapters and More at the edges.

**The transport's marks** (`TransportMorphs.kt`) turn into each other on every
bar (Scroll, Mushaf, Chapters) by moving their points, never by a swap, and a
loop always lands on the picture it left from. They move on `PaperPhysics.turn`
and `lap`: watched, but still no bounce.

- **Play / Pause.** Pause's two bars close up into Play: the left becomes its
  back, the right draws in to its point. Nothing rotates. While sound is on its way the mark keeps its shape and a fine ring
  turns round it, only after 180 ms, so short waits show nothing.
- **Back / Forward.** Each tap runs the arrowheads one place along, like a
  belt: one leaves at the front, one grows in behind. Quick taps add up.
- **Repeat.** Its two arrows run once round their loop when the mode changes:
  onward for on, one or many; back the way they came for off. The "1" is
  written in and out along its own stroke, and the ink takes its colour on the way.
- **Speed.** Figures both speeds share slide to their new places; the rest roll
  through, up when it gets faster and down when it slows.

The reciter name carries a small disclosure chevron. On Scroll's pinned bar
(reader and cover) the chevron points up: tapping the name raises the bar's
paper over the verses, at most half the screen tall, with the favourite voices
as nuqta rows, by name as that leaf lists them, and a "Show all N reciters" link (which turns to the Reciters
leaf, and counts people as that leaf does). Under each name stand its style and
riwāya (`Murattal · Hafs`, muted), and the nuqta is cut smaller here (16 dp). This is the only place favourites are listed; Settings itself has a
single Reciters row. While open, the name reads **Close** and the arrow turns to
point down. Name and Close cross through a feathered window, drawn
entirely in the draw phase on the panel's own motion, shared with the arrow's turn:
the button keeps the wider label's width, so nothing re-measures or re-centres
per frame (layout-animated width stuttered). The window eases between the two
labels' widths, its edges feather up to 14 dp mid-swap so a long name reveals
from the middle out rather than being sheared, the labels cross with overlap
so ink never leaves the band, and the arrow rides the window's edge. At rest
the feather is off. The panel opens under a small
**RECITER** section label (main Settings' own), which marks its top. Tapping Close, Back, or choosing a voice folds the bar again (a choice
holds ~260 ms so the nuqta is seen to move). Any touch above the raised bar
folds it too: a drag still scrolls the verses or the ayah rail, while a tap
or a hold only closes it (its down is consumed, so a word under the finger is
neither played nor long-pressed). The panel itself is paper to the touch as
well: a tap on its heading, dissolve or margins never reaches the page beneath. The panel is solid paper throughout and never fades: it rises out from
behind the bar's body on `PaperPhysics` and every close (Close, Back, a choice,
an outside touch, a pull) slides it back down behind the bar a little quicker. A
24 dp dissolve at its top edge lets the page fade into it rather than being cut. The reading column keeps clearing only the bar's body, so the verses
never reflow under the opening picker; longer favourite lists scroll inside it.
The list's top and bottom edges fade into the paper (18 dp, in the paper's
own colour via `verticalFadingEdges`), so rows dissolve as they scroll out.
It is an edge fade, never a dark inner shadow. Pulling down
from the top of the list draws the whole panel down on a rubber band (the
first pull follows the finger at 55 %, stiffening toward 220 dp), sliding
behind the bar's body, never fading. The pull is a draw-only translation: a
moving layer above the list would shift the coordinates it reads the finger
in, so it would follow at barely a third and under-measure the flick. Released past 72 dp, or flicked down, it
closes on release (the button is back to the name and up arrow at once) and the
close slide carries it from where the finger left it fully behind the bar, with
one haptic tick at the line. Anything less eases back.
Mushaf's reciter name, below the transport so Play stays close to the leaf's
hairline, raises the same picker: it rises from the transport's top edge over
the dial and the leaf's foot (an overlay clipped at that edge, so it retracts
behind the transport), capped so picker plus transport stay within half the
screen (the scroll bar's cap likewise counts its measured body and the whole
panel, heading included). The leaf is never re-set for it: the English book's pagination depends
on the Mushaf's fixed bands. While reciting the name is faded and untouchable
as before, so the picker opens only at rest.

Settings → Developer → **Bottom quick settings (experimental)** replaces the
reciter name with one centered horizontal **⋯** in the same fixed band. It opens
the quick-settings menu above the transport and draws into **×** without moving
the transport. **Reciter** is a subpage beside Customize and Playback, with the
same favourite rows and catalog link; a choice settles before folding. Close or
an outside touch folds the menu, while Back steps out of a subpage first. Its
control is centred with equal space on both sides, including beside Ink Lab.
The preference persists and stays active outside developer mode; only its
switch lives there. Turning it off restores the original reciter picker.

In developer mode a quiet tuning control shares that line. Opening it replaces
the name with the Ink Lab tabs and selected controls inside the playbar; the
bar grows only by the panel's measured height, and the reading column clears
it as it does the return pill. In Mushaf layout, the same control lives in the
reserved band below the transport; it replaces the reciter name there and the
leaf gives the open panel its measured height. The same control closes the
panel.

Playback errors replace the reciter name in that same band on Scroll, Mushaf,
and the cover controls, including web. The message explains the failure and,
where retrying helps, how to resume. It uses the full band, temporarily taking
the developer tuning control's space, with equal space reserved on both sides
so the text stays centered on the page. On the cover, error dismissal sits at
the left edge opposite the session Close, keeping the full message clear of
both controls. It stays on one line, set in semibold type with
the same ink strength as its × (**Dismiss playback error**); Android sizes the
type down slightly on narrow screens rather than abbreviating the explanation.
On Android, a notice appears only when a play attempt fails, including while
buffering before audio starts. Failures from a paused, loaded stream stay in
the log, so returning to an idle app does not reveal a new playback warning.
Pausing, stopping, loading another queue, or recovering playback clears the
notice; otherwise it stays until the × is tapped. Dismissal
restores the normal band without changing playback or the selected verse;
the notice never adds a row or opens reciter settings.

## Color

Two themes, both "paper":

- **Paper**: warm sepia off-white `#FAF3E8`, ink `#1C1B18`,
  deep green `#0E5C4A` as the single interactive and current-place accent,
  muted gold `#A8831D` reserved for Quranic ornament (ayah marks, surah
  numbers, the ۞), terracotta repeat `#C25F3B`.
- **Nightfall**: warm near-black charcoal `#0C0B09`, parchment ink `#F3ECDF`,
  soft green `#88C0AC`, warmer gold `#CAA547`, deep repeat orange `#FF8948`.
  Nightfall and Royal Green each carry a **fresh-ink glint** — white gold
  `#FFF0C7` on Nightfall, `#FFF4D5` on Royal Green (less gold: its lighter
  sheet leaves little room above the page's ink): a newly read word's ink
  lands white-gold — riding the same letter sweep, never a separate motion —
  and dries back to parchment over 1 s. A glyph-shaped halo makes it feel lit
  from within at the peak, then recedes with the tint. It is not a spotlight:
  no radial field, background glow, box shadow, or clipped word rectangle. The
  developer labs show it in `GlintWhiteGold` (Nightfall's). See
  [GLIMMER.md](GLIMMER.md).
- **Royal green**: deep green `#062C24`, parchment ink `#F8F2E4`,
  soft green `#8CC6B1`, warmer gold `#D0AA4D`, the same deep repeat orange
  `#FF8948`.

Every value lives in `ui/theme/Theme.kt`; the web's copy,
`web/src/ui/theme/tokens.css`, is written from it by
`python3 tools/generate_web_tokens.py` (CI checks it), overlays included (the
ink bleed is Royal Green, or Nightfall under Royal Green, with Royal Green's
accents either way, as `contrastingOverlayColorScheme` /
`contrastingOverlayAccents`).

**Wide colour.** On a panel that composes Display P3 at 8 bits — where wide
colour costs no memory or bandwidth (`ui/theme/WideGamut.kt`) — the window
runs in wide-gamut mode (confirmed by `Window.isWideColorGamut`, re-checked on
every configuration change; any sRGB panel, F16-preferring panel or failed
request gets the exact sRGB accents) and the accents that are only ever drawn take a
purer pigment: the rubies (Paper P3(0.668, 0.089, 0.180), Nightfall
P3(0.965, 0.399, 0.436), Royal Green P3(0.966, 0.446, 0.472)) and Paper's
deep gilt `goldDeep` P3(0.471, 0.358, 0.030). Everywhere else they keep their
sRGB values exactly. Compose clips a Text's colour to sRGB, so accents that
also colour words stay sRGB until it doesn't: Paper `gold` P3(0.655, 0.513,
0.074), `goldInk` P3(0.615, 0.483, 0.055), and the dark sheets' repeat orange
P3(0.976, 0.534, 0.263) are the values to take then. Every gradient passes its stops
through `oneSpace(...)` (`ui/theme/OneSpace.kt`): Compose 1.13 hands each stop
to the framework as a colour long in its own space, and the framework throws
when they differ, so a P3 accent beside an sRGB partner (`goldBright`,
`Color.Transparent`, a scheme colour) crashed every chapter open on a Pixel
before it existed. `OneSpaceTest` fails any `Brush.*Gradient` that skips it.
A colour handed to a
shader or a framework paint goes through `setManagedColorUniform` /
`setManagedColor` (`ManagedColor.kt`), which keep its colour space; sRGB
values reach them bit-for-bit as before. Not wide, on purpose: an HDR glint,
a brighter dark gold, a more vivid green or green wash, tinted paper.

Gold never marks interaction; green never decorates. Green may identify the
reader's current place because that mark is wayfinding, not ornament. The
one exception to the first rule is the shamsa drawn while holding a verse's
`﴿N﴾` to gather it: it is that ayah mark's own illumination, so it is gilded
— deep gold warming to gold on cream, gold kindling to bright gold at night
(see [VERSE_ACTIONS.md](VERSE_ACTIONS.md)).

**Settings is its own stock of paper.** Settings and the pages behind it
(Customize, Reciters, Downloads) sit one step off the reading paper — deeper
on cream (`#F2E7D5`), lifted on the dark sheets (`#1E1C18` Nightfall,
`#0A382E` Royal green) — so a page turn shows which sheet is arriving without
any ink moving to announce it. The step is the whole signal: no motion rides
the swipe for wayfinding. The ink ladder is solved again for that stock
(`SettingsPaper` in `Theme.kt`, `.sheet[data-name='settings']` on web), since
a rung is a weight against the sheet it sits on; `ColorSystemTest` holds both.

**Ruby** `#B3122F` (paper) / `#FF6672` (nightfall) / `#FF727B` (royal green) is the one
deliberate third hue, and it belongs to saved-verse ink: the
[bookmark ribbon](#bookmark-ribbon) and recolored bars on the ayah selector
rail that show where marks fall in the chapter. It is walled off from gold
(ornament) and green (interaction) precisely so "my marks" can never be
misread as decoration or as a control — a bookmark is the reader's own ink,
not the app's.

## Type

- **Arabic**: KFGQPC HAFS Uthmanic Script — the King Fahd Complex reference
  typeface — at 30 sp base with 1.9 em leading (Uthmani diacritics need air).
  Two unmodified cuts (the KFGQPC licence forbids altering them): the
  Quran's encoded words are set in **v2.2** (`QuranTextFontFamily`, web
  `--font-quran`), because in this text U+0652 is the round zero of a silent
  letter and U+06E1 the sukun, and v1.001 draws both as the sukun head.
  Verse marks, chapter names, ornaments and ordinary Arabic (the isti'adha,
  roots, lemmas, the lexicon — where U+0652 *is* the sukun) stay in
  **v1.001** (`HafsFontFamily`, `--font-arabic`), which also carries the
  `﴿ ﴾` cups and precomposed آ that v2.2 lacks. A mark inside a run of words
  takes v1.001 in its own span. Words in ad-Duri's reading (a reciter's own, see
  ARCHITECTURE "Riwayas") take the Complex's **ad-Duri v2.0**
  (`quranTextFontFamily`), the same hand and metrics; on a Mushaf leaf it is set
  1.1 times larger, to stand as tall as the page faces.
- **English text face**: **Junicode 2.226** by Peter S. Baker (SIL OFL 1.1),
  set as Garamond — a Renaissance roman in Garamond's line, and not a Google
  font. Timeless was tried before it and removed. Bundled as a subset variable
  font built by `tools/build_junicode_fonts.py`, one cut for Android (TTF) and
  web (WOFF2); glyphs it lacks fall back glyph by glyph to EB Garamond (Android
  `CustomFallbackBuilder`, web font stack), never to a system sans. A page of it
  is tuned to measure as a page of EB Garamond, unhinted, as Android draws:
  - *Size* 0.969 of Garamond's scale (`JUNICODE_SIZE`; web `size-adjust:
    96.9%`): x-heights 0.405 / 0.418 em. Garamond's leading is kept, so the
    lines keep Garamond's pitch.
  - *Measure*: Junicode's letters set 2 % narrow of Garamond's design and its
    word space (0.244 em) 18 % wide, which made equal-length lines that read
    loose. The target is Garamond *as drawn*: the classic profile uses hinted
    whole-pixel advances, which set it ~1.5 % narrower than its design, so a
    design match still fitted 1.7 % less per leaf (764 leaves to 751). The
    bundled cut pins width 102 (italic 113) and a 0.199 em space: 753 leaves
    to 751 on a Pixel 10, lines breaking where Garamond's do.
  - *Colour* (ink per advance × x-height): Regular 400, Medium 520, SemiBold
    680, Italic 420. Titles take one step lighter.
  - *Features*, reviewed set by set (`JUNICODE_PROSE` in `Type.kt`): **ss09**
    old-style figures with a flagged 1 in prose (the default old-style 1 is a
    small-cap I — "2:I5"); labels, counts, references and verse marks stay
    lining. **cv33 = 3**, the long-tailed Q, in titles ("Beautiful Quran",
    Al-Qamar). **c2sc** true small caps with old-style figures for tracked
    capitals (`forCaps`: chapter line, section labels, ALPHA), set 1.15× so
    the 0.457 em small caps stay legible. Off: italic swashes (a flourish on
    every word end), ct/st ligatures (medieval), the runic, insular and
    abbreviation sets. On the web every rule that sets its own
    `font-feature-settings` carries `'ss09' 1` (the property replaces, not
    merges), and canvas text that cannot take features — the rail's verse
    numbers, the share card's references — stays in EB Garamond.
  - The font files are reproducible (pinned `SOURCE_DATE_EPOCH`) and their
    hashes (`JUNICODE_*_SHA`, checked by `JunicodeTypeTest`) key the English
    book cache, so a new cut is never paginated from the last one's book.
  Android Latin styles use `TextMotion.Animated` consistently: linear metrics
  and subpixel glyph placement keep advances stable under stretch overscroll
  and page transforms. Do not switch rendering modes during a gesture, which
  would reshape the text. The classic profile retains its previous rendering.
- **Display face**: Junicode, served one weight step lighter than asked
  (SemiBold by Medium's 520), with the long-tailed Q.
- **UI sans**: the system sans for Material's sans slots (see UI text below).
- **Developer comparison**: Settings → Developer → Style Kit can switch to the previous
  EB Garamond / Cormorant / system-sans profile and its original type sizes
  and leading. The English leaf measures and paginates against the selected
  book face, using whole-word justification and full-column bismillah fit.
  Each selected book face uses one font size across all English leaves;
  long verses continue onto the next leaf instead of shrinking the type.
  Customize previews and share images follow the selected profile too.
  Arabic typefaces and sizing stay the same.
- **The reader's hand**: Junicode's real *Italic* at Medium for verse notes,
  keeping the book and annotations in one family. The note's colour,
  placement and slant distinguish the reader's words. The classic developer
  profile restores Cormorant Garamond Italic and its original 16 sp / 23 sp
  settings. See [ANNOTATIONS.md](ANNOTATIONS.md).
- **English lyric mode**: Junicode regular, Garamond's 22 sp at 0.969, with 1.5 em leading.
  It is one flush-left, ragged-right inline paragraph — never a flex/flow row
  of padded word tiles. Natural font spaces, kerning, common ligatures, and
  old-style figures (flagged 1) remain intact across the 45–75-character target measure;
  the word spans exist only for karaoke paint and interaction. Web uses
  `text-wrap: pretty` as a progressive enhancement and never justifies or
  hyphenates this word-addressable text. Its trailing Hafs verse mark is about
  0.78 em. Web uses a calibrated paint lift for its browser font metrics;
  Compose shares the English prose baseline because Android reports different
  metrics for the verse ornament.
- **English verse marks**: the Western digits are explicitly the book face; the
  ornamental brackets remain Hafs, which supplies their correct cups. Arabic
  verse marks remain entirely in Hafs.
- **English gloss punctuation**: the source's own, and nothing added. No period
  closes an ayah: a sentence often runs on into the next one, and the glosses do
  not say where it ends. Capitalization never creates an inferred sentence
  boundary either. This policy never mutates the database text
  or the timing/search identity of a word.
- **Translations**: Junicode, Garamond's 17 sp at 0.969, 26 sp leading, at 66 % ink.
- **Typographer's punctuation** (`EnglishTypography.typeset`, web
  `typesetEnglish`): straight quotes and apostrophes are curled, a spaced
  hyphen becomes a spaced en dash, and a quotation the source left open at a
  verse's end is closed — unless the next verse opens by closing it. Display
  only and one character for one, so search ranges and word spans measured on
  the stored text still land; matching folds the marks back
  (`fold` / `foldEnglish`). Surah names and glosses get the curled apostrophe.
  Word-initial ʿayn marks in names such as ’Imran and ’Aad are apostrophes,
  never opening quotations. Word alignment accepts straight and curled
  apostrophes as the same character within a word.
- **Supplied words**: Sahih International's [brackets] sit at 40 % of the
  text's ink (`SUPPLIED_BRACKET_INK`); the words inside keep full ink, because
  they carry meaning.
- **Weight on dark paper** (Android): light ink on Nightfall and Royal Green
  runs 30 lighter on the variable axis (wght 370 where paper has 400) in the
  app and scroll reader (`DARK_PAPER_WEIGHT_EASE`). The measured English leaf,
  its verse figures, and its italic basmalah keep the same weights on every
  theme: changing advances would change pagination. Share images are drawn on
  cream, at paper weights. The web keeps one weight.
- **English leaf**: Junicode at the hand Garamond's leaf solves to, × 0.969
  (solved in its own metrics the two-pass fit landed 2 % smaller and a line
  longer), Garamond's 1.40 em leading divided by 0.969 so the pitch is
  Garamond's, the 1,180-character reference page and the −0.025 em squeeze.
  Classic keeps Garamond's own.
- **UI text**: the same serif at small sizes with reduced alpha, set solid —
  mixed-case labels, facts, banner names and running heads are never tracked
  past 0.02 em; only ALL-CAPS labels are letterspaced; labels never compete with scripture. One deliberate exception on
  Android: interactive UI labels that use Material's `labelLarge` — search
  section labels, "Show N more", the search dial's Open, the chapter
  Continue / Open pill — stay in the system sans. Set against the serif page
  they read as controls, not as text, and the pairing looked better than an
  all-serif scale (tried and declined in #773). Everything that is read —
  scripture, translation, names, facts, captions — stays serif. Do not "fix"
  the sans slots back to the serif.
  Settings rows and the Reciters leaf share one scale: **17 / 26**
  bodyLarge in **Medium** for names (#897 — regular read too light as a list title), **12 / 16** labelSmall for facts.
  Section labels (Settings, Customize) are tracked caps in
  `labelMedium` (13 / 17 — one step above the 12 / 16 facts they head),
  SemiBold, on the `secondary` ink rung, so they scan at a glance (#897); they
  stay below row names and never reach scripture weight. Every label sits 10 dp
  above its first row (`Section`: 32 dp above, 10 dp below). Facts under a row
  name — Reciters, Customize, Acknowledgements — are one rung
  (`muted`), and the footer version is a fact too (`labelSmall`). A leaf's
  opening sentence under its title (`LeafIntro`) is read, so it takes
  `bodyMedium` 15 / 22 in `muted`, never a 12 sp caption, and sits 2 dp under
  the title (the title's 34 sp leading already carries the air). On the Reciters
  leaf every voice names its facts on a second line — style and
  riwāya (`Murattal · Hafs`) — 12 / 16 `muted`, so all rows share one height (the
  star's 48 dp target overhangs the text block). Audio quality and source
  (`128 kbps · everyayah.com`) are for whoever opens the voice: they stand
  on its All chapters line.
  On the Reciters leaf the favourite star is a mark set 6 dp after the name
  (18 dp gold glyph), never at the right edge: the edge is the voice's
  disclosure chevron. While open, the voice's All chapters row
  stands over its chapters (see below). The player's picker sets the same style and
  riwāya under each name, beside a 16 dp nuqta.
  Acknowledgements: titles are row names (17 / 26 Medium), bodies are read
  citations (`bodyMedium` 15 / 22 `muted`). Reciters downloads (the leaf was
  the separate Download manager until #952) are **one ring** (`KeptWheel`), on
  the All chapters row that heads an open voice and on each chapter under it: how
  much is here, and the button that changes it. **The ring takes the one obvious
  next step, and no words are ever pressed.** Nothing kept: an arrow down, downloads.
  Waiting or downloading: two bars, pause. Paused or part kept: the arrow again,
  over its arc, resumes. Whole: a bin. **The bin asks in red before it deletes:**
  pressed, it and its ring turn the ribbon's ruby and the facts beside it become `Tap again to
  delete 85 MB` in the same red. The red arrives as **one drop of ink** (`RedDrop`, the
  nuqta's own drop and clock): it lands just off the can's centre, runs out ragged and
  thinning, and the can, then the ring, take the red as its front reaches them; let go,
  the red lifts as a whole. The words change at once; a tap on either deletes, and left alone it is green again
  after 4 s. Where a tap already resumes, holding the ring puts up the same red
  bin. A tick that turned into a cross was rejected: a tick says *done*, not *press
  me*, and `Tap again` in quiet grey went unread. Red is for this alone on the
  page. Text verbs beside the
  ring (`Keep · Delete`) were rejected: two controls for one thing. An arrow, never
  a play triangle, which on this page would promise sound; the closed ring alone
  says a chapter is whole. Every glyph is green at rest, because each can be
  pressed, and
  drawn with the ring's own 2 dp round-ended pen (the icon set's pause bars are
  twice the weight of its other marks); the ring is 28 dp with a 15 dp glyph and a 48 dp target. All chapters'
  line says what is kept and the recording's facts (`49 of 114 · 1.3 GB · 128 kbps
  · everyayah.com`), or the live work (`Al-Baqarah · 38% · 1 waiting`). The page's
  storage line (`17 MB stored · 0 MB cached`, `bodyMedium` with lining figures)
  is plain text at the margin, 4 dp under the leaf intro, then a bare green bin
  while anything is stored, which asks in red the same way and clears it all. No ring: nothing is gauged there,
  and at the head of the page it read as one more download.
  **A reciter stands on the page once** (`ReciterGroup`). One with several
  recordings (murattal and mujawwad, or two narrations) says them together,
  `Murattal & Mujawwad · Hafs`, and unfolds into its styles, each a row a rung down
  (`bodyMedium`) with its own ring in the portrait column, star and chevron over
  its chapters; that ring stands in for the All chapters row. The same portrait
  and name twice in a row read as a mistake. A tap on such a reciter
  chooses their starred style, else murattal, and unfolds them in the same
  motion, so the other is one tap away; once one is chosen, the tap only folds
  and unfolds, and so does the chevron always. **Picking a style folds them again**:
  the band lands on it (110 ms), then the styles close up into the reciter, whose line
  names the pick. The style in use, tapped, closes them too; a style's star, ring and
  chevron do not. Picked from below another style's open chapters, the list first
  brings the reciter back into view. Folded, its
  facts line picks out the style in use in darker ink; a folded reciter shows a gold star if any
  style has one, and the portrait's ring counts them all.
  **For everyone else a tap anywhere on the
  voice chooses it**, margins included; only the chevron opens its chapters.
  A portrait (56 dp print over a 46 dp slot, or initials) leads each voice in the nuqta's place: a bust
  printed on the sheet in the theme's ink, with no frame and no backdrop, every
  face one size and one exposure, each bust centred on the row by what shows of it
  (`tools/artwork/reciter_portraits.py`). **The chosen voice stands out by what the
  others go without**: its face is in full ink and every other is printed at 55 %,
  no portrait has a ring until something of that voice is kept, and an empty star is
  fainter on the others (22 %, not 35 %). With a full-strength
  ring and star on every row, the band was one mark among many and did not say
  *this is your reciter*. Hiding the other empty stars was rejected: starring then
  took two taps. A green play triangle says *this is
  who you will hear*. It stands right before the chosen style's own word
  (`Murattal & ▶ Mujawwad · Hafs`; unfolded, in the style's title), as tall as a
  capital and on the same baseline; it is a mark, not a button. The
  chosen voice is **ruled across the page** (`inkBlockWash`): a pale green tint
  between two green hairlines, square and straight, out to the sheet's edges.
  **Unfolded, the wash covers all of it**: the row and its chapters are one block,
  ruled off above the name and below the last chapter, so it is never in doubt whose
  chapters these are. **A reciter with several
  styles is one block too, and it contains the style in use**: unfolded, the wash runs
  from the name past the last style, every style and its chapters inside it, ruled off
  only at its top and its foot. The style in use, with its chapters, is washed once
  more inside that, between hairlines of its own, and 10 dp of the reciter's wash
  shows below the last style so that one is held as well. In the names' column a quiet italic
  `Pick recitation style`, close between the two, says that the rows under it are choices. Rejected: two
  separate bands with bare paper between (they said "chosen" twice, of two things), and
  the style's alone (the reciter left plain looked unchosen). One
  play mark only: the style's while it can be seen, else the reciter's.
  The band and the
  name's ink answer the tap in 110 ms, in place, as the old band lifts; ink
  running along the row from the finger (560 ms) felt slow. Choosing never
  stars a voice: only its star does. Rejected on the way: nuqta and portrait together (two
  leading columns), photos framed in circles, polygons and arches, a green frame
  or green print for the chosen face (too quiet), and a soft or wavy-edged
  rounded wash, which became a bubble lying on the page. Everything a voice owns
  hangs from its name's column. The right edge holds only the
  green 20 dp chevron, the same on every voice, centred on its lines: **down
  to open the chapters, up to fold them** (a sideways chevron read as a way to
  another page);
  every line keeps 12 dp clear of it. Rejected on the way: a muted 12 sp line
  with a small chevron (tucked away); Download all under the star, after the
  chevron, or alone at the right edge (each read as the row's headline
  button, or a second choice of the voice); and a header over the open
  chapters that repeated the voice's line, its own hairline and verbs. Closed, a voice is
  only its name and its facts — the list is for choosing, and a
  download line under every voice crowded it (#952, a dozen green "Download
  all 114 chapters" in a row); an All chapters row opens with the chapters, as
  their header: the first row of the fold (see *Motion*), 8 dp clear of the voice's row.
  Rejected: the line tight under the facts, where it read as one more fact of
  the voice. **Progress is a ring, never a bar** (`keptRing`):
  2 dp of page ink, 13 % all the way round and 62 % clockwise from the top to the
  share kept. Empty, part full and whole are the same ring, one width and one
  ink: 60 dp round the portrait for a voice with anything kept,
  28 dp beneath it for every chapter, so the portrait column is where progress is
  read. A gold hairline filled in thick ink that went grey when whole, on some
  voices and not others, read as three different marks. TalkBack hears the share
  with the voice (`74% downloaded`). **The wheel under a
  portrait comes out of it** (`RingCarry`): as the reciter unfolds, the portrait's ring
  fades and the All chapters wheel, ring and arrow together, slides out from underneath
  the portrait to its row; folding, it goes back under and the ring returns. Nothing of
  it shows inside the portrait's circle, and its ink comes up over the 10 dp outside
  that edge. So an open reciter's portrait has no ring, and the same share is never
  shown twice. With several styles each one's wheel comes out. It leaves with the fold
  but on `PaperPhysics.turn` (~0.4 s): on the paper's own clock it was there before it
  could be followed. Rejected: the portrait's big ring sliding down and shrinking into
  the wheel, a hoop crossing the page. A bar under every voice ran a few
  pixels from the chosen band's own rule, and one under every kept chapter was a
  page of full black bars that said only what the closed ring already did. On this leaf
  a line out to the sheet's edges means one thing, *chosen*. The one other rule stays
  between the margins, 0.75 dp of page ink at 20 %: under All chapters (or an open
  style's row), where a ledger rules off a total from its entries. A closed block keeps one
  height. Chapters hang from the names' column under their voice, one rung
  down (`bodyMedium` 15 / 22 `body`, not the 17 / 26 Medium of a voice), so
  they never read as more voices; their controls stand under the portrait, never in
  a right-edge column.
- **Product stage** (`Alpha`): the same letterspaced labelSmall whisper as a
  settings section label, sitting next to the product name on the home
  masthead and the settings colophon. Never a chip, pill, or badge with a
  fill or stroke. Gold is Quranic ornament — the stage mark is quiet ink.
- Ayah markers are typographic — gold `﴿٧﴾` ornate brackets in the Hafs
  face — not drawn ornaments.
- **A verse mark never opens a line.** It closes the verse before it; at the
  head of a line it reads as introducing the next one. English binds it with a
  narrow no-break space (the leaf and Customize already did), Arabic-only with
  Hafs' own no-break word space (same width as its space), and the glossed tile
  row carries the last word and the mark as one flow item. In the tile row the
  mark shares the Arabic line box, so its cups sit where Hafs sets them inline:
  bottoms on the word's descender line — not 20 dp lower, level with the gloss.
- **Glossed Arabic ink stands on the column rule**, like the Arabic-only line and
  the translation: the outermost tiles hang their 5 dp side air into the margin.
- **One caps label** in the chapter view — NEXT, PREVIOUS and the top bar's
  chapter line: 10 sp, in Junicode small caps, 0.22 em tracking. Lowercase is never tracked
  beyond 0.02 em.
- **The Continue / Open pill** keeps the sans `labelLarge` (see UI
  text above); its chevron's 1.6 dp stroke matches the label's stem weight.

Reference points: **Unread** (iOS RSS reader) for chrome-free typographic
lists and reading view; **Apple Music lyrics** for the word illumination and
the recede-while-playing behavior. Running-text rules follow Bringhurst's
*Elements of Typographic Style* (45–75 character measure, natural word space,
ragged-right setting, leading proportional to type size) and WCAG's text
spacing / visual-presentation guidance. The English mushaf leaf is the
exception: it is a book page and sets justified, with whole words and
TeX-style micro-typography (QURAN_TYPOGRAPHY.md §13.5).

### The scroll grid

The mushaf hangs on its line pitch (`MushafGrid`). The scrolling chapter
cannot, because Hafs, glosses and translation each carry their own leading
and pinch rescales all of them, so it hangs on a fixed 4 dp step instead:
`ui/reader/ScrollGrid.kt`. Every piece of paper between two pieces of ink is
a whole number of steps, and components take their figures from the grid,
not from local `dp` literals.

- **Three vertical rules, one axis.** Equal 38 dp margins — the ribbon's own
  strip (`BookmarkStripWidth`) on its side, matched on the rail side — so the
  text block is centred on the same axis as everything centred on the sheet:
  opening, basmalah, NEXT, the pill, the top title, the player. (A 28 dp rail
  side once centred the verses 5 dp left of all of them.) Western ink starts on
  the left rule — translation, English, the back arrow, the Western folio
  figure; Arabic ink ends on the right rule — Hafs, the More mark, the
  Arabic folio figure. The rail and ribbon live in the margins; text never
  does. Top-bar icons are *placed* onto the rules (offset, not padding), so the
  title slot stays centred; the mushaf leaf keeps its own margins.
- **Folio figures.** *Lining* figures (old-style 3, 4, 5, 7, 9 hang
  below a rule) and Hafs Arabic-Indic at 14 sp, level with them; the rule runs
  through both figures' ink centre.
- **Verse rhythm.** 16 dp pad inside each verse, 12 dp between voices within
  it (Arabic, translation, note), 56 dp verse-to-verse (48 in English-only).
- **Opening.** 40 dp head, 32 dp foot; opening to basmalah 32, basmalah to the
  first verse 40.
- **Folio.** A fixed 16 dp band (dp, not the figures' sp line box), centred in
  its verse gap: 40 dp of paper above and below in every mode — English-only
  adds 8 dp over the folio to make up its tighter verse gap.
- **Anchors, not steps.** The ribbon gutter and the 52 dp rosette belong to
  their components. The grid places them and never resizes them. The ribbon tip
  follows the verse pad (`RIBBON_TIP`), so changing the pad keeps the tip on
  the first ink line.

The web chapter hangs on the same figures (`web/src/ui/reader/scrollGrid.ts`,
1px = 1dp).

### The sheet grid

The chapter's margin is one of four. Every sheet hangs its ink on two
vertical rules, and its margin says what kind of sheet it is:

| Margin | Sheets |
|---|---|
| 28 | information: Home (its ribbon lane), Settings, Customize, Reciters, Downloads |
| 24 | reference: Bookmarks, the word viewer, the tafsir |
| 38 | the scrolling chapter |
| 10 | a Mushaf leaf, which is a printed page and keeps its own |

A margin is fixed. It does not grow with the window: a sheet wider than
640 dp centres its column and keeps the margin inside it. On the web's
one-sheet deck (phones, and any window too small to lie open as a book) the
margins were a share of the window, so Settings stood at 16 px on a 360 px
phone and 18.5 on a 412 px one beside a Home that stood at 28, and the left
edge moved as the sheets turned. They are Android's figures now
(`web/src/ui/paper/sheetGrid.ts`, held to the stylesheet by its test), and
Settings takes Android's vertical figures with them: 20 over the back
chevron, 6 to the title, 36 to the first label, 4 from a label to its rows,
8 inside a row, 56 to the colophon and 48 at the foot. The desktop book is
not on this grid; it has its own (one module, *u*, above).

### Information surfaces: learned rules

Lexicons, search results, bookmarks, and settings are quieter than scripture,
but they still need a decisive composition. "Calm" must not become faint,
empty, or ambiguous. Apply these rules before polishing individual elements:

- **Answer first.** The first viewport carries the reason the surface opened.
  A held-word view must reveal the word, root, form, and occurrence summary
  before asking the reader to scroll. Ceremony belongs to the cover and surah
  opening; an information surface earns space through comprehension.
- **One reading spine.** A centred opening may introduce the subject once;
  everything after it returns to one primary left edge, with one deliberate
  inset for owned detail. A layout with separate label, Arabic, list, and
  metadata axes makes related facts look unrelated. RTL controls Arabic
  shaping and reading order, never the page alignment: Arabic elements are
  bidi-isolated and intrinsically sized on the same content spine.
- **Proximity expresses meaning.** Space is not decoration. Use 4–8 px/dp
  inside one fact, 12–16 inside a row, 24 between related subgroups, and about
  40 between major reader questions. Avoid viewport-height gaps: they grow
  without adding meaning and push useful content below the fold. Parent gaps
  own rhythm; arbitrary child margins do not.
- **Use a small, explicit type scale.** The held subject is the only hero.
  Section titles organise, Arabic forms and chapter names carry the content,
  and labels/counts remain subordinate. Do not create a new near-equal size
  for every fact. Arabic needs generous line height for marks and optical
  checking with heavily vocalised words, not only simple test strings.
- **Quiet is still legible.** Essential explanation uses confident secondary
  ink, not several layers of muted colour plus transparency. Reserve the
  faintest ink for genuinely optional metadata. Colour keeps one meaning:
  gold is Quranic reference/ornament, green is action, and neither replaces a
  textual current, selected, or expanded state.
- **Remove implementation language.** Readers need "This root occurs 36
  times," not "Root annotated 36 times" or "five corpus analyses." Show a
  count once, where it changes understanding or predicts what an action will
  reveal. Do not repeat the current item inside a related-items list.
- **Design against the largest real record.** A five-row mock-up is not proof.
  Validate with roots spanning thousands of occurrences, tens of analyses,
  and most of the 114 chapters. Progressive disclosure limits initial work,
  keeps only one dense group open, preserves Quranic order, and always keeps
  the reader's current context in view.
- **Affordance without chrome.** A whole row may be the tap target, but its
  state still needs information scent: a compact count, disclosure mark,
  visible focus, 44 px/dp target, and content motion. No ripple, container,
  or divider is required. Nested content aligns beneath its owning label, not
  merely some number of pixels from the sheet edge.
- **Responsive means stable relationships.** Phones and wide screens share
  the same hierarchy and semantic indents. Do not invent desktop columns for
  facts that are read sequentially. Change measure, padding, and wrapping;
  do not change what belongs together.
- **Break a rule narrowly and record why.** An exception must solve a named
  reading problem, remain local, and be impossible to mistake for a reusable
  decorative habit. The root viewer's major-heading rule below anchors the eye
  above noisy reference data; it does not license borders between rows or
  around content.

Review information surfaces with real text at a narrow phone and a wide paper
sheet. Check the first-viewport content budget, repeated left edges, RTL/LTR
isolation, touch and keyboard affordances, contrast, long labels, and expanded
states. If a relationship is unclear, fix order, proximity, or alignment
before adding decoration.

### Root lexicon typography

The Root Word Viewer is an information page, not a ceremonial chapter
opening. It uses one centred held word, then one left-hand reading spine. Its
interactive measure is at most 40 rem / 640 dp and prose is at most 34 rem /
544 dp. Vertical space follows semantic proximity: 4–8 px/dp within one fact,
12–16 within a row, 24 between related subgroups, and 40 between major reader
questions. Viewport-height spacing is forbidden here; it turns tall screens
into empty stages and pushes the answer below the fold.

Arabic and English occupy separate bidi-isolated elements. The Hafs scale is
44–52 for the held word, 32 for radicals, and 24 for forms and occurrences;
English uses 24 Junicode display section headings, 17 Junicode body/actions, and
12–14 labels/metadata. Gold identifies Quran references, green identifies
actions, and neither substitutes for a textual current/open state.

The lexicon's two major headings — Occurrences and Related forms — may carry
a 1 px/dp rule at 9% parchment ink from the title to the right edge of the
content measure. It is part of the heading lockup, not a border or row
divider: it never reaches the sheet edge, never appears between rows, and
never uses gold.

Classical lexicon (Lane) is still one reading spine, never a card grid: Form
labels sit as quiet Junicode lines (Cormorant in Classic) with ~28 dp before each new Form and
~12 dp between senses inside one Form — no bullet marks. Parenthetical source
marks (`(S, K)`, `(Msb,)`), editorial tags (`(tropical:)`), and bare
`see …` cross-refs drop to ~38% ink so the English gloss can be scanned. Do
not invent sense boundaries the source never marked.

## Ornament

Traditional, geometric, and nearly invisible — ornament whispers, never
speaks. All of it is drawn procedurally (`ui/theme/Ornament.kt`), never an
image, so it is crisp at any density and nearly free to render.

- **Khatam geometry.** The medallions, seals and borders use the classical star:
  {n/k} star polygons (8/10/12/16-fold; gcd(n, k) > 1 yields the interlaced
  polygons — the khatam is {8/2}) and Hankin's polygons-in-contact method
  (rays from tile-edge midpoints at a sampled contact angle) — the same
  figures that generate star-and-cross tessellation in traditional
  tilework.
- **The generating machine.** Ornament on both the entrance cover and the
  open book is not fixed: a seeded generator
  (`ui/theme/ornament/OrnamentGenerator.kt`, mirrored line-for-line in
  `web/src/ui/theme/ornamentGenerator.ts` over an identical mulberry32
  stream) composes the geometry from that vocabulary. The cover's medallion,
  corner seals, border frieze, and leather field all grow from one random
  seed per launch. The **surah header is seeded per chapter** instead — one
  `chapterOrnamentSeed(chapterNumber, ayahCount)` grows both the rosette
  *and* the field tooled behind it (`ChapterOrnament`/`generateChapterOrnament`),
  so the header's whole ornament is this chapter's own. Chapter number
  assigns a distinct frame/interior/corner recipe and a distinct medallion
  structure across all 114 chapters; verse count varies their safe
  proportions. The same chapter always regrows the same ornament. The cover's
  border frieze is one of **five grammars grown per launch**: four geometries
  of tooled mushaf bindings — interlocking scallops with a pearl in each
  scale, a two-strand guilloche cable with pearl eyes, a nested lozenge
  chain, a khatam chain of linked eight-fold stars — and the **rumi scroll**,
  the running gold borders of Ottoman and Mamluk illuminated Qur'ans: a vine
  waves along the band, a split palmette (rumi) springs under each crest and
  ends in a beak curling back over its own body, vein down its middle,
  glide-mirrored under each trough, with a pearl between crest and rail.
  A single fixed scroll briefly replaced the five pickers (#868), which took
  away the launch-to-launch variety the pattern families exist for; the
  pickers came back around the scroll, and the Hankin star-and-cross strip
  that once completed the set was culled for good on the user's verdict —
  its open rays read as rows of typed `x` at band size. Keep border line
  work curved. The scroll remains the one fully-fixed grammar (its seed
  only nudges proportions). On the cover, the **medallion and field build
  in real time** — strokes ink themselves in along their length across
  ~3.4 s, field first, then medallion outside-in — so the illumination is
  drawn before the reader's eyes, not stamped; the **border and corner
  seals are static**, complete from the very first frame, the binding's
  tooling rather than illumination. The **surah header's rosette and field
  are likewise static** — fixed page typography, not a ceremony. One
  absolute rule, enforced everywhere this generator draws: no composition
  may read as an occult compound — star indices that decompose into
  triangles ({12/4} → hexagram) or into interlaced pentagrams
  ({10/4} → two {5/2} pentacles stacked), 6-fold seals, and 6-fold field
  tilings are all excluded by construction and guarded by tests on both
  platforms.
- **Field harmony.** Seeds choose among composed star-and-cross, octagonal
  garden and lozenge-rosette families, each with its own geometric frame and
  foliate layout. Paired contours use stronger rules; interior filigree uses
  finer hairlines. Chapters have 114 distinct structural combinations drawn
  from four frames, seven interiors and five corner treatments, with fixed
  fitting rules for narrow compartments. Details cannot cross or graze the
  frame. Reflection and
  quarter-turn balance, deliberate empty space and weight-aware repeat
  spacing keep richness composed rather than noisy. Small repeats (roughly
  eight across a phone) and delicate strokes make the field a texture. Each
  field fits an even number of complete repeats across its own width without
  stretching the motifs.
  The Lab can search each
  family. Construction, research and testable rules:
  [ORNAMENT_FIELDS.md](ORNAMENT_FIELDS.md).
- **Gilding.** Gold is never a flat color. Gilded elements (the surah
  rosette, ayah number marks, the home mark) carry a three-stop leaf
  gradient (deep bronze → bright gilt → deep bronze). The gradient's
  lighting axis follows how the phone is held — the accelerometer's roll across
  the screen's width, so landscape works — low-passed and glided per frame
  (`ui/theme/GildingTilt.kt`, one listener for the whole app), so light appears
  to catch the leaf as the phone moves in the hand: the reader's header rosette
  and top-bar medallion, the cover's gilding. It is read at draw time only. The
  sensor runs (10 Hz moving, 1 Hz once still) only while the app is started
  *and* a gilded figure is on screen, and nothing is drawn while the phone is
  steady. In battery saver or with animations off — both followed live — the
  gilding rests level; with no accelerometer at all the cover keeps its idle
  sweep. The gilding no longer brightens with page scroll. Verse-number marks
  (`gilded()`) carry the same three stops (deep → bright → deep) on a fixed
  vertical axis.
- **Embossing.** Ornament is pressed into the paper: each figure is drawn
  with a dark copy nudged to the lower-right and a light copy to the
  upper-left beneath its face — relief under a top-left light, subtle enough
  to be felt more than seen.
- **The weave.** Behind each surah opening, that chapter's own generated
  arabesque field at ~4 % ink, embossed, dissolving into the page at its
  edges — grown from the same seed as the rosette sitting on it (see "The
  generating machine" above), not a fixed pattern every chapter shares.
- **Basmalah.** Every surah except Al-Fatihah (where it *is* ayah 1) and
  At-Tawbah (which has none) opens with the basmalah as traditional Naskh
  manuscript calligraphy beneath the chapter title — ink on the page, not a
  numbered ayah and not ornament. It is its **own list item** (above ayah 1)
  so the focus engine can home, place, and return onto it the same way it
  does for any verse while the lead-in plays. The VectorDrawable
  (`basmalah_naskh`) is adapted from Wikimedia Commons File:Basmala.svg
  (Baba66, CC BY-SA 3.0). It is an InkEngine **calligraphy render path**: an
  RTL `letterFadeIn` wash advances across the SVG **on the clip's own word
  timings** — each word owns the band of artwork its glyphs cover, paced inside
  it by tajweed — so the ink reaches ٱللَّهِ as the reciter says "-llāhi" and
  settles as the closing madd of ٱلرَّحِيمِ ends, not at a fixed fraction of the
  file (`BasmalahWash`); Upcoming while another ayah is recited; Plain at rest. Starting playback from ayah 1 (or
  tapping the calligraphy) prepends Al-Fatihah 1:1 audio before the first ayah;
  word taps skip the lead-in.
- **Restraint rule:** ornament appears in exactly three places on the open
  *scroll* reader — the surah header (rosette + weave), ayah number marks, and
  the home title mark. Mushaf layout carries **one**: the ruled title band at a
  chapter's opening. No frame, no corner seals, no running-head frieze — the
  printed line and its circled ayah marks are the rest of the page, and every
  pixel the frame used to hold is text. A compact chapter rosette still opens a
  new surah in the scroll layout. Never lavish — the closed
  book is still the only place allowed to carry full binding gold. Mushaf
  **page breaks** in scroll layout are not ornament: a whisper-gold hairline
  with small page numbers (Western left, Arabic-Indic right) marks Madinah
  page boundaries in the continuous scroll — functional wayfinding only. The
  mushaf text is the QCF V2 Madinah page fonts, one word-glyph per token, with
  KFGQPC Uthmanic Hafs standing in until a page's face has loaded. The book is
  set at **one size throughout**: measured with HarfBuzz over all ~9,000 lines
  (`tools/measure_mushaf_lines.py`), a line's glyph run spans 14.1 em (p10)
  through 15.6 (p50) to 16.9 (p90), so no leaf can be sized from its own
  longest line without the hand growing and shrinking as the pages turn. The
  size comes from the median line and the well; each line is then fitted to the
  measure by its own scale (`mushafLineFill`) rather than by stretching the
  word gaps, which keeps the glyphs as large as the leaf allows instead of
  opening rivers of paper between them. Fitting the measure always wins over
  holding that scale: ink over the fore-edge is clipped, and the circled mark
  riding at a line's end is what gets sliced.

  The recess mask that dims an unrecited word reaches past its box for glyph
  overhang — right when a line shares one `Text`, wrong on the mushaf leaf
  where every word is its own node and the reach paints over its neighbours.
  Per-word callers pass `coverPad = 0`.

## The entrance

The paper metaphor begins before the first sheet: a cold start opens on the
**closed mushaf** (`ui/entrance/EntranceCover` on Android and web), and chapter
selection is what the reader finds when its cover turns. The ceremony has
three moments:

1. **Arrival.** The system splash *is* the board: the same deep-green
   leather (`CoverLeatherCenter` / `@color/cover_leather`) with no app
   icon, held on screen until Compose lays out the closed mushaf, then
   handed off with no second fade.    Cold start composes the cover first; chrome and this launch's ornament
   are pre-built in `onCreate`, and the paper stack mounts under the board
   only after two cover frames (not at splash handoff). The title and
   ornament wash start after the stack's first composition, so ViewModel
   init cannot interrupt arrival. The title uses the same pre-read bottom
   inset as the frame; loading text occupies the lower air without changing
   the title or du'a positions when readiness changes. Safe-area insets (system bars ignoring
   visibility ∪ cutout) and screen-corner radii come from
   `WindowManager.currentWindowMetrics`, so the gilt frame is correct on
   the first Compose frame and splash hands off without waiting for
   Compose's inset mirror. Fixed across themes — a bound book
   keeps its own boards (`Theme.kt`'s `Cover*` values) — framed in a
   doubled gilt rule (`MushafCoverFrame`) with the generated border
   frieze running between the rules — each side is a railed channel
   fitting a whole number of pattern periods, and its mouth tapers onto
   the corner seal's petal tip (each seal wears a four-petal ogee bezel
   whose tips aim down the band axes — no enclosing ring around the
   star; the two gilt rules are already the band's inner and outer),
   so border and corner ornaments are one continuous piece of geometry. The frame, border, and seals
   are the binding's tooling and render complete on the very first
   frame — no wash, no fade. Tooled *inside* that frame, this launch's
   generated arabesque field (whisper ink) and the generated medallion
   (`GeneratedMedallion`) with the title **القرآن الكريم** beneath it
   in the Hafs hand, leafed in gold, ink themselves onto the leather in
   real time as the ceremony arrives — the illumination, drawn before
   the reader's eyes.
   The frame's inset and corner radii are derived from the display's
   rounded corners (`WindowInsets.getRoundedCorner`, via
   `coverFrameGeometry`) so the **outer** gilt rule is concentric with
   the phone. The band stays 26 dp; only the **inner** corner radius
   changes (`outer − gap`, never below 20 dp so it does not square).
   The cover reads as cut for that screen.
2. **The isti'adha.** After a brief hold, **أعوذ بالله من الشيطان الرجيم**
   fades in as text — Arabic letter-washed onto the cover, English italic
   beneath — a quiet pause before reading begins. No audio: the du'a is
   written, not recited. The du'a holds one line: the frame is sized
   around it, so on Android the cover's type follows a large system text
   size only until the du'a fills the text measure (`coverFontScale`),
   and is held there rather than broken over the frieze on a narrow phone.
3. **The opening.** After the du'a settles, the board swings open on its
   **left** hinge — the free edge comes **toward the reader** (out of the
   screen, facing them — not into the page) and travels right→left — slower
   and heavier than a page (1150 ms vs 460 ms), with the flip stems pitched
   slightly down (`PageTurnSounds.playCoverOpen`), revealing the chapter
   list beneath. Both platforms use a negative Y rotation for the outward
   open (`rotationY(-95°)` on Android, `rotateY(-95deg)` on web) — positive
   folds the free edge into the page. Android keeps a close
   `cameraDistance` (8× density) so the free edge foreshortens toward the
   reader; a far camera flattens the swing into a 2D squash. On web the cover
   matches the paper-sheet column (`--sheet-half`), with corner ornaments
   kept square.

(The entrance is also the loading screen on both platforms: the cover is up
from the first paint while `quran.db` opens and a missing or expired word/QCF
cache refreshes. A narrow gold rule below the loading text shows determinate
request progress for the first authenticated bootstrap and a quiet travelling segment
when the provider cannot expose a total. The du'a wash and hinge open wait until the book is ready; an
offline refresh failure releases the cover only when a still-current cache can
serve the reader. A first install stays closed and retries with bounded backoff
instead of exposing blank Mushaf pages. Frame insets, corner
seals, medallion, and type are derived from the live board width × height via
a 48-unit modular grid (`coverLayout`) so ornaments stay pressed seals — not
fixed pinpricks — across phone and sheet-column boards.)

A tap anywhere (or back) skips the remaining ceremony at once, then opens as
soon as a complete current cache is ready. A fresh cache never adds a wait. The
ceremony plays only once per session (`rememberSaveable`), so
rotations and process restores land straight on the sheets. The title letter
wash runs once on arrival (both Arabic and English from the right); skip
cancels the in-flight moment without replaying it. The status bar is hidden
for the ceremony so the leather reads full-bleed, and restored when the
cover leaves. The hinge turn is the motion-rule counterpart of the bookmark
ribbon: the cover is the only other physical *object* in the app, and its
one rotation is the page-turn gesture the stack already speaks, at board
weight.

Past the cover, a word's gloss or transliteration can still be on its way
(they arrive with Quran Foundation's content sync, after the bundled Arabic).
Its line is held by a **ghost**: a short rounded rule, 62 % of the word's
width and about the gloss's x-height thick, in the `wash` rung, with a soft
band of `hairline` light (45 %) passing right to left every 2.2 s, the way
the verse reads. It fades with the verse as the gloss would, holds the
line's height so nothing moves when the words arrive, and stands still under
reduced motion (Android: animator duration scale 0; web:
`prefers-reduced-motion`). The ghost shows only while a content sync is
actually running. Offline, after a failed sync, or for a word Quran
Foundation sends no gloss for, the line stays blank at its height: nothing
is loading, so nothing may pretend to. No skeleton blocks, no grey cards:
one quiet rule per line.

## Motion

- **Light, fast, fluid.** Things leave at once, cover most of the way in a
  blink, then land on a long, very soft tail: Windows 8's curve,
  `cubic-bezier(0.1, 0.9, 0.2, 1)`. It should read as clean, precise and
  elegant, a page moved by a breath of air. **No bounce**: nothing springs,
  overshoots or wobbles into place. Android makes the curve with overdamped
  springs (`PaperPhysics`), so a movement touched mid-way turns round at the
  speed it has instead of jolting. The verse wheel, the Mushaf
  dial, the chapter pull and the reader's panels all use it, and new motion does
  too. Only the bookmark ribbon keeps gravity (below).
- Everything ≤ 400 ms except the deliberate slow moves: chrome recede
  (520 ms), chapter-opening travel (480 ms), verse ink recess (520 ms; 850 ms for the verse just recited), ayah dim (600 ms), and the
  hand-initiated ayah-jump scroll
  (≈280 ms nearby → a full **1000 ms** for a ~200-verse jump — a fast
  decelerating rush across a distance-scaled stretch of verses, truncated
  so it never waits on a surah-length trajectory).
- Motion is always a fade, a slide, or both; nothing bounces, scales, or
  spins, except the small marks that turn into each other (the header's and the
  transport's). The bookmark ribbon (below) is the nearest thing to an exception — it
  falls by its own weight, gives a little, and hangs still — the
  only physical *object* on the sheet rather than ink in it, and the only
  motion allowed a touch of whimsy.
- On the Customize sheet, a control that joins or leaves the page is not
  swapped in place: the paper opens the room first and the ink arrives into it
  (`expandVertically` from the top, then a fade), and on the way out the ink
  goes first and the paper closes after, so nothing is ever seen being crushed.
  The rows below ride the same expansion, which is what shows the reader where
  the field came from. 300 ms in, 300 ms out — fade and slide only, no scale.
  See `CustomizeReveal`.
- **A list section unfolds as one sheet** (`PaperFold`, on Reciters: a reciter's
  styles, a voice's chapters, and a style's chapters inside its reciter). One
  `PaperPhysics` clock moves one edge down the page. The rows below ride that
  edge, the wash's foot rule travels on it, and each row's ink comes up over the
  84 dp after the edge has passed, so it is never cut and never crushed. Folding
  is the same in reverse, ink first. A fold inside a fold rides the outer edge and
  keeps no time of its own; touched half-way, it turns round where it is. It
  travels only as far as the foot of the screen, so 114 chapters land as softly as
  two styles. Rejected: a tween per row, with the chapters simply appearing, which
  threw the page down in one frame. The disclosure chevron folds through a flat
  line into the other arrow.
- Auto-scroll keeps the active ayah in the upper third and yields instantly
  to the reader's hand; the return-to-ayah roundel (gilt corolla + painted
  qalam arrow) offers the way back. In the scrolling reader it points up or
  down toward the verse; on a mushaf leaf it sits above the play bar and
  points left or right toward the playing page.
- On the chapter list, when a verse is loaded (playing or paused mid-session),
  the floating playback control slides up with the same fade + vertical
  motion as the reader's return-to-ayah / Back-to ornaments
  (`FloatingPaperControl`). The stack stays vertical: the reciter, then the
  current chapter · ayah as a compact quiet-green stadium, then the transport,
  with the same 4 dp foot as `PlayerBar`, then the phone's navigation inset
  inside the paper. The controls stay above the home gesture bar. It does not
  take the ornaments' 10 dp foot. Until playback has created a session, Home
  covers the bar, which shares the reader's subtle sideways shift and scale
  underneath. After playback, a
  cover ↔ reader turn keeps the chapter bar fixed above both sheets. Turning
  from the reader to Settings carries that same bar away with the reader sheet;
  it stays mounted throughout the turn. In the scrolling reader that bar never
  carries a back arrow. Whenever the page is on any other chapter than the
  playing one (pulled into, or opened from Home), the cover's green pill naming
  the playing verse stands in the same place, centred between the reciter and
  the transport. Tapping it returns the page to the playing verse. Play, pause,
  and the verse stay as they were. A quiet × inside the pill's left end, set
  off by a divider, closes that elsewhere chapter instead: it selects the verse
  on this page in the voice, keeping whether the voice was playing, and the pill
  goes with it (user's call, 2027-01-01). The transport is the playing chapter's from
  every page: it shows that chapter's Pause or Play and acts on it, and a tap on
  a word is what starts the chapter being read. The pill goes once the page is on the voice again,
  or playback ends (user's call, 2026-12-25, replacing an edge arrow). A pulled
  chapter lands before the bar opens for it. On a Mushaf leaf the
  pill takes the reciter's line under the transport, and the name returns after
  it: nothing is set over the page (`BackToPlaying.kt`). The scroll sheet's own back
  control stays in the top bar throughout a swipe and travels with the sheet;
  recitation still recedes the top chrome. The reader's bottom clearance follows
  the pinned bar's measured body, including the return pill while that pill
  is open. On the phone web stack that same bar is drawn above the sheets;
  a desktop spread keeps the transport on the reader leaf. Landing on the chapter list expands the return
  pill into that same bar; the transport does not leave and
  come back. The chapter and ayah carry
  a right arrow:
  tapping it returns to that verse in the reader. The
  enter/exit is also tied to the paper-stack page turn: returning to chapter
  selection plays the entrance; leaving for the reader plays the exit. Outside
  the reader (on the cover or the chapter list), the pill's × inside its left
  end, past the divider, stops playback and hides the bar; there is no corner
  Close (user's call, 2027-01-01). The whole bar retains
  its chapter pill and paper while sliding a full bar-height down over 260 ms;
  only then does Home cover it. The list keeps its clearance through the exit.
  The list's soft bottom dissolve sits **just above the float** (`verticalFadingEdges` `bottomInset`), not stretched through
  it — same paper edge as the reader above its embedded `PlayerBar`.
  The scrolling reader shares that transport with Chapters.

## Current-place ribbon

The green ribbon marks the last ayah actually heard: the same `lastSurah` /
`lastAyah` target used by Home's Continue Listening row. A fresh install has no
green cloth. Leaving exposes the last-heard place beside its surah on Chapters;
returning snapshots it onto that verse for the whole new visit. Bare scrolling
leaves the ribbon behind, like opening a physical book at its marker and moving
through the pages.
On the return swipe, the chapter marker waits until its outer lane nears the
screen edge, then drops to full length as the sheet settles. The motion is armed
only by a committed reader visit, so cold display and cancelled page turns do
not perform a gratuitous flourish.

Pause is the placement gesture: once the chrome returns, green
gravity-unfurls on the actual paused media verse, the ayah rail follows it, and
that verse becomes the durable `lastAyah` used by Continue. Resume leaves the
new marker parked there. Opening an already-paused reader does not replay the
drop; it only runs after playback was heard in that visit. A completed drop
consumes its motion token, so scrolling the verse away and back shows settled
cloth instead of replaying the placement. On an unsaved verse green uses the
outer, screen-edge lane while the empty bookmark tip stays fixed in its reserved
inner lane; the two never overpaint. The ruby bookmark action owns the whole
gutter strip, so a tap on the green cloth marks or unmarks the verse too.

The verse mark is a **full ribbon**, with the same top, tail, and block-length
as a saved ruby bookmark, but 72% of its width. That quieter silhouette makes
green read as a passive place marker; it has no action of its own, and a tap on
it falls through to the ruby bookmark. When one verse owns both meanings, green keeps the
outer, screen-edge lane and ruby remains in its permanently reserved lane
toward the page. Green sits 4 dp closer to the screen edge, increasing the
paper between them without moving ruby. The ruby cloth and empty
outline never shift when green appears or disappears. Neither cloth overlays,
caps, recolors, or replaces the other. During recitation both follow the
existing chrome fade because the word wash already names the live position.

This paired-lane geometry belongs only to verse blocks in the Reader. Home's
chapter-list ruby ribbons keep their original 2 dp optical position; the shared
component must not reserve Reader gutter space on that sheet.

Chapters uses the full green swallowtail in its permanently reserved 28 dp
outer lane without shifting the chapter's number or names. Tapping that marked
chapter returns to the parked ayah. The ayah rail recolors the nearest existing
collapsed bar green rather than adding another tick; in the expanded wheel
that parked ayah is green until gold scrub focus reaches it. A bookmarked
parked ayah keeps its ruby number while its rail tick is green. Continue
Listening and green deliberately share the last verse actually heard; the
Continue pill opens that same ayah. Tapping the green-marked chapter's row opens
the chapter where it was last left (see "Chapter place"), which is the green
verse unless the reader scrolled on after hearing it.

Implementation: `ui/reader/VerseBookmarkRibbon.kt`,
`ui/reader/AyahSelectorRail.kt`, and `ui/home/HomeScreen.kt` over
`Settings.lastSurah` / `lastAyah` and `HomeUiState.continueTarget`.

## Chapter place

Every chapter remembers the verse it was last on, like a book that falls open
where it was put down. The place is whatever the reader last did there: the
verse under the reading line once the list rests on it (400 ms), the first verse
of a leaf really turned to in the Mushaf (never the leaf it merely opened on, so
a restored verse is not walked back to the top of its page), and every verse
heard. A plain open of the chapter — its row on Chapters, the search dials
without a verse — returns there. Anything that names a verse (search hits, the
Continue pill, bookmarks, the voice assistant, a concordance jump) still opens
that verse, and the next-chapter hand-offs still open at the top.

A restored open offers **Back to start**: a return pill at the page's foot,
its chevron pointing up and a quiet drawn × (its own 44 dp target) at its
end. Tapping it
returns to the very top (the chapter title and basmalah; in the Mushaf the
chapter's opening leaf). It goes on its own after **10 s** (counted from the
reader settling on screen), on the first hand scroll or page turn, on a rail
jump, on × , or when recitation starts. It never shares the foot with the
return-to-ayah roundel, the concordance Back-to line, the open verse wheel, a
note being written, or gathering. Opening at verse 1, or at a stale verse past
the chapter's end, offers nothing.

Tapping the bar's chapter name glides the scroll page to the very top and
offers **Scroll back**: the same return pill at the page's foot, its chevron
pointing down, no ×. Tapping it glides back to the exact place the tap left
(the same item and offset). It goes on its own after **10 s**, on the first
hand scroll, on a rail jump, or when recitation starts, and yields the foot
to everything Back to start yields to (and to Back to start itself). Scroll
layout only: the Mushaf's bar name is not a way to the top.
Both ways, and Back to start, are one continuous glide (`ListGlide.kt`):
never `animateScrollToItem`'s jump to near the target and short slide. Up to
eight screens are scrolled every pixel of the way; a longer trip glides the
first four, leaps the middle at full speed (where nothing can be read, and
where scrolling through would compose every verse crossed in a few frames)
and glides the last four into place. 380–730 ms, longer by the log of the
screens glided. A finger put down on the page stops it where it is. The
offer also goes when the chapter or the type size changes, or when anything
else takes the page's foot (the reader has gone elsewhere); a second tap on
the name mid-glide keeps the first place.

Implementation: `ui/reader/ChapterPlace.kt` (resolution and visibility, unit
tested), `SettingsRepository.chapterPlace` / `updateChapterPlace` (one
`chapterPlace_<id>` key per chapter; `updateListeningPosition` writes it too),
`MainActivity` `onOpenSurah`, and `BackToStartPill` / `ScrollBackPill` in
`ReaderComponents.kt`.

## Bookmark ribbon

Part of each verse block — not a floating overlay that tracks the list. The
selector answers *where do I go*; the ribbon answers *what did I mark*. The
ayah rail also carries ruby for saved verses: on the collapsed stack the
nearest existing bar is recolored (no extra mark), and on the expanded wheel
bookmarked ticks and numbers tint ruby so marks stay visible while scrubbing.
Gold still means dial focus — a bookmarked ayah under the finger is gold, not
ruby. The ribbon lives in the block's outer margin on the edge **opposite**
the ayah selector (the selector side is a setting), and both ribbon and rail
marks obey the same chrome rules: they fade with the rest of the chrome and
vanish entirely while reciting.

The wheel also carries mushaf wayfinding in the faintest ink: where a new page
opens, a tiny "p. N" label trails the tick's ayah number, fading
with focus and edge distance like every other mark on the rail. A verse that
carries more than one annotation reads them in a fixed order, by how often the
reader needs them: the page ("p. N") first, then the rubʿ al-ḥizb sign (۞),
then the juzʾ ("Juz N"), then the prostration sign (۩, the fifteen sajda
verses). The signs are the real glyphs, set in the bundled Hafs face rather
than drawn as lookalikes; the mushaf has no sign for a juzʾ, only the running
head's name, so the rail says it in words. The juzʾ is a different kind of mark from the page, so it is
set differently — letterspaced capitals ("JUZ 2") against the page's upright
lowercase ("p. 22"). The ۞ sits between them where a verse has one; where none
does (nine juzʾ open on a surah's first verse, which carries no ۞) a middle dot
holds the ۞'s place, so "p. 262 · JUZ 14" keeps the same rhythm and the two
figures never touch. They trail the verse
number as one phrase — each mark the same 6dp from the one before it, and the
first a wider 13dp off the verse number, which is the figure the rest annotate,
all measured from the ink so no glyph's own side space
makes one gap look wider, and closer than the rows are apart so a mark cannot
group with a neighbouring verse — in the same faint ink. Every one of these marks, including the page label, brightens with focus as
the verse number does — always at about four-fifths of the number's own ink, so
the aside is never louder than the figure — and turns gold on the selected
verse. The verse numbers themselves thicken toward the finger (medium far out,
semibold a few rows away, bold at the focus), and the ۞ and ۩ signs are centred
on the row by their ink so they sit at the words' x-height. While the wheel is open the page under its labels fades to
clean paper — the theme's own paper, never a dark scrim — so the small ticks,
numbers and annotations read on paper rather than across the Arabic strokes
they reach over. It holds solid about 125dp in, across the longest label, then
feathers away on a short smoothstep to nothing by 170dp, so no edge shows and
the strip is only as wide as the labels need. The rest of the page stays
fully inked: scrubbing the rail is not recitation, and nothing else on the
sheet recedes for it — only playback or a tapped word fades ink.
The fade is read only at draw. A tap anywhere off the wheel — the page,
the top bar or the player bar, the pinned one included — closes it, and so
does Back, before it would leave the reader. A surah
with fewer verses than the rail has height keeps its ladder of ticks centred
on the rail; the focal point travels along it rather than the ladder sliding
to the top or bottom.

- **Unified with the verse.** The ribbon is composed inside `AyahBlock`, so its
  height *is* the block's height (Arabic, gloss, and translation together). It
  cannot drift, lag, or sit mid-block — the tip begins 24 dp below the block
  edge, aligned with that verse's first line of ink, left or right.
- **Every verse carries a tip; a saved verse carries the whole ribbon.** An
  idle verse shows only the short, opaque playback-ink outlined swallowtail
  **tip** beside the first line — the same monochrome ink as the play button,
  but empty so
  ruby fill remains exclusive to saved verses. (On wide web windows with a hovering pointer, that tip stays hidden until
  the verse is hovered, then click to unfurl; touch and phone widths match Android.) Bookmark it and that tip grows nearly the **full
  vertical length** of the block at full ink, stopping **48 dp** above the next
  verse's tip so consecutive ribbons never touch.
- **Marking is where you tap.** A tap on the verse's ribbon margin marks (or
  unmarks) *that* verse — the tip on the verse you are reading burns a little
  brighter so the affordance finds your eye. On an exposed saved ribbon,
  press and hold opens that verse's note; unsaved tips do not offer notes.
- **The unfurl.** On mark, the tip *spills down the block* as hanging cloth
  (`RibbonCloth`). **Length is weight:** a slow peel, then the more cloth is out
  the harder it pulls the rest down, so a long ribbon falls faster than a short
  one. It falls straight, with no wiggle or sway; only a long drop leans, once
  and by a dp or two, and eases back as it lands. The fold takes the
  weight at the end: the tail gives a few dp (never more than 8, well clear of
  the next verse) and settles. Unmarking lifts
  the strip back into the tip; long cloth is slower to start. Nothing jumps: a
  tap mid-fall turns the cloth round at the speed it has, and ruby fills the
  outlined tip over the first of the cloth instead of switching on. The green
  place ribbon is the same cloth.

Implementation: `ui/reader/VerseBookmarkRibbon.kt`, drawn per verse inside
`AyahBlock` (`ReaderComponents.kt`). Bookmarks persist in their own
SharedPreferences store (`data/BookmarkRepository.kt`), never in the read-only
`quran.db`.

Once a newly marked verse returns to Chapters, the same physical ribbon used
inside its verse block unfurls beside the title and runs to just above the page
bottom, then remains exposed on the left edge. Its drawing stays fully unfurled
while a separate navigation target opens Bookmarks, so tapping it—or
pulling right from Chapters—never plays a retract before the Bookmarks sheet
slides in from the left above it. This is a real page in the paper stack, not an
overlay.

### Chapters ribbon geometry

The long Chapters ribbon is a structural part of the chapter document, not a
decoration laid on top of it. Its visible ruby cloth begins beside the title,
while its touch target remains available without making the cloth itself a
wide, blank-looking control. Android permanently reserves a 28 dp Home lane,
even before the first bookmark exists, so the chapter composition never moves
when the ribbon appears. The lane matches the opposite page gutter exactly:
7.5 dp of outer air, a 13 dp ribbon, then 7.5 dp of inner air. Its 28 dp target
is a narrow Home-only exception to the usual 44 dp minimum; verse ribbons and
the Bookmarks index keep their full 44 dp targets and 11 dp cloth.

On Android, that lane is fixed to the viewport: scrolling the chapter list
must never move the ribbon. It begins beside, and slightly below the top of,
the single Junicode “Beautiful Quran” masthead, long-tailed Q (Cormorant in Classic), and keeps a small, optically
balanced paper gutter on both sides of the ruby cloth. The Chapters masthead
and settings rosette remain fixed above the scrolling chapter document,
matching the web composition. The masthead does not repeat the Arabic app
name; Arabic remains where it identifies Quranic content. The ribbon folds
softly over the top page edge with two restrained rounded corners, matching
the web renderer without turning its cap into a pill.

There is one content rule beside that lane. On a bookmarked Chapters page,
the title, search field, and gold chapter-number column all begin on it. The
surah name may form a second, inner reading column, but no heading may drift
back to the paper edge simply because it is larger. This alignment is checked
as a relationship, not as unrelated platform padding values: web and Android
may use their own layout primitives, yet must preserve the same visible
anchors. Keep the gold chapter number close to its transliterated name; the
number lane must not read as an empty decorative gutter.

The Android and web search pills own an even 16 dp/px internal inset on both
ends; icon and text spacing is independent of the chapter-number grid.
The pill is the fixed head of the chapter document: chapters and results move
beneath it while it remains available at the top of the scrollport. Scrolling
does not dismiss its focus. Its opaque paper head keeps 12 dp/px of breathing
room below the pill so moving results never crowd its edge. The air around the
pill reads even on Android: the first chapter row's ink sits as far below it
(34 dp) as the masthead title's ink sits above it, so the list padding trims
the row's own 15 dp band above its ink. Android Back, or
Escape on web, first dismisses the keyboard/focus while preserving the query
and its results; only a later Back action may leave the sheet.
Search results keep relevance in the existing paper hierarchy. The quiet
metadata line explains why each result appeared (`7:154 · Text match`,
`9:26 · Related · tranquility`, or `2:83 · Concept · Kindness to Parents`),
while the section line gives the relevant-ayah count. These never become
badges, chips, cards, confidence meters, or second headings. Every result has
gold emphasis: precise matching words take the accent, including reordered
query terms. A semantic hit without a precise word colors its full excerpt as
ayah-level context, keeping the reader target at its honest scope.
Literal word hits still open with the word
flash; ayah-level concept and quoted-phrase hits open the verse without
inventing an Arabic word to highlight.
**Android:** continue listening no longer takes a persistent top band in the
scrolling chapter document: the reading place lives in its chapter row, marked
by the place ribbon in situ. A quiet green pill (the same `greenWash` as the
playback bar's return button) — the place ribbon, gold number, and a small-caps
CONTINUE flag over the chapter row's bilingual identity, set in a rounded wash
on the rows' own Arabic rail — floats at the bottom (above the gesture inset)
whenever a place exists, even while its chapter row is in view, so the way back
to listening is always within reach. The row's own ribbon remains the place
marker; the pill does not dock away, so there is no dwell, flight, or layout
shift as the list scrolls. It stands down entirely while the playback bar is
up; the bar owns the bottom paper and the two never stack. The list's bottom
clearance follows the pill's presence and measured height, so rows never hide
behind it. Web keeps its pill, in the same green wash, at the foot of the
list: a 28 px radius, 16 px outer inset, 40 px green place cloth,
gold chapter number, CONTINUE flag, and compact bilingual chapter and ayah,
also persistent regardless of the place row's visibility.
The earlier dock/undock flight (the pill flying into its row once it sat fully in
view) is parked, not deleted: Android `ContinueDocksIntoRow` and web
`DOCKS_INTO_ROW` are `false`, and flipping them restores it.
The shared ribbon is decorative inside one accessible resume button. Only one
continue pill appears: it resumes the last-heard place, using the saved reading
place before any listening. Both platforms keep the 28 dp/px outer lane, 26 dp/px number
column, and 4 dp/px name gap; the fixed masthead pairs its title with the same
30 dp/px gilded rosette Settings affordance.

The ribbon's drawing and navigation are deliberately separate. Reuse
`VerseBookmarkRibbon` for the cloth; put its Home/Chapters navigation on an
adjacent quiet target (28 dp on Android Home, 44 px on web). That keeps the
ribbon fully unfurled while the Bookmarks sheet opens, prevents a mark/unmark
animation from being borrowed as navigation feedback, and leaves the shared
component authoritative for its own visual language. Do not create another
bookmark icon, a second ribbon shape, or a bespoke animated substitute.

### Pinned chapters (Android)

Press and hold a chapter row to pin it to the top of Chapters, or a pinned
row to unpin it. The hold is its own confirmation — nothing asks. The row
soaks evenly with **wet green ink** (`primary` at 0.30, plainly darker than
the band's pale wash, so it reads under a finger): no shape spreads across a
strip this thin (a deliberate form has no room to develop in it). The ink
waits 150 ms under an unhurried finger — a soft haptic tick says the hold
has taken — then deepens over the next 550 ms in step with the hold;
holding it full is the act, marked by a firm confirm tick, and the pin
toggles. The very row then **travels** to its new seat (one key per chapter
inside one list; 420 ms, every row's placement animated, so the list closes or
opens its gap around it), drawn above the rows it passes and carrying its
own paper, and its wet ink **dries off** over 650 ms: down to the band's
wash when pinned, to bare paper when unpinned. An even tint that only
reached the band's own pale wash was too faint to feel, and a pinned row
that vanished from the list and reappeared on the band read as a jump. Lifting early drains the tint (180 ms) and pins
nothing: a release within 300 ms is the ordinary tap that opens the
chapter; a longer one does nothing. A drag belongs to the list, and a
cancelled or consumed release (a system back swipe begun on a row, the
search dials' dismissing tap) is not a tap. The hold is timed on the frame
clock, not by an animation, so the system's animator scale (animations off,
or slowed) changes neither what a tap does nor how long a hold takes; a
longer system touch & hold delay stretches all three timings in proportion
(`holdPace`), so a slow tapper's tap still opens. Readers who cannot hold get Pin / Unpin as a TalkBack
action, and a keyboard or D-pad opens with Enter and pins with Shift+Enter;
the row is one merged, focusable control. While searching, results list
pinned chapters in place, off the band, where a hold could show nothing of
what it would do, so there the row is only a tap. Tried
and rejected, in order: a written subtitle question answered by a verb and
Cancel; the share selection's feathered ink soak (a smudged inset patch on
a row this thin); a straight square wipe from the finger (no ink in it);
and the lobed ink blot (even in rows' own proportions, a shaped spread
reads wrong inside a thin strip). What the row can honestly fill is the
even tint.

Pinned chapters sit on a **band**: the Continue pill's green wash
(`greenWash`) laid edge to edge across the sheet, square-cut like a strip of
tinted paper, behind every pinned row. A small-caps **PINNED** flag on the
names' rail (as CONTINUE heads its pill) stands on the paper just above the
band, 8 dp clear of it. Each row carries its own slice of the wash; the
slices meet, so it reads as one band however many chapters are pinned.
Rows are set compact (10 dp bands against the list's 15 dp) on the list's
own rails, so numbers and names stay aligned with the chapters below. The flag takes the search list's first-label air
(16 dp) above it, and 20 dp of paper separates the band from the list.

A pinned chapter **moves** into the band, and unpinning returns it to its
place. The band is the head of the **one** chapter list, not a second list:
pinning is a reorder to the top, so the row keeps its single key
(`chapter-N`) inside a single lazy interval, which is both what lets it
glide and what makes a second copy impossible. Never emit a chapter from a
second `items(...)` interval: handing a row's key from one interval to
another is what raised `Key "chapter-N" was already used` and killed the app
as the filled row let go. `chapterRows` builds that one list; it drops any
chapter the band already holds.

Tried and rejected, in order: a twisted cord in the trailing gutter (ugly);
an ink nuqta under a closing hairline; one inset rounded rectangle joining
every pinned row (read as a card); a stack of separate Continue-style
capsules; a feathered ink wash (its soft edge reads as a shadow). The owner
chose the band from an on-device comparison of rectangle, capsules, band and
wash.

The current-place ribbon is on the pinned row when the chapter is pinned; it
hangs in the sheet-edge lane on the band. Search owns the sheet while active, so the band stands down.
Pinning from the top of the sheet scrolls the band into view; a reader deep
in the list keeps their place. Stored as `Settings.pinnedSurahIds`. The web
mirrors it (`docs/WEB.md` §6.3) in the same Continue green, `--green-wash`.

The reader pins from its **More** panel (below), and a pin made there brings the
band into view by the same rule.

Press-and-hold is taught by a contextual guide (`PinChapterTip`, behind the
developer guide gate like every lesson). It is offered only after manually
scrolling down to chapter 80 or later, opening it, reading across chapters
80–114 for more than three foreground minutes, and returning to Chapters.
Moving within that range retains time; entering an earlier chapter resets it.
The copy enters from the right
toward the chapter's number column; **Got it** stays at the bottom right.
It never opens during a scroll,
and leaving Chapters by any route while it is up puts it away, so it can
never hold the stack or Back from behind the reader. See
[CONTEXTUAL_GUIDES.md](CONTEXTUAL_GUIDES.md).

Implementation: `pinnedBand`, `chapterRows`, `holdToPin` / `holdOutcome` / `holdFillProgress` /
`holdPace` and the list in
`ui/home/HomeScreen.kt`.

### Reader header panels (Android)

In Scroll the reader's top bar ends in search and **More**. More lowers a sheet
of the reading paper from behind the header: the reciter list turned over, and
the same component (`PaperPanel`), so the motion, the dissolve into the page,
the rubber-band pull (upward here) and the fold on Back or a touch on the page
are shared. No dialog, no drop-down. More's list is only as tall as its rows, at
most half the window with the header; the panel grows for the pages inside it,
which open to that half, and never less than 120 dp in a short split-screen
window. While the panel is down its button is **Close**.

First what can be done here (**Pin / Unpin chapter**, the same pins as
Chapters) and, in Scroll, **Share verses**, which starts gather mode with
nothing chosen yet ([SHARE.md](SHARE.md)); then a hairline, then **Customize** and **Playback**, and last **All settings**, which opens the Settings leaf. Every
row is led by its icon, Customize's an "Aa" cut from Junicode
(`tools/build_aa_glyph.py`), so the labels share one edge; a row is one
line, with nothing written under it.

**One pair of edges.** The panel keeps the rules of the bar it comes from: in
Scroll the verse column's 38 dp, so the back arrow, headings, icons, slips,
hairline, chevrons, the More dots and the verses all begin or end on the same two
lines; in Mushaf the 28 dp ends of the transport's line. It is *ink* that
stands there, never an icon's box, and only a choice's brushed circle
overhangs, with the cross and the down arrow: they turn on the dots' own centre,
because a mark that slides aside as it changes looks misplaced. Every page's heading sits at one height, so it does not move as the
pages turn.

The reciter is not
repeated: its name is already a button on this screen. Customize and Playback
open inside the panel: the ink crosses sideways, deeper or back, while the paper
eases to the new page's height: half the window, or for Playback as much more as
it needs, up to four fifths. Customize stops at half and scrolls inside it, because the page left showing is the
preview of what is being changed. Theme, text size and view stand in that half
without scrolling, so the size slider carries no subheading there. The page's
heading leads back to the list, and so does the system's Back; from the list
Back closes.

**Customize** holds what is changed most while reading. **Theme** is four paper
slips on one line, the chosen one in a gold line and soft halo standing off its
edge. **Reading** groups the frequently adjusted text size ahead of view, which
determines the content controls below. View offers Arabic or English; the
retired bilingual preference migrates to Arabic. **Page content** moves from
meaning to commentary: ayah translation and its selector, tafsir and its
selector, then verse annotations last. Dependent
choices indent under their switch. **Page details** keeps the related numeral
scripts together before the ayah-selector side. Sound stands last. The compact
panel and full leaf draw every option after view through
`CustomizeDetails`, so the two never differ. Choosing the other layout folds the
panel first, then changes the page, because the bar it came from is about to go.

Mushaf has no header. The mark at the end of its transport is **More**, and the
same panel rises from the transport as its reciter list does. Only one of the
two panels is up at a time. While verses are being gathered More is gone from
the header: the gather bar owns the page, and Back. The buttons recede during recitation.

**The marks** (`HeaderGlyphs.kt`) are drawn, not stock icons, on one grid with
one pen. They turn into each other by moving their points, never by a
cross-fade: the dots draw out into the cross, the back arrow opens into it, and
when search opens the magnifier folds into the up arrow and the dots into the
down arrow.

**Motion.** Everything here moves on `PaperPhysics` (see *Motion*): fast away, a
long soft landing, no bounce. A flicked panel keeps the finger's speed as it
folds.

The bar's chapter name is as wide as its ink: it sits on the screen's centre
line, and a long name moves off it only as far as it must to clear the buttons.
Implementation: `ui/reader/ReaderHeaderPanel.kt`, `ui/reader/PaperPanel.kt`,
`ui/reader/HeaderGlyphs.kt`, `ui/theme/PaperPhysics.kt`.

### Changing the theme (Android)

The whole screen dissolves from one paper to the next in 420 ms, as one
picture. Parts of a sheet re-ink at different speeds, so swapping colours in
view showed them changing piece by piece. `ThemeDissolve` copies the window,
changes everything beneath the copy, holds it three frames while the new sheet
settles, then fades it. A second choice mid-way copies the half-finished
dissolve and carries on from it. The status bar's icons, which the system
draws, turn over midway. Anything that paints by theme reads the theme
on screen (`LocalThemeMode`, or the root's `ThemeDissolve.shown`), not
`Settings.themeMode`, which is ahead of it.

### Chapters bookmark treatment

Android uses the top-bound ruby ribbon to open Bookmarks. It starts at the
physical screen edge and carries its 96 dp body below the status-bar inset
so the tip clears the title. It appears only when a bookmark exists and keeps
the fixed 28 dp Home lane and separate quiet navigation target. Cloth animation
does not change the chapter document or act as navigation feedback.

Web retains its developer comparison with a typographic *Saved passages*
line; the web top-bound ribbon is 96 px tall. Both treatments open the same
Bookmarks sheet and reuse `VerseBookmarkRibbon`. Reader verse ribbons retain
their own geometry. Android developer settings no longer expose bookmark
placement, legacy colours, bracket hiding, or page-turn sound auditions.

The bookmark index is a compact bilingual concordance, shared by Android and
web. It uses one centered column (560 dp / 36 rem maximum) and a fixed 40 dp/px
inner content spine from the outer title rule. The gold number belongs to the
outer index lane, the English chapter name begins on the inner spine, and the
isolated RTL Arabic name ends just before the fixed trailing disclosure lane.
Verse copy balances that spine with an equal trailing gutter so its reading
measure remains centered. Entries then stack Arabic at 24/36, translation at 17/25, and
metadata at 14/20; the title is the only display-sized element. Spacing, not
rules or containers, separates sections.

The Bookmarks header contains only its title and the Chapters return action;
the total marked-verse count is deliberately omitted.

Within the fixed outer lane, the visible ruby edge keeps its 2 dp/px optical
inset while the narrower gold chapter number begins 4 dp/px from the
title/search rule. Those offsets are taken from the lane's right-hand air:
they never widen the 44 dp/px ribbon target or change the page measure. Search
text, chapter names, verse copy, metadata, and disclosures all begin on the
same 40 dp/px inner spine; the Arabic chapter name reaches a fixed rule before
the shared 20 dp/px chevron and its 16 dp/px air, while Arabic verse copy
retains the sheet's outer rule below it.

The index follows one vertical rhythm on both platforms: 24 dp/px from title
to search and from search to the first chapter label, 32 dp/px before later
chapter groups, 12 dp/px below a chapter header, and 8 dp/px between Arabic
verse copy and its translation. The fixed-height ayah line supplies its own
breathing room, so no extra spacer sits between translation and metadata.

### Bookmark index alignment lessons

- **Name anchors before assigning padding.** This surface has four: the outer
  title rule, the 44 dp/px index target, the 40 dp/px inner reading spine, and
  the fixed trailing disclosure lane. Each value expresses one relationship.
  Scattered child padding recreates almost-aligned edges that fail as soon as
  the viewport or platform changes.
- **Visible ink and interaction geometry are separate.** The ribbon keeps a
  44 dp/px target while its narrow cloth sits optically inside it. Moving the
  cloth or chapter numeral must not move the target, widen the gutter, or push
  the reading spine. The shared ribbon component remains the authority for the
  cloth; page layout owns only its placement.
- **Optical equality is not numeric equality.** A wide ruby strip and a small
  gold numeral do not look centered at the same inset. Their 2 and 4 dp/px
  offsets are intentionally different, but both are measured inside the same
  lane. Tune the marked element, not the whole grid.
- **Bilingual alignment needs both edges.** English search text, chapter names,
  translation, and metadata begin on the inner left spine. Arabic chapter
  names end before the aligned disclosure lane while verse copy keeps the
  sheet's far-right rule. RTL direction shapes and orders Arabic; it does not
  place the element on the page.
- **Measure rhythm between visible ink, not only boxes.** A 52 dp/px search
  field and a 44 dp/px metadata target contain internal air. Center text inside
  those targets, then judge the visible title-to-search, search-to-section,
  section-to-verse, and translation-to-reference gaps. Adding a spacer beside
  an already centered target doubles the intended breathing room.
- **A section should establish context once.** The chapter header owns the
  chapter number and bilingual name. A bookmark row repeats only its ayah
  number; repeating the chapter name or full reference weakens hierarchy and
  makes a one-result section feel busier than it is.
- **Verify relationships with real narrow data.** Check x-coordinates for the
  outer rule and inner spine, right edges for Arabic, and ink-to-ink vertical
  gaps with a wrapped translation and a vocalized Arabic verse. Web and Compose
  may use different primitives, but these measured relationships must match.

Results remain in Quranic order and can be searched by reference, chapter
name, or verse text. Tapping a chapter header folds or unfolds its complete
section. The shared disclosure chevron points down to open and up to fold, as
on every section that opens in place (Android's expand convention: Reciters,
root-viewer chapters, the Style Kit too); only a row that leads to another page
points right;
its fixed trailing column keeps every chapter row aligned, with the Arabic
name ending on the neighboring rule. A chapter initially shows
five marked verses; its green inline disclosure reveals the remainder, while
an active search temporarily unfolds every matching chapter so no result is
hidden. The section header establishes the chapter once; an individual result
shows only its ayah number. The small ruby strip beside a result opens an
inline Keep / Remove confirmation in that ayah line's fixed-height space before
changing the mark, so the page does not jump. Keep is green, Remove is quiet
ink, ayah numbers are gold, and ruby remains exclusive to the physical ribbon.
An empty ayah line offers a quiet green *Add note* action; existing italic note
text edits in place when tapped, and holding the exposed ribbon opens the same
chromeless editor. Tapping the verse copy returns to it in the reader. The long
Chapters ribbon is navigation only and never retracts when tapped.

## Reading modes

Settings, **Reciters**, and **Customize** are consecutive
leaves in the physical paper stack. Their rows turn to the requested detail leaf, and
the back chevron or a rightward swipe returns to main Settings while leaving
that detail underneath for a forward swipe to reopen. Main Settings lists no
voices: its first row is **Reciters**, noting the chosen voice, ahead of
Playback, Customize and Acknowledgements (#952). The rows sit at the **foot**
of the sheet, under the thumb, with the colophon after them; the title keeps
the top and the air between gives way first (never under 36 dp), so a longer
page (Developer) simply scrolls. The Reciters leaf keeps the
complete catalog, uses a qalam nuqta for the selected voice (unselected ones on
the `secondary` ink rung — live choices, never a disabled-looking fade) plus
quiet gold stars for favorites, and is also where recitation is downloaded and
deleted: voices and their downloads are one list, so there is no separate
Download manager. Favorites are the voices the player's picker offers. The
original seven voices begin as favorites when this preference does not exist;
an explicitly empty favorite set stays empty. Main Settings uses no section
labels. Text size and ayah translation live in Customize with theme, view,
layout, numeral scripts, tafsir, verse annotations, and the ayah-selector side.
On the scrolling reader, pinching the scripture changes text size through the
same nine stops as Customize and keeps the current verse on its reading line.
The mushaf does not respond: its hand is a property of the fixed page grid, not
a reader preference.
A live miniature at the top is a faded leaf with a gold hairline — Hafs,
Junicode, gold verse marks, and the folio — so each choice shows what the
sheet will look like. The leaf stays pinned at the top while the choices
scroll; a paper dissolve feathers the scroll edge under the leaf, edge to
edge across the sheet, so rising rows never clip hard. With verse annotations on, it carries a sample ḥāshiya in the
scribe's italic under the verse. Scroll shows the collapsed ayah-rail dashes
on the chosen left or right edge; Mushaf has none. The verse mark sits
vertically centred on the Arabic line, or glued to the last English word
in English-only — same as the reader. Arabic-only and English-only carry
the next verse after the folio, using a real page turn (56:76 ends 536,
56:77 opens 537); in Arabic-only the translation, when on, takes its place. The leaf height is the max of the Arabic and English scroll pages at the largest text size
and the mushaf miniatures, so no setting resizes it. Type is a ~4/5 miniature of the reader (Hafs 24, lyric 18,
translation 13) so the leaf does not wear full-page sizes. The
hairline is the leaf's edge, not a card.
Mushaf hides view, verse annotations, the ayah-selector side,
and the verse-number script — a printed page has no annotation margin, no
rail, no English under the type, and its own circled QCF marks.

- **Arabic** — the Hafs line only, with the trailing verse mark.
- **English** — the gloss becomes the lyric line itself, flowing
  left-to-right and lighting word-by-word on the same timings.
- **Translations & tafsir** is a Settings page of its own, after Reciters: two sections,
  **Translations** and **Tafsir**, each opening with its on/off switch (Ayah translation,
  Tafsir) and a 10 dp gap, then its list of nuqta rows. The nuqta marks the work currently
  read; while its switch is off no row is marked, and choosing one switches that section on. Rows use
  the Settings scale — 17 / 26 Medium names, 12 / 16 muted facts — with unselected choices
  on the `secondary` ink rung. The row chooses what is read under the verses and downloads
  it; the mark at its end (Android the Reciters wheel, web the word Download or Delete)
  downloads without choosing, stops one that is coming, or deletes after asking. While one
  is coming its second line says `38% downloaded` or `Interrupted, trying again · 38%`
  (`textProgress`), and on Android its ring fills. Whenever Ayah translation is on,
  Customize offers every translation under it; choosing one also downloads it as needed.
- **Ayah translation** is one choice for every scroll view: the flowing
  translation stands under the Arabic, or under the English lyric, 12 dp below.
- **Mushaf** — a printed Madinah leaf in the QCF V2 page face. Choosing it
  locks the view to Arabic. The Customize preview is 21:91–93 as four
  exclusive printed lines (page 330), scaled to the measure — never by
  stretching word gaps. The preview keeps one height whatever is chosen, and
  its page always stands whole on it: a page too long for it at the reader's
  text size is set smaller until it fits, never cut through a line. The circled mark is its own cell of the line, with
  the page's word space either side, so it never collides with the last
  word. Page-number script still applies, and the preview paints the same
  folio as the leaf: a single script at the top left, or Western left and
  Arabic-Indic right with the chapter centred. Scroll page-breaks keep the gold
  hairline (Western left, Arabic-Indic right; a single script centred
  between equal rules).
