# Light ink

The optics of a glowing word on **Nightfall** and **Royal Green**: the glow
themes' counterpart of [Paper ink](PAPER_INK.md). It ships **on**
(`InkEngine.Tuning.lightInk`); with it off the themes draw the plain glimmer
described in [GLIMMER.md](GLIMMER.md).

Android 13+ only (AGSL); older phones draw the plain glimmer. The web draws it from this shader too
([WEB.md, GPU word ink](WEB.md#gpu-word-ink)), its words following the voice by the same engine and the
same graph ([WEB.md, The voice](WEB.md#the-voice)).

It changes how the light *looks*, never when it shines. The wash, its clock, the
light's colour, the dry-down, the tarjīʿ pulse and the repeat hue all still
belong to the glimmer; only the voice's climb (below) also moves its strength.

## What is true of light here

Paper ink soaks, spreads and dries. Light does none of that, so the
look is built from what light does do:

1. **White holds every colour.** Colour shows only where the light is moving or
   bending (the wash's edge, the rim of a stroke), then rejoins to white. A word
   at rest is one colour, the theme's pale gold (`warmth`).
2. **Light adds.** A glow brightens the words beside it and never paints over
   them, so overlapping words share their light.
3. **A lamp cools as it goes out.** In the air blue leaves first and red last;
   the letters come back to white through gold (`cooling`).
4. **A repeat is a coal, not a tinted lamp.** Terracotta laid half over cream
   is salmon, half over an unread letter brown, and thinly over the green page
   olive: mud, all three. So its letters take the whole colour in the first third
   of the wash's edge, deeper where it has only begun to arrive, and only then
   brighten; its glow stays close, with no
   veil, corona or parted colours, and stands in front of the page instead of
   adding to it; and it goes back to white through bright gold, not peach. Its
   colour covers a little past each letter's edge, where the page's own drawing
   would show as a cream sliver. While the orange is held the word keeps a low
   glow (`ember`). In code this is `LightInk.Frame.flame`.
5. **If the voice joins two words, so does the light.** The next word's opening
   letters light during the join, while the first word still glows. The light's
   edge carries on from there; it does not start again.

6. **The voice feeds the lamp.** Through a letter tajweed holds, the light
   climbs as the voice climbs and dims a little as it falls; a level voice
   leaves it alone however long it lasts. See below.

## The voice as light

A word's brightness is **one graph**, worked out once, before the word is said,
by one pure function: `lightGraph` (`ui/reader/LightGraph.kt`). Drawing only
looks up "now" in it.

```
VerseReading   the verse's MP3, read once by the C engine (native/quiet)
   ├─ EnglishPauses    where he is silent
   └─ TarjiVersePulse  the tarjīʿ rules over the engine's pitch, loudness and colour
        └─ VerseVoice  how the voice trembles, and how high it stands
             └─ lightGraph(voice, one word)  → LightGraph: level and heat
                  └─ VoiceLight              → the look-up, on the ink's clock
```

Two things in the voice move the graph, and they add:

| | Tremble | Climb |
|---|---|---|
| What | A tarjīʿ's pulse, several a second | The slow rise and fall of pitch and strength |
| Source | The tarjīʿ rules ([TARJI.md](TARJI.md)) | `VoiceContour`: pitch and level, smoothed past the tremble |
| When | A detected reverberation, on whichever word it is said in (`eventsOf`) | `TajweedPacing.holds`: a madd of 4 counts or more, a ghunnah, a stop, an idghām or ikhfāʾ from the word before |
| Drawn by | Every glow theme | Light ink only (`held`), Arabic only |

- **The light peaks where the voice peaks.** The whole recording is in hand, so
  every smoothing runs forward and back and nothing is late. An earlier version
  followed the voice as it played, and its brightest moment was over 100 ms off
  in 40% of words whose voice peaks inside them; now it is in 5%, a median of
  2 ms (58 words, 42 verses, 6 reciters).
- **The climb is measured from where the voice stood as the hold began**, never
  from the verse's average: it answers what the voice does, not how high it is.
  A fall shows 0.4 of what a climb does. A level voice gives no graph at all,
  and the word then redraws nothing.
- **Heat is the brightness, slowly.** Only `heat` may whiten the light
  (`lightInkHotter`): a hue shaking at tarjīʿ rates is a flicker.
- Both swing by the same rise, fall and glow gain (Ink Lab → Tarjīʿ), and a
  reciter's own **Glint brightness** scales both.

How long a hold lasts is heard, not assumed: the word's other letters take the
beat this reciter keeps in the verse, and the hold is what is left over. The ink
leads the voice; the light does not, so with light ink on the graph is followed
into the word's dry-down until the voice has left it.

## The effects

Red, green and blue stand for 611, 549 and 464 nm, and every effect gives each
channel the path its own wavelength would take.

| Dial | `LightInkTuning` | Shipped | What it is |
|---|---|---:|---|
| Warmth | `warmth` | 1 | How much of the theme's gold the light keeps. The repeat's orange has its own dial. |
| Definition | `definition` | 0.8 | How plainly a letter stands out of its own glow. It narrows the edge's falloff, takes most of the bloom that hugs the stroke, and stops the air at 0.3 of the letter's brightness however hard the voice drives the light. At 0 a held note fills the gaps between strokes. The wide glow, where the voice shows, stays, and so does the line of light the glass throws. |
| Repeat lightness | `repeatLight` | 0.5 | How light a repeat's orange is, from deep terracotta (0) to a light amber (1), even to the eye (Oklab). Its hue turns toward amber as it lightens: at one hue a lighter orange reads as peach (dropped once already, #834). Shipped it is `#F19356`. Its letters burn at full strength and its glow is its own colour. |
| Repeat saturation | `repeatSaturation` | 0.5 | 1 is all the orange the screen has, painful on a dark page; 0 is pale clay. |
| Colour fringe | `fringe` | 0.19 dp | Lateral chromatic aberration: red and blue spill either side of the stroke, only ever outward, so the letter is never short of a colour. |
| Dispersion | `spread` | 1.42 | The glow's spread scales with wavelength. Red reaches further, so the light is cool against the letter and warm at its rim. 1 is the physical ratio. |
| Corona | `corona` | 0.06 | The faint diffraction ring round a bright thing: a difference of two Gaussians, wider in red. |
| Corona radius | `coronaRadius` | 4.01 dp | Where that ring is brightest. |
| Glass | `glass` | 0.24 | The stroke as a rounded glass thread: a lit shoulder to the upper left and a thin caustic on the far side. Only ever adds light around the letter, so it cannot read as a shadow. |
| Film | `film` | 0.12 | Thin-film interference inside the stroke. Hue only: luminance is held, and the colours drift as the word dries. |
| Prism edge | `front` | 0.22 | Red leads and blue trails along the wash's soft edge. Zero at both ends, so an unread word is dark and a finished one is whole; full for the travel between. |
| Cooling | `cooling` | 0.2 | How much warmer the light turns as it goes out. |
| Voice climb | `held` | 0.26 | How far the climb moves the light. 1 swings as far as a tarjīʿ crest. |
| Ember | `ember` | 0.15 | The glow a repeated word keeps while its orange is held, as a share of a lit word's. |

Tuned by eye on a Pixel 10, December 2026.

## How a word is drawn

1. `LightInk.word(layout, x, y)` draws the word once at screen resolution, from
   the very part of a pixel it stands on, so its marks land on the page's. Then
   a background thread finds the distance to its outline and blurs it to five
   widths (`LightInkLevels`, 0.45 to 15 dp), packed in two bitmaps. Words are cached
   (16 MB), and the next few are warmed ahead of the reciter, one at a time.
   The thread runs just under the drawing, and builds one made-up letter as the
   reader opens (`prime`), which also compiles the one shader every word shares. As a cold background thread its first word took 4.9 s
   beside the verse's analysis, and every word said till then was the plain
   glimmer: blurrier, with none of these dials.
   The picture has room for all the word inks: a stop sign (ۖ) hangs past its
   box, by more the larger the text. Past the picture nothing is drawn (DECAL):
   clamped, a sign cut at the edge was drawn on as a bar while the word glowed.
2. Each frame, `lightInkWeights` works out on the CPU how much of each width
   each colour receives. Bloom, halo, veil and corona are all sums of the same
   six blurs, so wider light costs no extra sampling.
   Only what can be seen is shaded: up to where the wash has come, and no
   further out than the glow is worth a quarter of one step of 255 (`Word.margin`).
3. `assets/light-ink/ink.agsl` adds them up, applies the fringe, glass and
   film near the strokes, and masks everything with the reader's wash. It is
   drawn twice: `MODULATE` with what the page keeps, then `PLUS` with what the
   light brings. One source-over pass has one alpha for all three colours, so
   it cannot let blue leave a letter before red.

The three views (tiles, paragraph and Mushaf) take a lit word's colours and
strengths from one place, `ui/reader/WordLight.kt`.

A word falls back to the plain glimmer while its blurs are being made, on
Android 11–12, and when its layout runs over more than one line.

### Edges

A lit letter has no hard edge. The shader fades it along the distance to its
outline, over 2.5 px at a `definition` of 0 and about 1.5 px at 1, red reaching a little further than blue as in a real
glow (`EDGE`, `FLAME_EDGE`, and each one's `_CLEAR`). The outline is paper ink's
([PAPER_INK.md](PAPER_INK.md), `PaperInkOutline`): it runs between the pixels.
Never build an edge out of the glyph's own coverage, by stretching it or taking
the larger of two neighbours, and never lay a second coat of it over the page's
letter: each turns the half-covered pixels solid, and slanted marks step.

## Tuning

Ink Lab → **Light ink**, live on the reader. Settings → Developer → **Style Kit** →
Ink shows the same dials beside a specimen on both themes at once; **Hold the
light** freezes it at its peak. **Copy values** includes the light.

`tools/preview_light_ink.py` renders the plain glimmer and light ink on both themes with the
production shader, without a device. It mirrors `lightInkWeights`,
`lightInkCooling` and the front shift by hand; change both together.

## What to check

- On the brightest moment of a held note the eye of a mīm, a qāf and a ṣād is still
  dark, in white and in a repeat.
- No stair-steps along a slanted mark (a fatḥa), lit, washing or repeated.
- The wash keeps its soft, faded leading edge, and nothing lights ahead of it.
- No box edge at the largest corona radius, and none under neighbouring words.
- At reading distance the colour should be felt, not seen. If a word looks
  tinted, blurred or outlined, the dials are too high.
- Al-Dosari 1:7 ٱلضَّآلِّينَ climbs, trembles and steps down: the light should do all three, with no jump between them, and be brightest where he is.
- A repeat stays orange, with no salmon, brown or olive in its wash and no
  cream sliver along a mark.
- A joined pair (2:8 مَن يَقُولُ) brightens without a dip or a jump at the handoff.
- Words said again light over the ink the rewind left them, whether or not it ran.
