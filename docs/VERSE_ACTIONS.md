# Verse actions: bookmark · note · share

**Status: Mark UX is the product.** Hold `﴿N﴾` to gather that verse; then tap
anywhere on more verses to add or drop them. Export (text/image) is shipped.
Icon / Reveal / Hold A/B toggles are gone.

This document records the product decision for how three **different**
actions on a verse coexist without cluttering reading or violating the
paper metaphor. It supersedes the dual-purpose player-bar Gather control
(removed in #519) and the multi-step gather-first share flow as the
**target UX**. The export pipeline is unchanged — see [SHARE.md](SHARE.md).

Related: [DESIGN.md](DESIGN.md) (paper rules), [ANNOTATIONS.md](ANNOTATIONS.md)
(notes), [SHARE.md](SHARE.md) (export pipeline).

## The three actions

| Action | Nature | Multi-verse? | Status today |
|---|---|---|---|
| **Bookmark** | Personal mark — ruby ribbon in outer margin | No | Works well (one tap) |
| **Note** | Write under *this* verse (ḥāshiya) | No | Hold the saved bookmark ribbon |
| **Share** | Export text / image (video later) | Yes — start with one, add more | Hold `﴿N﴾` → gold soak + DeepGreen ribbon; no Send on the happy path |

They are **not** three buttons on one toolbar. They are three intents with
different shapes. Unification is **conceptual** (everything is “about this
verse”), not “one gesture runs every feature.”

## Diagnosis of the old share UX

| Pain | Cause |
|---|---|
| “Can’t unselect” | Toggle existed; state nearly invisible (tiny ordinal only) |
| Selection not obvious | No gold wash under the ayah block |
| Too many steps | Enter → pick → **same control again** → Send → Text/Image → OS |
| Dual-purpose button | List icon = enter *and* commit |
| Clunky bar | Playback transport stayed up during gather |

Player-bar Gather was removed (#519). This doc defines what replaces it.

## Product insight (locked)

> Start by acting on **one** verse. Entering share **checks off that verse**.
> Multi-select is an **extension of the same mode**, not a separate
> “empty gather then pick many then choose action” ritual.

So share is **single-verse first**; multi-select is free, not mandatory.

## Design constraints (non-negotiable)

From [DESIGN.md](DESIGN.md):

- No dialogs, cards, FABs, snackbars, elevation, ripples, borders
- Hierarchy = spacing, size, ink strength, gold accents
- New UI becomes the paper (ink bleed) or a line in the page
- Playback transport must not grow a second “mode” button that means two things

## Alternatives considered

Explored with independent passes (Codex, Claude, product synthesis). Full
catalog below; **recommended path is G1**.

### Codex

| # | Name | Sketch | Cost |
|---|---|---|---|
| C1 | **Ayah Colophon** | Tap `﴿N﴾` → **Mark · Write · Share** under the verse | M |
| C2 | **Living Margin** | Long-press margin → three verbs in the margin lane | L |
| C3 | **Verse Action Line** | Tap `﴿N﴾` → player bar rewrites to Bookmark · Note · Share | S |

Codex ranked **C1 first**: verse identity first, then verbs; Share starts with
that verse selected; multi is extension. Cost of C1 is bookmark becoming two
taps unless the ribbon stays as a shortcut.

### Claude

| # | Name | Sketch | Cost |
|---|---|---|---|
| L1 | **Ayah Seal** | Press seal → three glyphs; share then multi-adds via seals | M |
| L2 | **Lift to Select** | Long-press body → gold wash + foot verbs; multi = keep tapping | M |
| L3 | **Current-Verse Rail** | Tap verse = current; rail shows three lines | M–L |

Claude ranked **L2 first**: single-lift encodes “verse in hand”; multi is the
same gesture continued; bar strip reused for verbs; ribbon + seal long-press
kept as shortcuts. Guardrail: foot verbs must read as **ink**, not a Material
contextual action bar.

### Synthesis (product)

| # | Name | Sketch | Cost |
|---|---|---|---|
| G1 | **Verse first, verbs second** | Keep ribbon/note; share is verse-first mode with auto-check | M |
| G2 | **Three inks, three places** | Ribbon / seal / Share-only colophon; no shared menu | S–M |
| G3 | **One lift for all three** | Strict L2; all three verbs through body long-press | M–L |

## Decision: G1 — “Verse first, verbs second”

Blends **Codex Colophon** (verse identity → Share) with **Claude Lift** (bar
becomes share tools; multi is extension) without taxing bookmark.

### Principles

1. **Bookmark stays the ruby ribbon** — already paper-perfect; do not force
   Mark through a two-tap menu.
2. **Note stays a saved-ribbon hold** — optional colophon **Write** later; do
   not require “lift mode” to annotate or give the gold ayah mark a control.
3. **Share starts with one verse already selected** — gold wash + Western ordinal `1`.
4. **Multi-select is the same mode** — tap more verses; tap again to unselect.
5. **No dual-purpose control** — never one button for enter *and* commit.
6. **During share, the player bar is replaced** by a gather ribbon, not
   cluttered with transport + share mixed.

### Happy paths (target)

| Intent | Steps |
|---|---|
| Bookmark | Tap ribbon |
| Note | Hold the saved bookmark ribbon → write |
| Share one | Hold `﴿N﴾` → **Text** *or* **Image** |
| Share many | Hold `﴿N﴾` → tap more verses (gold soak) → **Text** *or* **Image** |

### Interaction detail

**Enter share**

- Holding `﴿N﴾` until its shamsa pops pauses playback, selects *that* verse (`1` + pale gold
  soak under the ayah), and replaces the player bar with the **share ribbon**.
- Word long-press stays Root Viewer. Notes stay on the bookmark ribbon.
  There is no colophon and no body-hold entry.

**Share ribbon (replaces PlayerBar while sharing)**

```text
  ✕                                   ❝   ▣    (one or more gathered)
  ✕  ──────────────  TAP VERSES TO SHARE        (none gathered)
```

- Count lives on the verse ordinals, not the bar. What follows the cross
  follows the gather (see below); an export failure takes the middle.
- `Cancel`, system back, or swiping the reader sheet away drops selection
  and restores transport. Cancel also aborts an in-flight export.
- Completing share restores transport

**Select / unselect**

- Tap anywhere on a verse to toggle membership while in share mode.
- Selected: a pale gold vellum wash spreads under that ayah (primary
  signal) — same gold token as the ayah marks, fibre on the rim,
  paper gutters so neighbours do not fuse. Western ordinal in Garamond
  ink, top corner of the gold soak, in the margin facing the bookmark
  ribbon (secondary). Chrome never uses Arabic-Indic digits.
- Unselected: wash recedes — that *is* the unselect feedback
- Ordinals renumber when a verse is dropped

**What share mode does *not* do**

- Does not batch-bookmark or batch-note
- Does not use the transport row for dual-purpose icons
- Does not require an intermediate “empty gather” before the first verse

### Send page

With G1, the intermediate Send list is **optional**:

- Happy path: Text / Image from the share ribbon go straight to existing
  export pipelines ([SHARE.md](SHARE.md) `VerseTextComposer`,
  `ShareImageRenderer`, OS chooser).
- Keep Send (ink-bleed reorder / remove) only if multi-verse review proves
  necessary after shipping the wash + ribbon. Default plan: **no Send page
  for v1 of this rework**.

### Visual rules for the wash

- Pale even gold wash per verse (`inkSpotHighlight(fillBox = true)`
  with `LocalQuranAccents.gold` at ~26% alpha). Rounded rectangle,
  fibre on the rim only, type stays readable. Not a pooled blob, not
  an oval. Size and opacity interpolate together (fade in on mark,
  fade out on unmark).
- Recitation wash punches through the blot: unread words fade into the
  stain. Never paint a cream rectangle of page paper over the soak.
- No border, elevation, or Material ripple
- Works on Paper / Nightfall / Royal (page ink, not a fixed hex)
- Must remain visible while scrolling

## Explicit non-goals (this rework)

- Material selection mode (checkboxes, floating CAB, scrim)
- Bottom sheet / tray of selected verses (easy to violate paper)
- Range drag in the margin (interesting later; not primary)
- Forcing bookmark or note through multi-select
- Putting Gather back on the idle player bar

## Entry: Mark UX

Hold `﴿N﴾` to share that verse. While gathering, tap anywhere on a verse
to add or drop it (the mark included). Word long-press stays Root Viewer
when idle — the hold belongs to the mark's finger-sized disc only; notes
stay on the bookmark ribbon. Idle transport has no Share / Gather control
(#519).

### The shamsa hold

The hold is drawn as an illuminator's gilded shamsa round the mark,
sixteen long-and-short rays — never a six-fold count. It is the one place
gold marks an interaction ([DESIGN.md](DESIGN.md)): it is the ayah mark's
own illumination. Each ray is gilt from base to tip, with stops chosen per
page for contrast rather than the mark's muted gold — `goldDeep` warming to
`gold` on cream, `gold` kindling to `goldBright` on Nightfall and Royal
Green — at full opacity:

1. **Press.** Faint stubs ring the mark the moment the finger lands.
2. **Hold.** The finger covers the mark, so the ring grows out from the cups
   to a 34 dp circle re-centred on the fingertip (fully out by 45% of the
   hold), its rays lengthening to 10 dp and thickening as it goes — the whole
   sunburst stands clear around the finger. The rays catch in turn round it,
   from the top in reading order (anticlockwise in Arabic), each lengthening
   and darkening. It fills in 550 ms — longer than the system long-press, so
   a held mark's long press swallows the release tap (silently: the gloss
   row's long press plays no haptic of its own, the pop has one).
3. **Pop.** The full ring bursts: rays fly 6 dp out, lengthen, thin and fade
   (420 ms), with the paper toggle haptic. The gather starts 120 ms into the
   flight, so entering the mode (a whole-reader recomposition that stalls the
   main thread for a moment) lands while the rays are already flying — run
   first, it froze a full ring with nothing happening. The gold soak spreads
   from the mark. Nothing stays on the number.
4. **Let go early — the tap lesson.** A tap, or a hold let go before the
   ring closes, is a reader who does not yet know the mark wants holding, so
   the shamsa shows them, as a power-up and power-down. **Up:** the ring
   surges out round the finger to half full (260 ms), every ray swelling,
   darkening and pushing 3 dp past itself, then settling. **The gap:** as it
   settles, the unlit stubs pulse darker and longer. **Down:** the ring
   drains in reverse and contracts back into the mark, quickening as it goes
   (460 ms). The beats overlap — about a second in all; a ring left still
   between them read as stuck. Nothing is gathered. Press again mid-lesson
   and the hold carries on from the ring as it stands.
5. **Cancel.** Slide past touch slop into a scroll and the rays simply draw
   back (180 ms) — a scroll is not a tap, and earns no lesson. The press
   watcher reports how the finger left (`MarkPressEvent.Released` vs `Cancelled`).

**Discoverability.** Hidden gestures were the reason the earlier Hold A/B
(hold → a Share glyph appears) was dropped: a hold on the mark is a power
move. This hold has no confirm step — the pop *is* the gather — keeps word
hold for the Root Viewer, and answers the natural first try (a tap) with the
lesson above, which shows the gesture rather than describing it.

The rays sit on the cups, not the line box: Hafs' cups stand 0.71 of their
width tall, centred 0.105 widths above the shared baseline (measured on
device in English and Arabic lines). Code: `ui/reader/MarkHoldShamsa.kt`.
Scroll reader, all three modes.

**One hold per reader, drawn over the list.** Only one finger can hold a
mark, so the reader owns a single `MarkHoldHost` (four animations) and paints
the shamsa in an overlay on the verse list (`markHoldOverlay`), above every
verse's layers and under the list's paper fades. Drawn inside a verse, it was
clipped by that verse's offscreen layer (14 dp bleed against a ~54 dp
sunburst), dimmed by unread-word paper covers, and in the gloss row faded
and cropped with its mark's alpha. Each mark only installs a watcher
(`markHoldWatcher`) that, when a finger lands, reports where the cups are,
their baseline and the fingertip in root pixels — from its own layout
coordinates, so no padding is hard-coded — and what holding does. The host
outlives the verse, so the pop plays out after the reader turns to gather.

**The rules are a pure function** (`nextHoldStep`, tested). Presses arrive
as ordered events on a channel, never conflated: a tap whose down and lift
land in one frame still gets its lesson. A lift or slide after the pop is
ignored (the ring is marked popped before anything can suspend), and a press
during the burst is ignored together with its own lift.

**Screen readers** have no pointer to watch, so every holdable mark also
carries a "Gather this verse" accessibility action.

Marking another verse while gathering uses the paper toggle haptic: a
confirm click on, a lighter clock tick off. Same family as Settings checks
and the ayah rail.

The gather bar is not a copy of play. Close sits at the start (leave);
what follows it depends on the gather (`gatherBarMiddle`, tested):

- **One or more gathered:** the send controls at the end — text and image, a
  tight pair — with the middle empty. One row, two jobs, like a running head.
- **Nothing gathered:** a one-pixel hairline at 28% ink runs from the cross
  to TAP VERSES TO SHARE, true small caps (`forCaps`, NEXT's voice) at 60%
  ink, set at the end of the bar where the controls will come, its right edge
  where the image glyph's will be. Gather opens with the held verse already in
  it, so this shows only once every verse has been dropped — the one moment
  the reader needs telling, and a moment with nothing to send.
- **An export failed:** the error in the middle; the controls stay.

The states cross-fade (180 ms).

**What was tried.** A label centred between the cross and the send pair
leaned right — one control before the middle and two after it — and no tone
or rule length fixed that. Centring everything (the options named in one
slot, or `✕ CLOSE · TEXT · IMAGE` on one line, or a count seal mirroring the
cross) balanced the row but moved send off the end, where the reader
expects it. The answer was that the hint and the controls never need to
show together. (`Dp.Hairline` is zero as a layout height; the rule is sized
to one physical pixel.)

The bar is the theme primary (DeepGreen on Paper) — gather's foot of the sheet, not play's
paper. No Send page on the happy path; back leaves gather.

Policy lives in `share/ShareUx.kt` (pure, JVM-tested). Do not invent
entry rules in `ReaderScreen`.

Icon / Reveal / Hold were in-app A/B designs and have been deleted.

## Implementation

1. Gold wash on `AyahBlock` when `gatherOrdinal != null`
2. Share ribbon composable replacing `PlayerBar` when gathering
3. Holding `﴿N﴾` (the shamsa pops) enters gather with that verse already selected
4. Ribbon Text / Image → existing `shareAsText` / `shareAsImage`
5. #519 stays: idle transport has no Gather
6. Happy path skips Send; chooser completion leaves gather

Reuse: `ShareViewModel` selection list, ordinals, text/image exporters,
`ShareHost` / FileProvider. Change the **entry and chrome**, not the export
pipeline first.

## Ranking (for the record)

| Rank | Path | Why |
|---|---|---|
| 1 | **G1 Verse first, verbs second** | Matches insight; keeps best existing gestures; fewest ethos risks |
| 2 | Codex C1 full Colophon | Clean teaching; costs bookmark one-tap unless ribbon kept |
| 3 | Claude L2 Lift to Select | Strong for share; heavier if applied to all three actions |

## Open questions (non-blocking)

1. After first ship, do multi-verse users need a Send review page?

Shipped answers: no body-hold entry, no colophon, no Send until proven.

## History

- Gather + text (PR1) and full-ink image (PR2) shipped; see [SHARE.md](SHARE.md)
- Player-bar Gather removed (#519) as dual-purpose chrome
- UX review (player takeover, gold wash, fewer steps) → this document
- Mark UX shipped as G1: tap `﴿N﴾`, gold soak, DeepGreen ribbon, no Send
  on the happy path, no A/B toggles
- Entry became a hold on `﴿N﴾` drawn as a filling shamsa that pops into
  gather (#904)
