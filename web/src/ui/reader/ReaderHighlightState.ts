import type { ActiveWord, RunsOnInto } from '../../data/models'
import type { PreparedTimings } from '../../shared/HighlightEngine'
import { BASMALAH_PLAYLIST_AYAH } from '../../shared/Basmalah'

export const FADE_LEAD_MS = 500
/** The camera's own, shorter lead (Android `InkEngine.DEFAULT_SCROLL_LEAD_MS`). */
export const SCROLL_LEAD_MS = 100

export interface ReaderHighlightInput {
  ayah: number
  /**
   * Heard media position (latency-corrected, no word lead). Drives ayah fade
   * lead so verse handoff stays with the voice.
   */
  positionMs: number
  /**
   * Karaoke query time (heard + ramped highlight lead). Drives active word.
   * Defaults to [positionMs] when omitted (tests / idle paths).
   */
  highlightPositionMs?: number
  /** How long past its timing the last word is held, so it ends with the voice (`readerLead`). */
  closingLeadMs?: number
  durationMs: number
  isPlaying: boolean
  ayahCount: number
  repeatRange: { first: number; last: number } | null
  /** A pause between verses: nothing moves ahead of the voice. */
  pausesAtVerseEnd?: boolean
  /** That pause comes after this verse, whose words stay read until it is over. */
  pauseFollows?: boolean
  /** The next verse's first word, when the reciter joins this verse to it and it plays on at once. */
  runsOnInto?: RunsOnInto | null
  /** The verse a pause between verses is about to open ([PlayerState.openingAyah]). */
  openingAyah?: number | null
  /** Seek-generation so replaying the same Active word restarts ink. */
  activation?: number
}

export interface ReaderHighlightState {
  activeWord: ActiveWord | null
  activeAyah: number | null
  /**
   * The verse the page should be on (Android `scrollFocusAyah`): the playing
   * one, advanced [SCROLL_LEAD_MS] before its last word ends.
   */
  scrollAyah: number | null
  /**
   * The next verse, near the end of a pause between verses: its cover lifts
   * ahead of its first word while [activeAyah], and with it the page, stays on
   * the verse just recited (Android `ReaderViewModel.openingAyah`).
   */
  openingAyah: number | null
  activeBasmalah: boolean
}

/**
 * Verse that owns karaoke ink. Focus may lead into the next verse before the
 * media item changes, so it must never be used as the ink owner.
 */
export function readerInkAyah(
  activeWord: ActiveWord | null | undefined,
  nowPlayingAyah: number | null | undefined,
): number | null {
  return activeWord?.ayah ?? nowPlayingAyah ?? null
}

/**
 * Whether [ayah] should run active-ayah ink policy: Upcoming prep on unread
 * words and recess-veil lift.
 *
 * The fade-lead focus target ([leadAyah]) is included so the *next* verse
 * softens before the audio item hands off. Without that, handoff flips the
 * veil and the first word's wash in the same frame — the directional ink
 * runs under a lifting paper cover and reads as "first word never animates".
 * Karaoke ownership stays with [inkAyah] / the active word alone.
 */
export function readerAyahInkPolicyActive(
  ayah: number,
  inkAyah: number | null | undefined,
  leadAyah: number | null | undefined,
  awaitingWordStart = false,
  openingAyah: number | null = null,
): boolean {
  return inkAyah === ayah || (!awaitingWordStart && (leadAyah === ayah || openingAyah === ayah))
}

/**
 * How long the page stays under the stream-wait cover (`data-stream-wait`)
 * once the buffer carries the voice again. Port of Android `StreamWaitRelease`:
 * the hold is for a starving stream, whose brief ready windows would strobe the
 * page between download bursts. Every seek buffers for a moment too, and
 * holding after those hid the opening word's ink on Back and on each replay.
 */
export class StreamWaitRelease {
  static readonly RELEASE_HOLD_MS = 700
  /** A cached seek is ready again well inside this; a download is not. */
  static readonly SEEK_DIP_MS = 300
  /** A stall this soon after the last one ended is the same stream running dry. */
  static readonly STARVING_WINDOW_MS = 10_000

  private engagedAt: number | null = null
  private lastStallEndedAt: number | null = null
  private starving = false

  /** Buffering put the page under the cover. */
  engaged(nowMs: number): void {
    if (this.engagedAt != null) return
    this.engagedAt = nowMs
    this.starving = this.lastStallEndedAt != null &&
      nowMs - this.lastStallEndedAt < StreamWaitRelease.STARVING_WINDOW_MS
  }

  /** A word tap took the cover off; its own download is no stall. */
  dropped(): void {
    this.engagedAt = null
  }

  /** The buffer carries the voice again: the hold before the page wakes. */
  holdMs(nowMs: number): number {
    if (this.engagedAt == null) return 0
    const stalled = nowMs - this.engagedAt >= StreamWaitRelease.SEEK_DIP_MS
    this.engagedAt = null
    if (stalled) this.lastStallEndedAt = nowMs
    return stalled && this.starving ? StreamWaitRelease.RELEASE_HOLD_MS : 0
  }
}

