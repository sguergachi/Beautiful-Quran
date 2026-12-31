# Verse annotations (ḥawāshī)

An **annotation** is commentary attached to a verse. There are two voices: the
reader's own hand, and the [tafsir of Ibn Kathir](#tafsir). They share the place
under the verse but not storage or type. Everything before "Tafsir" is about the
reader's own notes.

A reader's own writing on the page: a short note attached to one verse, kept
in the margin of the sheet it belongs to. This is the app's third piece of
user data, after settings and bookmarks.

**Status: built on Android and web.** Sections marked *Not yet built*
are spec, not description — everything else describes shipped behaviour.

## Why it exists, and what it is not

A mushaf that has been *studied* carries a hand in the margin — a scholar's
**ḥāshiya**: smaller script than the text, keyed to a spot on the page by a
tiny mark, written around the āyāt and never through them. That is exactly
the feature, and the tradition also fixes what it must not become.

It is **not** a comment box, a card, a bottom sheet, a "my notes" app, or a
second document parallel to the Quran. There is no title, no tag, no folder,
no rich text, no formatting bar. A note is a few sentences in the reader's
own hand, and it lives beside the verse that provoked it.

A note is also not a translation or a tafsir. The app ships one voice for the
scripture and its gloss; the note is visibly, typographically the *reader's*
voice, and the two must never be confusable.

## The three commitments

1. **A note is a line in the page.** It is composed inside `AyahBlock`, below
   the translation, on the same inner reading spine. Nothing floats, nothing
   is layered, nothing expands a container. (DESIGN.md, "The sheet".)
2. **The margin lane is the reader's own ink.** The bookmark ribbon already
   owns the margin opposite the ayah selector. For now, its exposed saved
   ribbon is also the note's entry gesture, so one edge of the sheet holds
   everything the reader put there and the other stays navigation.
3. **Writing happens on the verse, in place.** The note is composed at the
   exact position it will permanently occupy. No editor surface, no separate
   screen, no "save" step.

## Reading a note

| State | What is on the page |
|---|---|
| Verse is not bookmarked | No note UI, even if writing for that verse remains stored. |
| Bookmarked verse has no note | Only the exposed ruby ribbon. |
| Bookmarked verse has a note | The exposed ruby ribbon and the note text below the verse's translation. |
| Note is long | The text truncates to three lines with a quiet ink ellipsis; tapping the note opens it in place (see "Writing"). |
| Another ayah is reciting | The ribbon vanishes with the rest of the chrome; the text recesses to upcoming ink with its verse, exactly like the translation. |

**Type.** **Junicode Italic, Medium (weight 520)**, at 16 sp / 23 sp scaled to
Junicode's size (×0.969, so its lowercase stands as Garamond's did) before the
existing damped reader size setting, with 0.15 sp tracking. This is the book
face's real italic, keeping translation and note in one serif family. The
note's maroon ink, slant and placement distinguish the reader's words: on the
inner spine, 12 dp/px below the translation, with no quotation marks, "Note:"
label or attribution. Colour follows the existing theme ink policy.

The classic developer profile restores **Cormorant Garamond Italic at weight
500**, 16 sp / 23 sp and its original tracking. The same selected hand and
settings appear in the reader, note editor, Bookmarks index and Customize
preview.

**The ribbon.** Tap keeps its existing mark/unmark action. Press and hold on
an exposed saved ribbon opens the verse's note. The same 44 dp target serves
both gestures without adding a second margin glyph; a retracted unsaved tip
does not accept note entry.

On a reader's first bookmark, the ayah glides onto the reading line and briefly
becomes its own contextual lesson. Royal green enters from the paper edge
opposite the new ruby ribbon, owns that entire half of the physical screen from
top to bottom, then tapers toward the ribbon through one continuous per-pixel
wash: dark wet shoulder, long translucent tail, and restrained paper
absorption. A parchment geometric hold mark pulses on the live ribbon, and
a compact theme-paper “Got it” clearing at the thumb-reachable bottom
withdraws the bleed and returns the verse. A vertical drag on the untouched
ribbon half dismisses the lesson and scrolls normally. Holding the spotlighted
ribbon opens the note editor and dismisses the lesson, while a short tap cannot
unmark it mid-instruction. The reader remains in place beneath this single paper
surface; this is neither an overlay sheet nor a floating callout. See
`ContextualFeatureTip`.

This lesson is currently developer-gated and off by default. Settings →
Developer → **Contextual feature guides** enables it for testing;
**Replay bookmark guide** explicitly rearms it for the next bookmark added.

**Arrival** *(not yet built)*. A note that has just been written should fade in
word by word with the lyric fade — the ink literally arriving on the page. A
note already on the page when the verse scrolls into view is simply there; the
fade is for the moment of writing, not for every appearance.

