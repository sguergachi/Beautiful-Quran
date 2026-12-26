# Play on to the next chapter (#916)

Settings → Playback → **Play on to the next chapter** (off by default). The
reciter stays on Settings itself, under Reciter. When a chapter's
recitation plays out, the next chapter starts by itself, with its basmalah, in
the same reciter.

## Which chapter is next

The next chapter **in book order**, always. Pinning does not change it. (Pins
once formed a playlist — a pinned chapter handed to the next pin — but the
chapter that played next stopped matching the one the reader's NEXT footer and
the book named, and it was taken out.) The book's own end is the end:
playback stops after chapter 114.

The reader's NEXT footer and the page turn past a chapter's end follow the
same rule.

Pure rule: `chapterAfter` in `playback/ChapterOrder.kt` (tested in
`ChapterOrderTest`).

## How it fires

`PlayerUiState.finishedSurahId` is set when Media3 reaches `STATE_ENDED` and
cleared as soon as anything is loaded. `MainActivity` collects it and, with the
setting on, calls `readerViewModel.load(next, startPlaybackAtAyah = 1,
keepContent = true)` — exactly the path a tap on a chapter takes — then points
the sheet at the new chapter when one is open. The Continue place follows
because listening position is recorded by that same path.

Things that do not fire it: pausing, closing the session (`stop()`), a repeat
range or single-ayah loop (those never reach `STATE_ENDED`), a playback error.

## When another chapter is on the page (Android)

Decided by the user on 2026-12-26: autoplay never takes the page from a reader
who is on another chapter. Only the voice moves on.

- A reader sheet left on another chapter, on screen or behind Home:
  `ReaderViewModel.playOnElsewhere` starts the next chapter and loads nothing
  into the reader. The play bar and its pill follow the voice
  (`BackToPlaying.voiceElsewhere` holds them through the moment when nothing is
  loaded), and the pill is the way over. If the page is already on the next
  chapter, the voice simply arrives there.
- A Mushaf turned by hand to leaves the finished chapter is not on: the next
  chapter loads behind the leaf, and the leaf stays (`mushafHandOffLeavesLeaf`).

## Limits

- Autoplay is driven from the activity's view model. If Android destroys the
  activity while audio is still playing (swiped away from recents), the chapter
  finishes and playback stops there.
- In the **scroll** reader, with the app in the foreground on the finished
  chapter, the hand-off runs the NEXT footer's own transition (the list's end
  scrolls into view, the next chapter's header flies up, the verses rise in)
  and the next chapter starts only once it has landed. If the reader cannot
  take it (closed, backgrounded, no answer within a second) the chapter simply
  loads at once.
- In the **mushaf**, the hand-off turns the page (`chapterTurnLeaf`) when the
  next chapter opens within two leaves of the reader's, instead of jumping, and
  keeps follow on.

### Web

The web app has the same setting (`autoplayNextChapter` in
`web/src/data/settings.ts`) and the same book-order rule.
`PlayerState.finishedSurahId` marks a chapter that played out;
`appStore.playOn` answers it. A scroll reader open on the finished chapter
takes the hand-off (`chapterHandOff`, run by `ReaderChapterHost`): the NEXT
footer scrolls in, its transition runs, and the voice starts on arrival. With
no answer in a second, or anywhere else, the chapter loads at once and the
sheet on screen stays. The Mushaf opens the next chapter's page without
turning to it. A page in the background gets no animation frames, so there the
chapter loads on timers, and on iOS a silent clip holds the audio session open
until it speaks.

## Keeping the pins (hold to pin, grip to carry)

Pin order only orders the green band now (it no longer sets what plays next). Pins are managed on Home (`ui/home/PinReorder.kt`
holds the rules, `holdToPin` and `ReorderHandle` in `HomeScreen.kt` the hands).
Swiping a row to pin it was tried and dropped: horizontal swipes belong to
moving between screens.

- **Hold a row** to pin it (or unpin it, on the band), as ever: the row fills
  with wet ink and holding it full is the confirmation.
- **Hold the Continue pill** to pin (or unpin) the chapter it names, without
  scrolling to its row. Same gesture and ink; a tap still continues listening.
  Android and web (`web/src/ui/home/useHoldToPin.ts`).