/**
 * A word tap's own wait, from the tap until the sought word is heard
 * (Android `WordTapVoiceWait`).
 *
 * The stream-wait cover is for a wait the reader did not choose; while a word
 * tap's own seek is loading the page keeps the ordinary recitation look. The
 * wait ends only once playback actually advances past the seek: a buffering
 * spell or the new ink generation lands it, and transport must be sounding
 * (`advances` is false while the browser's seek is still in flight, before its
 * buffering event arrives — releasing there let the cover flash on every tap).
 */
export class WordTapVoiceWait {
  private landed = false

  constructor(private readonly activation: number) {}

  /** True once the tapped performance is audibly playing. */
  heard(inkId: number, isPlaying: boolean, isBuffering: boolean, advances = true): boolean {
    if (inkId >= this.activation || isBuffering) this.landed = true
    return this.landed && isPlaying && !isBuffering && advances
  }
}

/**
 * Whether buffering puts the page under the stream-wait cover. A word tap's
 * own download is not that wait: until its sought word is heard the page keeps
 * the ordinary recitation look (Android `streamWaitEngages`).
 */
export function streamWaitEngages(isBuffering: boolean, wordTapAwaitingVoice: boolean): boolean {
  return isBuffering && !wordTapAwaitingVoice
}

/**
 * Pure playback-to-reader projection shared by every store tick. Keeping this
 * out of AppStore makes fade-lead and full ActiveWord identity unit-testable.
 */
export function readerHighlightState(
  input: ReaderHighlightInput,
  prepared: PreparedTimings | undefined,
): ReaderHighlightState {
  const activeBasmalah = input.ayah === BASMALAH_PLAYLIST_AYAH
  let activeAyah: number | null = activeBasmalah ? null : input.ayah
  if (
    !activeBasmalah &&
    activeAyah != null &&
    input.isPlaying &&
    !input.pausesAtVerseEnd &&
    input.durationMs > 0 &&
    activeAyah < input.ayahCount
  ) {
    const remaining = input.durationMs - input.positionMs
    const stopsAtRepeatEnd = input.repeatRange != null && activeAyah >= input.repeatRange.last
    if (remaining >= 0 && remaining <= FADE_LEAD_MS && !stopsAtRepeatEnd) {
      activeAyah += 1
    }
  }

  let scrollAyah: number | null = activeBasmalah ? null : input.ayah
  const endMs = prepared?.segments[prepared.segments.length - 1]?.endMs || input.durationMs
  if (
    scrollAyah != null &&
    input.isPlaying &&
    !input.pausesAtVerseEnd &&
    endMs > 0 &&
    scrollAyah < input.ayahCount &&
    !(input.repeatRange != null && scrollAyah >= input.repeatRange.last) &&
    endMs - input.positionMs <= SCROLL_LEAD_MS
  ) {
    scrollAyah += 1
  }

  let activeWord: ActiveWord | null = null
  if (!activeBasmalah && input.ayah > 0) {
    const queryMs = input.highlightPositionMs ?? input.positionMs
    const closingLeadMs = input.closingLeadMs ?? 0
    const lit = prepared?.activeInfo(queryMs, closingLeadMs)
    const info = lit ?? (input.pauseFollows ? prepared?.closingInfo(queryMs) : null)
    if (info) {
      const runsOn = lit && info.nextPosition == null ? input.runsOnInto : null
      // Where the next verse's first letter begins to be said, this word is over.
      const metMs = runsOn?.meetingMs && runsOn.meetingMs[0] > info.startMs ? runsOn.meetingMs[0] : Infinity
      // Words before the last end where the next begins, as far ahead of the
      // voice as they started; the last has only the voice to end with.
      const lead = info.nextPosition == null && metMs === Infinity ? closingLeadMs : 0
      activeWord = {
        ayah: input.ayah,
        wordPosition: info.position,
        durationMs: Math.max(0, Math.min(info.holdEndMs + lead, metMs) - info.startMs),
        startMs: info.startMs,
        spokenMs: Math.max(0, Math.min(info.endMs + lead, metMs) - info.startMs),
        isRepeat: info.isRepeat,
        highWater: info.highWater,
        repeatStart: info.repeatStart,
        nextWordPosition: info.nextPosition ?? null,
        nextDurationMs: info.nextHoldMs ?? null,
        activation: input.activation ?? 0,
        ...(lit && queryMs < metMs ? null : { finished: true }),
        ...(runsOn ? { runsOnInto: runsOn } : null),
      }
    }
  }
  const openingAyah = input.isPlaying && !activeBasmalah && input.openingAyah === input.ayah + 1
    ? input.openingAyah
    : null
  return { activeWord, activeAyah, scrollAyah, openingAyah, activeBasmalah }
}

/** Full visible identity; unlike the old abbreviated key, no metadata is lost. */
export function readerHighlightKey(state: ReaderHighlightState): string {
  const word = state.activeWord
  return [
    state.activeAyah ?? '-',
    state.scrollAyah ?? '-',
    state.openingAyah ?? '-',
    state.activeBasmalah,
    word?.ayah ?? '-',
    word?.wordPosition ?? '-',
    word?.durationMs ?? '-',
    word?.startMs ?? '-',
    word?.spokenMs ?? '-',
    word?.isRepeat ?? '-',
    word?.finished ?? false,
    word?.runsOnInto?.ayah ?? '-',
    word?.runsOnInto?.meetingMs?.join('-') ?? '-',
    word?.highWater ?? '-',
    word?.repeatStart ?? '-',
    word?.activation ?? 0,
  ].join(':')
}