## Writing a note

**Entry: press and hold the exposed bookmark ribbon.** Notes are currently
available only on bookmarked verses. A tap still marks or unmarks; the hold
opens the in-place editor without toggling the bookmark. The gold ayah mark
`﴿٧﴾` has no note gesture. Tapping an existing note's text opens the same
editor for revision.

Then, in place:

1. A caret appears on the note line beneath the verse, at exactly the
   position the finished note will occupy, and the keyboard rises. The focus
   engine reads the keyboard's completed inset before moving, then parks the
   field 16 dp above the IME in one slow, direction-locked glide. The landing is
   as low as safely possible so the page shows the largest available portion of
   the verse above it.
2. The reader writes. The line grows downward; the verse above never moves.
   The ruby delete cross follows the last writing line, staying beside the
   keyboard even when the beginning of a long note has scrolled away.
   Playback, if running, is **not** interrupted, but scripture taps cannot
   start or seek playback and bookmark ribbons cannot toggle while the field
   owns focus.
3. Tapping anywhere off the note, opening another verse's note, or leaving
   the sheet **commits**. There is no OK, no Save, no Cancel — paper has none
   of them, and an autosaved note cannot be lost to a mis-tap.
   System Back ends the edit first (hiding the keyboard and committing);
   only the next press may leave the sheet. A horizontal page turn cannot
   begin while the field is open.
4. Committing an empty (or whitespace-only) note deletes it and the line
   closes; the verse remains bookmarked.

The draft is `rememberSaveable` and carries its own `(surah, ayah)`, so it
survives rotation and process death and can never commit onto whichever verse
happens to be loaded when it lands. Opening a second note commits the first
*before* switching, and the stale focus-loss that follows is ignored by an
identity guard — otherwise one verse's text writes itself onto another.

While composing, the other verses recede to upcoming ink and the ayah selector
rail and top app bar withdraw. The visible system status-bar inset remains, but
the active verse gains the rest of that vertical space and stays together with
its note as the only thought on the page.

The ruby cross in the note's margin deletes it without confirmation. Clearing
the text and tapping away does the same thing.

**Hard rules.** No dialog, no bottom sheet, no ink bleed, no ripple. The
cursor is a caret in the paper, not a text field: no box, no underline, no
placeholder chrome. A single quiet placeholder in faint italic ink is
allowed on an empty note and must read as an invitation, not a label.

## What a note is *not* attached to

Verse-level only, for now. A word-level note is tempting, but the word is
already owned by the Root Viewer, and keying a note to a word requires a
manuscript-style reference mark above the line that phone type sizes cannot
carry legibly. Revisit only with a real reading problem to solve.

A note is still keyed to the verse, but its current UI is deliberately scoped
to bookmarks: only an exposed saved ribbon can open it, and only bookmarked
verses show note text. Unmarking a verse hides rather than deletes its stored
writing; marking it again restores that writing. The ayah selector rail needs
no second note mark because every visible note already has the bookmark's ruby
bar.

## Where notes are read back

Notes surface in the existing **Bookmarks** sheet, not a fifth sheet. The
paper stack stays four sheets wide (DESIGN.md, "The sheet"), and the index is
already the app's answer to "what did I mark".

- A bookmarked verse that also carries a note shows the note as one italic
  line beneath its translation, truncated to two lines, on the index's inner
  40 dp/px spine.
- Tapping the note edits it in place. A bookmark without writing carries a
  quiet *Add note* action in its ayah line; holding its exposed ribbon opens
  the same editor. The field is the same chromeless caret-on-paper interaction
  as the reader and commits on focus loss, Done, or leaving the sheet. Blank
  text removes the note without removing the bookmark.
- Tapping the verse copy still returns to the verse in the reader.

*Not yet built:* Index search does not match note text (only reference,
chapter name, and verse text).

The header stays title + return only; no counts.

## Data