- **Reorder from the band's head** *(hidden for now — `PinReorderOffered = false`
  in `PinReorder.kt`, since pin order no longer sets what plays next)*. The grips stick out, so they stay put
  away: the PINNED flag carries an icon-only button (up and down arrows,
  on the quiet ink rung secondary buttons use) at its right end, shown
  once two chapters are pinned. Tapping it brings every pinned row's grip
  out (three rules ending on the content edge) and the button shows a
  check; tapping it puts the grips away.
  **Drag a grip** to reorder: the row lifts at once in wet ink and follows
  the finger; the others make room and the list scrolls on near its ends.
  The order is stored when it is set down. Only the grip moves a row, so
  the row's own tap and hold keep their meanings.

TalkBack gets Pin / Unpin and — while the grips are out — Move up / Move
down actions; Shift+Enter still pins from a keyboard. Search lists chapters
in place off the band, so rows there have no grip and are tap-only.

## Pause between verses

Settings → Playback → **Pause between verses** (None, 1, 2, 3, 5 s or Auto;
`Settings.verseGapSeconds`). After each verse the recitation holds that long
in silence before the next begins, for repeating along or reflecting.

**Auto** (`VERSE_GAP_AUTO`, stored as -1) paces the silence by the verse's
translation: 300 ms a word (about 200 words a minute), at least 2 s, with no
ceiling (`verseGapMs`). It counts the whole translation whether or not it is
shown, and does not scale with playback speed.

With any pause chosen the page **stays on the verse just recited**, its words
still inked (`PreparedTimings.closingInfo`), until the next one is heard: the reader's early handoff (ink and camera lead) is off, and
a Mushaf leaf that ends on that verse does not turn early. A verse carried over
to the next leaf still turns mid-verse. Only the next verse's cover moves ahead
of the voice in Scroll: it lifts over the last half second of the silence
(`openingAyah`), so that verse's first word is not washing in under it.

How (`playback/VerseGap.kt`): the service's ExoPlayer is set to
`pauseAtEndOfMediaItems`, so it stops exactly at the end of every verse file,
and `VerseGapPlayer` (the session's player, a `ForwardingSimpleBasePlayer`)
starts it again after the gap. No silence is spliced into the audio, so the
files, their clocks and the word timings are untouched.

- The session reports **playing** through the gap (the app's controller, the
  ink, the notification and lock screen never see a pause), as a reciter's own
  pause would read.
- A repeated verse or range takes the gap before each pass: the controller's
  boundary monitor stands down and `VerseGapPlayer` seeks back once the
  silence is over. After a chapter's last verse the session reports ready, not
  ended, until the gap is done, so Play-on waits for it.
- Pause in the gap stays paused; play, a seek or a new chapter go on at once.
  Play there still turns a repeat back first, so the next verse is never heard.
- The labs take no pause, so their repeat keeps turning at its own mark
  (`repeatTurnsAfterSilence`).
- Emptying the queue ends the gap: Media3 allows an empty queue only as idle or
  ended.
  Any other pause (audio focus, headphones unplugged) ends the gap.
- A partial wake lock covers the gap, since the player lets its own go while
  paused and the screen may be off.
- No gap after the basmalah lead-in, in the Timings/Tarji labs (silence
  skipping off), or after a chapter's last verse unless Play-on carries on.

### Web

The web app has the same setting (Settings → Playback; `verseGapSeconds` in
`web/src/data/settings.ts`).

How (`web/src/playback/player.ts`, `verseGap.ts`): at a verse's audible end,
or at its clip's natural `ended` when the end was never measured, the
controller pauses the element and starts what follows after the gap. Play
intent stays on, so the Pause control and the ink hold through the silence, and
Media Session `playbackState` is declared `playing` for the lock screen.

- The finished verse stays current during the silence, and the next verse
  becomes current when it starts. Auto is `verseGapDurationMs`, the same rule.
- Any gap above zero keeps playback on the media-element path. Gapless-5 walks
  into the next clip by itself and has no join left to protect.
- On ayah repeat, the element's native `loop` is turned off, so each pass ends
  and takes the gap.
- Pause in the gap stays paused, and Play goes on to the next verse. A seek in
  the finished verse plays on from there. Next, previous or a new chapter end
  the gap.
- No gap after the basmalah, or after the last verse unless a repeat or Play-on
  carries on.
- On iOS the gap is a looping silent clip, not a pause: a locked iPhone does not
  let a paused page start again.