`data/AnnotationRepository.kt`, mirroring `BookmarkRepository`'s shape: a single
`StateFlow` the UI observes, its own `SharedPreferences` store, never
`quran.db` (which is read-only and versioned — invariant #1).

The bookmark store's `"surah:ayah:createdAt"` string-set encoding cannot
carry free text: notes contain colons, newlines, and emoji. Notes therefore
use **one preferences key per note**:

```
key:   "note:<surahId>:<ayah>"
value: the note text, verbatim
```

Keys are enumerated from `prefs.all` on load and parsed tolerantly — one
malformed key must never crash the reader (same rule as `Bookmark.decode`,
and covered by `AnnotationRepositoryTest`). No JSON, no Room, no serialization
dependency (invariant #5).

`Annotation(surahId, ayah, text, source)` is the model. The repository exposes
`annotations: StateFlow<List<Annotation>>` in reading order, `annotationFor(surahId, ayah, source)`,
and `write(surahId, ayah, text)` where blank text removes the entry.

Every annotation carries an [AnnotationSource]. Today only `READER` exists and
it is the only writable one. Tafsir is not stored here: it is licensed content
kept in its own device cache (see [Tafsir](#tafsir)). The source travels in the
key as a **stable string** (`reader`), never an ordinal, so inserting or
reordering enum entries can never silently reattribute a reader's own writing to
a scholar. Unknown sources are dropped on read rather than guessed. Keys written
before the source dimension existed (`note:<surah>:<ayah>`) still load as
`READER`.

There is deliberately **no** `updatedAt`. Bookmarks carry one because a future
recents view was specified for them; nothing orders notes by time, and an
unused timestamp is a field that has to be kept correct forever for no reader.

**Scale.** SharedPreferences loads the whole file into memory at first
access. A few thousand short notes is well inside that budget; if the store
ever needs to grow past that, it becomes a small writable SQLite file of its
own and never a table inside the bundled asset.

## Switching it off

Settings → Customize → **Verse annotations** hides every annotation and disables the entry
gesture on saved ribbons. Stored writing is never deleted — switching it back
on brings it back wherever its verse is still bookmarked. Mushaf layout hides
the toggle — a printed page has no annotation margin. The toggle remains for
scroll readers who want a clean leaf. Tafsir has its own switch.

## Tafsir

One scholar's commentary at a time, in English, under the verses, on Android and
web: **Ibn Kathir** (abridged), **Mufti Shafi** (Ma'arif al-Quran) or **Wahiduddin
Khan** (Tazkirul Quran). These are all the English works Quran Foundation offers;
`TafsirEdition` and its `source` in `:shared` list them. Off at first. Settings →
**Translations & tafsir** switches Tafsir on or off and lists every scholar, to choose,
download or delete; Customize → **Tafsir** also switches it and changes scholar while reading. Choosing one downloads the whole work
once (0.7 to 4 MB) and keeps it for offline reading. It comes in parts, the one with the verse
on screen first, so the commentary there shows within a moment; one never chosen, downloaded there,
nor opened on the tafsir page, is never fetched. Stopping one in Settings, or switching Tafsir off,
leaves its parts where they are, and asking again goes on from there. One Quran Foundation has withdrawn
is cleared and says so (`TEXT_WITHDRAWN`), with Download to try again. See
[QF_CONTENT_SYNC.md](QF_CONTENT_SYNC.md#tafsir-and-translations). It is never bundled.

- **Placement.** One passage often explains several verses (Ibn Kathir has 1,895
  for 6,236 verses). It is set once, under the **last** verse it explains, and its
  label names the range: *Ibn Kathir · verses 1–11*.
- **Under the verse** it is the label and three lines, never more. Nothing
  unfolds on the reading page; a tap opens the tafsir's own page.
- **The page** (`TafsirPage`, Android and web) is an ink bleed from the tapped
  text, modelled on the [Root Word Viewer](ROOT_VIEWER.md): the same
  contrasting sheet, bar, prose measure and section title. Where the held word
  stands there, here is the chapter's name, ﴾2:92﴿ beneath it, the verse and its
  translation under its translator's name, set to read as the Arabic's equal (18 to its
  25, as the English lyric is 22 to 30). On web they share
  `ReferenceSheet`, so on the desktop spread it is a loose sheet on the left
  page, beside the verse. The whole passage is there, however long.
- **A work still on its way** carries the Reciters' ring (`keptRing`, 28 dp) at the head of its
  work line, with one `labelSmall` line under the name: `Verse 92 is coming first · 38%` until its
  passage is here, then `38% downloaded`, or `Interrupted, trying again · 38%`. The ring keeps one
  place, folded, waited for or being read, so nothing moves when the passage soaks in beneath
  it. Whole, it closes over `Kept on this device`, stands 1.4 s and lifts, and the name goes back
  to the rule. It is a gauge, so it holds no glyph and takes no press. Rejected: a sentence where
  the passage will be, which said nothing of how long; a bar (see DESIGN.md, *Progress is a ring*);
  and grey stand-in lines, which are marks on the paper that mean nothing.
- **Other translations** stands folded above the scholars once more than one is on the
  device: the verse in each of the others, under its translator's name.
- **The scholars, one under another.** The one chosen in Customize is first and
  open; the others wait folded, each a title and its work. A tap on a title opens
  or folds it, several may be open at once, and they stay so from verse to verse.
  The choice in Customize is left alone. A title holds at the top while its
  passage is read, so folding it is always one tap. Opening one that is not on
  the device downloads it.
- **Headings.** Ma'arif al-Quran has some 3,400 headings and tags none, so in a
  passage without heading tags a short line that opens with a capital and never
  closes its sentence is set as one (`looksLikeHeading`).
- **Air.** Things that belong together stand together: a heading with what it opens, quoted
  Arabic with the English of it (2) and apart from what came before (18). Paragraphs are 14
  apart, headings 36 (`airBefore`, `tafsirPage.css`). The bar is 48 deep, shallower than the
  word viewer's, because a title holds beneath it; the title's own space above stays behind
  in the page, so the two take under 100 together. The ✕ stands over the chevrons.
- **Verse to verse.** *‹ Verse 11* and *Verse 13 ›* stand at the page's foot
  (web: the arrow keys too) and go one verse at a time within the chapter. A
  verse inside a longer passage shows that passage (`tafsirExplaining`) and
  says *on verses 11–12*; a verse he does not cover says so. The reader
  follows underneath, so closing uncovers the verse last read about.
- **Type.** Upright book face in secondary ink, never the maroon italic: the
  scholar's words and the reader's must not be confusable. Quoted Arabic is set
  right to left in Scheherazade, which on web is a renamed cut of its Arabic
  (`tafsir_arabic.woff2`). It also draws the ﷺ in the prose, which other fonts
  set over the lines around it.
- **Recitation** clears it from the page as it does notes. The verse being read
  is held still when the commentary returns, arrives, or is switched off
  (`ReaderFocusController.holdFocusedAyah`, web `HoldVerse`); otherwise Play starts from
  whichever verse slid into its place.
- Only the scrolling reader shows it. A Mushaf page has no room for it.

`:shared` `domain/Tafsir.kt` turns the source's HTML into plain blocks for both
apps, lazily and with a hand-written scanner: parsing a whole chapter up front
took seconds on Android.

## Export *(not yet built)*

Notes are the only user data with no recovery path: the app is offline-first
with no accounts or user-data backend (invariant #6), so a lost device is a lost
hand. This is the highest-priority follow-up.

Settings → a quiet *Export notes* line writes a plain-text file through the
system document picker (SAF — no storage permission, no share sheet
required):

```
2:255 — Al-Baqarah
    the reader's note text, verbatim

7:31 — Al-A'raf
    …
```

Plain text, reading order, human-readable first and machine-parseable
second. Import is deliberately out of scope for v1; restoring is a manual
read, which is honest about what the format is.

## Web parity *(not yet built)*

Android shipped first; the web port is outstanding and the two must end up
feeling like one product (invariant #7's spirit). The web port stores notes in the same shape under
`localStorage`, keyed identically, alongside `web/src/data/settings.ts`. The
margin tick reuses the web `VerseBookmarkRibbon` lane, and the note line uses
the same italic EB Garamond at the reader's measure. The in-place editor is a
`contenteditable` line styled to nothing — no border, no background, no
resize handle.

## Open questions

1. **Entry gesture discoverability.** The exposed saved ribbon is a stronger
   target than the small ayah mark, but the hold itself remains learned
   behavior. A ruby qalam nib would advertise writing more explicitly at the
   cost of a second permanent affordance. Unresolved; the current build keeps
   the lane quiet and scopes note entry to bookmarked verses.
2. **Long notes on a phone.** In-place composition is the truest reading of the
   metaphor, but a 400-word note pushes the verse off-screen while writing.
   If that proves bad in the hand, the fallback is an ink bleed from the ayah
   mark onto a writing sheet (the [Root Viewer](ROOT_VIEWER.md) primitive) —
   proven code, one step further from the margin.
3. **Notes during recitation.** The note line recesses with its verse, and
   entering the editor does not pause playback. Whether a reader actually wants
   to write *while* listening needs testing with real use.

## Related

- [DESIGN.md](DESIGN.md) — the paper metaphor, the ruby rule, the bookmark
  ribbon and its margin lane, the bookmark index's alignment anchors.
- `data/AnnotationRepository.kt` — the store, mirroring `BookmarkRepository`'s shape.
- `ui/reader/VerseBookmarkRibbon.kt` — the margin lane. Only
  `VerseBookmarkRibbon` lives here now; the separate note tick it once shared
  geometry constants with is gone, and an annotated verse is marked by its note
  text rather than a margin glyph.
- `ui/reader/ReaderComponents.kt` — `verseAnnotationStyle` (the reader's hand, shared
  with the Bookmarks index) and `VerseAnnotationField`.
- `ui/theme/Type.kt` — selected `ScribeFontFamily`: Junicode's variable
  Italic (`res/font/junicode_italic_variable.ttf`, OFL), or the classic
  `res/font/cormorant_garamond_italic.ttf`. Web's `--font-scribe` uses the same
  Junicode cut as WOFF2.
