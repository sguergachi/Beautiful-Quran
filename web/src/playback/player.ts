import { tarjiSignal } from './tarjiSignal'
import { steadyOutputLag } from './clockSample'
import { backRestartsVerse } from './backSeek'
/**
 * Audio playback controller — HTMLAudioElement + Media Session.
 *
 * Desktop browsers promote a preloaded standby element at verse joins. iOS
 * deliberately keeps one persistent element and changes its HTTPS source:
 * WebKit supports one media stream reliably, while dual-element/blob promotion
 * can wedge its playback pipeline. [AudioPrefetcher] still warms upcoming URLs.
 * That element never ends and never rests while a recitation is under way
 * ([holdSilence], [elementLoops]): a locked iPhone does not let it start again.
 *
 * On computers the default join path is Gapless-5 (HTML5 + Web Audio hybrid) at
 * 1×. Phones never use it: Web Audio does not outlive a locked screen. Non-1×
 * speeds use the dual-element path so [HTMLMediaElement.preservesPitch] keeps
 * natural voice (Gapless-5 Web Audio rate-change always shifts pitch).
 * [setGapless5Enabled] is the developer preference; effective transport also
 * depends on speed. HighlightEngine still receives per-ayah positionMs either way.
 *
 * `isPlaying` is set on play *intent* (before canplay / `HTMLMediaElement.play`)
 * so reader chrome can recede on the tap rather than after the buffer fills.
 *
 * Polls position for HighlightEngine; publishes only on word boundaries upstream.
 */
import {
  type Reciter,
  type SurahContent,
} from '../data/models'
import { BASMALAH_PLAYLIST_AYAH, surahOpensWithBasmalahPreface } from '../shared/Basmalah'
import { AudioPrefetcher } from './audioPrefetch'
import { MIN_END_TRIM_S } from './audioBounds'
import { VERSE_FADE_IN_MS } from './audioFade'
import { Gapless5Backend } from './gapless5Backend'
import { isIOSMediaEnvironment, needsLockScreenAudio } from './iosMedia'
import { JoinCoordinator } from './joinCoordinator'
import {
  HAVE_FUTURE_DATA,
  MediaElementTransport,
  type AudioElementFactory,
} from './mediaElementTransport'
import { PlaybackStallWatchdog } from './playbackStallWatchdog'
import { peekPlaylistNextIndex } from './playlistNext'
import { LOCK_SCREEN_ARTWORK, MediaSessionBridge, browserMediaSession } from './mediaSessionBridge'
import { wantsGapless5Transport } from './gaplessPolicy'
import { isVerseClipUrl } from './verseClips'
import { buildPlaylist, type PlaylistItem } from './playlistPlan'
import { PLAYBACK_MESSAGES, describePlaybackError } from './playbackErrors'
import { RepeatBackGrace } from './repeatBackGrace'
import { silentClipUrl } from './silence'
import { FADE_LEAD_MS } from '../ui/reader/ReaderHighlightState'
import { verseGapDurationMs, verseGapFollows } from './verseGap'

export { wantsGapless5Transport } from './gaplessPolicy'

export interface NowPlaying {
  surahId: number
  ayah: number // 0 = basmalah preface
  reciterId: number
}

export interface PlayerState {
  /** Authoritative seeks and performance restarts; never inferred by the highlight core. */
  /** Actual transport advancement, separate from optimistic play intent. */
  advances?: boolean
  clockRevision?: number
  inkGeneration?: number
  nowPlaying: NowPlaying | null
  isPlaying: boolean
  /** True while fetching / waiting for enough audio to play (Android parity). */
  isBuffering: boolean
  positionMs: number
  /** `performance.now()` when [positionMs] was read; the two are only ever set together. */
  positionReadAtMs?: number
  /** Wall time between the transport's clock and the ear, where the browser does not account for it. */
  outputLagMs?: number
  durationMs: number
  speed: number
  repeatMode: 'off' | 'ayah' | 'surah' | 'range'
  repeatRange: { first: number; last: number } | null
  error: string | null
  /** The chapter whose recitation has just played out; cleared once anything plays or loads. */
  finishedSurahId?: number | null
  /** The next verse, once the silence before it is nearly over (Settings → Playback). */
  openingAyah?: number | null
}

type Listener = (state: PlayerState) => void

const initial: PlayerState = {
  nowPlaying: null,
  clockRevision: 0,
  inkGeneration: 0,
  isPlaying: false,
  isBuffering: false,
  positionMs: 0,
  durationMs: 0,
  speed: 1,
  repeatMode: 'off',
  repeatRange: null,
  error: null,
  finishedSurahId: null,
}

/** How soon before ayah end we insist the next clip has been fetched. */
const JOIN_PREP_REMAINING_S = 4

/** Silent-stall recoveries before we surface a hard stop. */
const STALL_RECOVERY_ATTEMPTS = 3

/**
 * While an autoplay src swap is in flight, ignore this many pause events from
 * the active element (load/pause races can fire more than once).
 */
const PAUSE_SUPPRESS_EVENTS = 3

/** How long a tap waits for the whole clip before streaming it instead. */
const CLIP_WAIT_MS = 4_000

const LAST_SURAH = 114

/** An element that must not reach its natural end is moved on this long before it. */
const END_GUARD_S = 0.05

/** How long the next chapter may take before the silence held for it stops. */
const NEXT_CHAPTER_WAIT_MS = 15_000

/** A verse that will not download with the screen locked is asked for again this often… */
const LOCKED_RETRY_MS = 2_000
/** …and for this long. */
const LOCKED_RETRY_LIMIT_MS = 180_000

interface PlayIndexOptions {
  quiet?: boolean
  fadeIn?: boolean
  /** Where in the verse to begin. The verse's opening is never heard first. */
  startMs?: number
}

export class PlayerController {
  private state: PlayerState = { ...initial }
  private listeners = new Set<Listener>()
  private playlist: PlaylistItem[] = []
  private index = 0
  private surahId = 0
  private reciter: Reciter | null = null
  private content: SurahContent | null = null
  private tickTimer: number | null = null
  private gaplessTimer: number | null = null
  private readonly prefetcher: AudioPrefetcher
  private readonly transport: MediaElementTransport
  private readonly joins: JoinCoordinator
  /** Bumps on every playIndex entry so a superseded load aborts after awaits. */
  private playToken = 0
  private programmedSeek: { targetMs: number; atMs: number } | null = null
  private readonly stallWatchdog = new PlaybackStallWatchdog()
  private readonly mediaSession: MediaSessionBridge
  /** True while performing the pause/play cycle that revives frozen Safari audio. */
  private recoveringStall = false
  /** Prevents rAF + `ended` from advancing the same audible boundary twice. */
  private gaplessAdvancing = false
  /**
   * The playlist index has moved on but the active element still holds the
   * previous clip (its source is being fetched). A position read then is the
   * old clip's, a few seconds in, published under the new verse: the ink
   * lit whichever word of the new verse that time fell in, then jumped back
   * to the first.
   */
  private awaitingClip = false
  /** The element is looping silence, not a verse; always with [awaitingClip]. */
  private silent = false
  private silenceTimer: ReturnType<typeof setTimeout> | null = null
  /** Where the clip being loaded begins; a seek made while it loads moves it. */
  private startMs = 0
  /** Clips already re-fetched once after the browser could not decode them. */
  private readonly refetched = new Set<string>()
  private readonly backGrace = new RepeatBackGrace()
  /** Setting: the next chapter follows this one (only decides the last verse's pause). */
  private playsOn = false
  /**
   * Remaining pause events to ignore while swapping `src` during autoplay.
   * Consumed by the `pause` listener (and cleared when playback resumes).
   * A single-shot flag was not enough: load()/pause races can emit twice and
   * the second would clear isPlaying mid-join.
   */
  private pauseSuppressRemaining = 0
  /**
   * Developer preference for Gapless-5 joins (Settings). Effective use also
   * requires 1× speed — see [wantsGapless5Transport].
   */
  private gapless5Preferred = false
  /** Live transport: Gapless-5 when preferred and speed is 1×. */
  private gapless5Enabled = false
  /**
   * Built once and kept while the media elements play: the library never lets
   * go of an instance (its tick timer and global registry entry outlive it).
   */
  private gapless5: Gapless5Backend | null = null
  /** Serializes transport swaps when speed is cycled quickly. */
  private transportChain: Promise<void> = Promise.resolve()
  /** The pause between verses (Settings → Playback): seconds, or [VERSE_GAP_AUTO]; 0 is none. */
  private verseGapSetting = 0
  /** Setting: a repeating chapter drops its basmalah once it has been heard. */
  private skipRepeatedBasmalah = true
  private basmalahHeard = false
  /**
   * The silence after a verse, while it holds. Play intent stays on and the
   * finished verse stays current; [timer] then carries on into what follows.
   * A pause in the silence clears [timer] but keeps the hold, so Play goes
   * straight on to the next verse rather than replaying the tail of this one.
   */
  private verseGap: { timer: number | null; openingTimer: number | null } | null = null

  constructor(
    prefetcher: AudioPrefetcher = new AudioPrefetcher(),
    singleElementPlayback = isIOSMediaEnvironment(),
    mediaSession: MediaSession | null = browserMediaSession(),
    createAudio?: AudioElementFactory,
    /** Every speed plays through a media element, never Web Audio. */
    private readonly elementOnly = needsLockScreenAudio(),
  ) {
    if (singleElementPlayback && typeof navigator !== 'undefined') {
      const session = (navigator as Navigator & { audioSession?: { type: string } }).audioSession
      if (session) session.type = 'playback'
    }
    this.prefetcher = prefetcher
    // Elements emit asynchronously: the `pause` of one just parked for
    // Gapless-5 arrives when it no longer speaks for playback.
    const live = (handle: () => void) => () => {
      if (!this.gapless5Enabled && !this.silent) handle()
    }
    this.transport = new MediaElementTransport(
      singleElementPlayback,
      {
        timeUpdate: live(() => {
          this.onTime()
          this.maybePrepJoin()
          // A hidden page gets no animation frames to find the verse's end in.
          this.maybeAdvanceAtAudibleEnd()
        }),
        ended: () => void this.onEnded(),
        seeking: live(() => {
          const pending = this.programmedSeek
          if (pending && performance.now() - pending.atMs < 1000 &&
              Math.abs(pending.targetMs - this.positionMs) < 100) {
            this.programmedSeek = null
            return
          }
          // Native loop seeking is authoritative even if background throttling
          // missed the end of the clip. An arbitrary position poll cannot do this.
          if (!this.active.loop || this.awaitingClip) return
          if (this.nativeAyahLoop()) this.onVerseLooped()
          // The clip ran out before the verse was moved on: this is its end.
          else if (!this.gaplessAdvancing && this.positionMs < 1000 &&
              this.state.positionMs > this.positionMs + 250) void this.advanceAfterClip()
        }),
        play: live(() => {
          // Suppressed pauses run on to `playing`: a clip can be asked to play
          // while the swap that brought it is still settling.
          this.patch({ isPlaying: true, error: null })
        }),
        playing: live(() => {
          this.pauseSuppressRemaining = 0
          this.setBuffering(false)
          this.patch({ isPlaying: true, error: null })
          this.mediaSession.arm()
        }),
        pause: live(() => this.onMediaPause()),
        waiting: live(() => this.setBuffering(true)),
        // Only the download has stalled. With enough in hand the voice carries on.
        stalled: live(() => {
          if (this.active.readyState < HAVE_FUTURE_DATA) this.setBuffering(true)
        }),
        error: live(() => this.onMediaError()),
        loadedMetadata: live(() => {
          this.patch({ durationMs: Math.round((this.active.duration || 0) * 1000) })
        }),
        canPlayThrough: live(() => {
          this.setBuffering(false)
          void this.prepareStandby()
        }),
      },
      createAudio,
    )
    this.joins = new JoinCoordinator(this.transport, prefetcher)
    this.mediaSession = new MediaSessionBridge(
      {
        play: () => void this.play(),
        pause: () => this.pause(),
        previous: () => void this.prev(),
        next: () => void this.next(),
      },
      mediaSession,
    )
  }

  private get active(): HTMLAudioElement {
    return this.transport.active
  }

  private get standby(): HTMLAudioElement | null {
    return this.transport.standby
  }

  private onMediaPause() {
    // The element pauses itself for the verse gap (and at a clip's natural
    // end just before it); play intent holds through the silence.
    // At a clip's natural end `ended` follows and decides what comes next.
    if (this.recoveringStall || this.gaplessAdvancing || this.verseGap || this.active.ended) return
    if (this.pauseSuppressRemaining > 0) {
      this.pauseSuppressRemaining--
      return
    }
    this.patch({ isPlaying: false })
  }

  private onMediaError() {
    this.setBuffering(false)
    const item = this.playlist[this.index]
    // A cached copy that does not decode would fail on every visit: drop it
    // and fetch the clip once more.
    const code = this.active.error?.code
    if (item && !this.awaitingClip && (code === 3 || code === 4) && !this.refetched.has(item.url)) {
      this.refetched.add(item.url)
      const { isPlaying, positionMs } = this.state
      // The start that is failing must not report it, nor stop what follows;
      // Play or a move meanwhile fetches the verse for itself.
      const token = ++this.playToken
      this.awaitingClip = true
      this.startMs = positionMs
      void this.prefetcher.forget(item.url).then(() => {
        if (token === this.playToken) return this.playIndex(this.index, isPlaying, { fadeIn: false, startMs: this.startMs })
      })
      return
    }
    if (item?.ayah === BASMALAH_PLAYLIST_AYAH) {
      void this.playIndex(this.index + 1, this.state.isPlaying)
      return
    }
    this.patch({
      error: describePlaybackError(this.active.error, 'media element error'),
      isPlaying: false,
    })
  }

  private setBuffering(isBuffering: boolean) {
    if (this.state.isBuffering === isBuffering) return
    this.patch({ isBuffering })
  }

  private beginPauseSuppress() {
    this.pauseSuppressRemaining = PAUSE_SUPPRESS_EVENTS
  }

  /**
   * In the last few seconds of an ayah, insist the next clip has been fetched.
   * Desktop then has a warm blob; iOS has a cache-warmed HTTPS request.
   */
  private maybePrepJoin() {
    if (this.gapless5Enabled) return
    const duration = this.active.duration
    if (!Number.isFinite(duration) || duration <= 0) return
    const remaining = duration - this.active.currentTime
    if (remaining > JOIN_PREP_REMAINING_S) return
    // Prefer join readiness over whole-surah warm bandwidth/CPU.
    this.prefetcher.pauseWarm()
    const nextIndex = this.peekNextIndex({ forStandby: true })
    if (nextIndex == null) return
    const url = this.playlist[nextIndex]?.url
    if (!url || this.prefetcher.isWarm(url)) {
      void this.prepareStandby()
      return
    }
    void this.prefetcher.ensure(url).then(() => {
      void this.prepareStandby()
    })
  }

  /** Native ayah repeat has begun the verse again. */
  private onVerseLooped() {
    this.notePerformance()
    this.onTime()
    const ayah = this.playlist[this.index]?.ayah
    if (ayah != null) this.backGrace.record(ayah, ayah)
  }

  subscribe(fn: Listener): () => void {
    this.listeners.add(fn)
    fn(this.state)
    return () => this.listeners.delete(fn)
  }

  getState(): PlayerState {
    return this.state
  }

  /** Dismiss the notice without changing playback or the selected verse. */
  clearError() {
    this.patch({ error: null })
  }

  get positionMs(): number {
    if (this.gapless5Enabled && this.gapless5) {
      return this.gapless5.getPositionMs()
    }
    if (this.silent) return this.state.positionMs
    return Math.round(this.active.currentTime * 1000)
  }

  /** Whether the experimental Gapless-5 join engine is active. */
  isGapless5Enabled(): boolean {
    return this.gapless5Enabled
  }

  /**
   * Developer preference for Gapless-5 joins. Effective only at 1× speed so
   * non-1× playback can keep natural pitch on the media-element path.
   * Reloads the playlist into the selected transport and resumes when possible.
   */
  async setGapless5Enabled(enabled: boolean): Promise<void> {
    this.gapless5Preferred = enabled
    await this.applyGapless5Transport()
  }

  /**
   * Apply the live Gapless-5 transport (or dual-element fallback). Idempotent.
   * Queued so rapid speed taps cannot interleave two swaps.
   */
  private applyGapless5Transport(): Promise<void> {
    const run = this.transportChain.then(() => this.applyGapless5TransportLocked())
    this.transportChain = run.then(
      () => undefined,
      () => undefined,
    )
    return run
  }

  /** Gapless-5 loads remote HTTPS URLs itself; a range-sourced verse only exists as a fetched blob. */
  private wantsGapless5(): boolean {
    return !this.elementOnly && !this.reciter?.rangeSourced && wantsGapless5Transport(
      this.gapless5Preferred,
      this.state.speed,
      this.verseGapSetting,
    )
  }

  private async applyGapless5TransportLocked(): Promise<void> {
    if (this.wantsGapless5() && !this.gapless5Enabled) {
      // Prefetch the JS chunk only. Constructing Gapless5 creates AudioContext;
      // that must wait for a Play tap (Firefox blocks autoplay otherwise).
      this.gapless5 ??= this.createGapless5Backend()
      try {
        await this.gapless5.preloadModule()
      } catch {
        // Offline before the chunk was cached: the media elements play on, and
        // the next change of speed or reciter tries again.
        return
      }
    }
    // Everything is read here, after the wait and with none below it: speed,
    // pause, seek, chapter and reciter may all have changed meanwhile, and a
    // copy taken earlier put the old ones back (1.25 on the button, 1× aloud).
    const enabled = this.wantsGapless5()
    if (this.gapless5Enabled === enabled) return

    const playing = this.state.isPlaying
    const startMs = this.awaitingClip ? this.startMs : this.positionMs

    this.playToken++
    this.pauseSuppressRemaining = 0
    this.recoveringStall = false
    this.gaplessAdvancing = false
    this.awaitingClip = false
    this.stopTick()
    this.setBuffering(false)

    this.gapless5Enabled = enabled
    if (enabled) {
      this.joins.cancelFades()
      this.joins.stop()
      this.mediaSession.setPlaying(playing)
    } else {
      this.gapless5?.clear()
      this.mediaSession.setPlaying(null)
    }

    if (!this.content || !this.reciter || this.playlist.length === 0) {
      this.patch({ isPlaying: false })
      return
    }
    this.transport.setSpeed(this.state.speed)
    await this.playIndex(this.index, playing, { fadeIn: false, startMs })
  }

  private createGapless5Backend(): Gapless5Backend {
    return new Gapless5Backend({
      onTime: (positionMs, durationMs, index) => {
        if (!this.gapless5Enabled) return
        if (index >= 0 && index !== this.index) {
          this.syncGapless5Index(index, positionMs, durationMs)
        } else if (index === this.index) {
          this.patch({ positionMs, durationMs })
        }
      },
      onPlay: () => {
        if (!this.gapless5Enabled) return
        this.patch({ isPlaying: true, error: null })
        this.setBuffering(false)
        this.startTick()
      },
      onPause: () => {
        if (!this.gapless5Enabled) return
        this.stopTick()
        this.patch({ isPlaying: false })
      },
      onIndex: (index) => this.syncGapless5Index(
        index, this.gapless5?.getPositionMs() ?? 0, this.gapless5?.getDurationMs() ?? 0, true,
      ),
      onLoop: () => {
        if (this.gapless5Enabled) this.onVerseLooped()
      },
      onFinishedAll: () => {
        if (!this.gapless5Enabled) return
        const next = this.peekNextIndex()
        const last = this.playlist[this.index]
        if (next != null && last && this.gapless5) {
          this.gapless5.goto(next, true)
          this.syncGapless5Index(next, 0, this.gapless5.getDurationMs(), true)
          this.backGrace.record(last.ayah, this.playlist[next]!.ayah)
          return
        }
        this.setBuffering(false)
        this.stopTick()
        this.finishRecitation()
      },
      onError: (message) => {
        if (!this.gapless5Enabled) return
        this.setBuffering(false)
        if (this.playlist[this.index]?.ayah === BASMALAH_PLAYLIST_AYAH) {
          void this.playIndex(this.index + 1, this.state.isPlaying)
          return
        }
        this.patch({ error: message, isPlaying: false })
      },
      // The look-ahead lost this verse; by now the network may be back.
      onFailedTrack: (index) => {
        if (this.gapless5Enabled) void this.playIndex(index, this.state.isPlaying)
      },
      // A call, a pulled output: the voice has stopped,
      // and the library's own clock would carry the ink on without it.
      onInterrupted: () => {
        if (this.gapless5Enabled && this.state.isPlaying) this.pause()
      },
      onBuffering: (buffering) => {
        if (this.gapless5Enabled) this.setBuffering(buffering)
      },
    })
  }

  /** Apply Gapless-5 auto-advance; wrap range-repeat when it walks past last. */
  private syncGapless5Index(index: number, positionMs = 0, durationMs = 0, force = false) {
    if (!this.gapless5Enabled || index < 0 || index >= this.playlist.length) return

    let wrapped = false
    const from = this.playlist[this.index]
    if (this.state.repeatMode === 'range' && this.state.repeatRange) {
      const item = this.playlist[index]
      if (item && item.ayah > this.state.repeatRange.last) {
        const first = this.playlist.findIndex(
          (p) => p.ayah === this.state.repeatRange!.first,
        )
        if (first >= 0) {
          this.gapless5?.goto(first, true)
          index = first
          wrapped = true
          positionMs = this.gapless5?.getPositionMs() ?? 0
          durationMs = this.gapless5?.getDurationMs() ?? 0
        }
      }
    }

    if (index === this.index && !wrapped && !force) return
    this.notePerformance()
    this.backGrace.clear()
    this.index = index
    const item = this.playlist[index]
    if (!item) return
    if (wrapped && from) this.backGrace.record(from.ayah, item.ayah)
    this.patch({
      nowPlaying: {
        surahId: this.surahId,
        ayah: item.ayah,
        reciterId: this.reciter?.id ?? 0,
      },
      // The new verse starts its own clock. Left out, the last position of
      // the verse before it was published under this one until the next
      // time update: the ink took whichever word of the new verse that time
      // fell in, and the highlight clock then held it there while it settled.
      positionMs,
      durationMs,
      error: null,
    })
    this.updateMediaSession()
    this.schedulePrefetch()
  }

  private patch(partial: Partial<PlayerState>) {
    const before = this.state
    const wasPlaying = before.isPlaying
    this.state = { ...this.state, ...partial }
    if ('positionMs' in partial) this.state.positionReadAtMs = performance.now()
    if (this.state.isPlaying) {
      this.state.finishedSurahId = null
      if (this.playlist[this.index]?.ayah === BASMALAH_PLAYLIST_AYAH) this.basmalahHeard = true
    }
    // WebAudio gives the lock screen no element to read the state from.
    if (this.gapless5Enabled && wasPlaying !== this.state.isPlaying) {
      this.mediaSession.setPlaying(this.state.isPlaying)
    }
    this.state = { ...this.state, advances: this.state.isPlaying && !this.state.isBuffering &&
      (this.gapless5Enabled ? this.gapless5?.isAdvancing() === true :
        !this.awaitingClip && !this.active.paused && !this.active.seeking && this.active.readyState >= HAVE_FUTURE_DATA) }
    // Read while sounding and kept while not: a pause does not change the route.
    this.state.outputLagMs = !this.gapless5Enabled ? 0 : !this.state.advances ? before.outputLagMs ?? 0
      : steadyOutputLag(before.outputLagMs ?? 0, this.gapless5?.getOutputLatencyMs() ?? 0)
    // A clock that starts, stops or changes pace holds its position as of now.
    // Left with the time it was read, a resume would count the wait as recitation.
    if (this.state.advances !== before.advances || this.state.speed !== before.speed) {
      this.state.positionReadAtMs = performance.now()
    }
    tarjiSignal.setClock(this.playlist[this.index]?.url ?? '', this.state.positionMs, this.state.isPlaying, this.reciter?.id ?? 0, this.state.speed)
    for (const fn of this.listeners) fn(this.state)
  }

  private onTime() {
    // Between naming the next verse and its clip reaching the element, the
    // element still holds the clip before it. Its time is not this verse's.
    if (this.awaitingClip) return
    this.patch({
      positionMs: this.positionMs,
      durationMs: this.gapless5Enabled && this.gapless5
        ? this.gapless5.getDurationMs()
        : Math.round((this.active.duration || 0) * 1000),
    })
  }

  /**
   * Position poll aligned to the display refresh (rAF) while playing so
   * highlight / ink stay at ≥60 fps. Stopped on pause — no idle wakeups.
   */
  private startTick() {
    this.stopTick()
    if (this.gapless5Enabled) {
      const loop = () => {
        if (!this.state.isPlaying) {
          this.tickTimer = null
          return
        }
        if (this.gapless5) {
          const idx = this.gapless5.getIndex()
          if (idx >= 0 && idx !== this.index) {
            this.syncGapless5Index(idx, this.gapless5.getPositionMs(), this.gapless5.getDurationMs())
          }
        }
        this.onTime()
        this.tickTimer = window.requestAnimationFrame(loop)
      }
      this.tickTimer = window.requestAnimationFrame(loop)
      return
    }
    this.stallWatchdog.reset(this.active.currentTime, performance.now())
    const loop = (nowMs: number) => {
      if (!this.state.isPlaying) {
        this.tickTimer = null
        return
      }
      this.onTime()
      this.maybeAdvanceAtAudibleEnd()
      this.detectSilentStall(nowMs)
      this.tickTimer = window.requestAnimationFrame(loop)
    }
    this.tickTimer = window.requestAnimationFrame(loop)
    this.scheduleGaplessBoundary()
  }

  /**
   * Mobile Safari can leave an audio element looking playable while its clock
   * is frozen and emit none of the normal buffering events. Surface buffering
   * and reproduce the user's effective pause/play workaround automatically.
   */
  private detectSilentStall(nowMs: number) {
    const duration = this.active.duration
    const isNearEnd =
      Number.isFinite(duration) && duration > 0 && duration - this.active.currentTime < 0.15
    const stalled = this.stallWatchdog.observe({
      positionS: this.active.currentTime,
      nowMs,
      isPlaying: this.state.isPlaying,
      isBuffering: this.state.isBuffering,
      isVisible: typeof document === 'undefined' || document.visibilityState !== 'hidden',
      isNearEnd,
    })
    if (stalled) void this.recoverSilentStall()
  }

  private async recoverSilentStall() {
    if (this.recoveringStall || !this.state.isPlaying) return
    const token = this.playToken
    this.recoveringStall = true
    this.setBuffering(true)
    this.beginPauseSuppress()
    try {
      for (let attempt = 0; attempt < STALL_RECOVERY_ATTEMPTS; attempt++) {
        if (token !== this.playToken || !this.state.isPlaying) return
        try {
          this.active.pause()
          await this.active.play()
          if (token !== this.playToken || !this.state.isPlaying) return
          this.setBuffering(false)
          this.stallWatchdog.reset(this.active.currentTime, performance.now())
          return
        } catch {
          // Retry after a brief settle — one failed play() is common after
          // backgrounding; only hard-stop after the budget is spent.
          if (attempt + 1 >= STALL_RECOVERY_ATTEMPTS) break
          await new Promise<void>((r) => globalThis.setTimeout(r, 120 * (attempt + 1)))
        }
      }
      if (token !== this.playToken) return
      this.stopTick()
      this.setBuffering(false)
      this.patch({
        isPlaying: false,
        error: PLAYBACK_MESSAGES.stalled,
      })
    } finally {
      this.recoveringStall = false
    }
  }

  private stopTick() {
    if (this.tickTimer != null) {
      window.cancelAnimationFrame(this.tickTimer)
      this.tickTimer = null
    }
    if (this.gaplessTimer != null) {
      window.clearTimeout(this.gaplessTimer)
      this.gaplessTimer = null
    }
  }

  private playlistUrls(): string[] {
    return this.playlist.map((p) => p.url)
  }

  private schedulePrefetch() {
    const urls = this.playlistUrls()
    const next = this.peekNextIndex({ forStandby: true })
    this.prefetcher.readAhead(urls, this.index, next)
    const reciterId = this.reciter?.id ?? 0
    tarjiSignal.prepare(urls.slice(this.index, this.index + 2), reciterId, this.prefetcher)
    if (this.gapless5Enabled) return
    void this.prepareAudioBounds(this.index)
    if (next != null) void this.prepareAudioBounds(next)
    void this.prepareStandby()
  }

  /** Decode only the current/next warm blobs; failures retain ordinary playback. */
  private async prepareAudioBounds(index: number): Promise<void> {
    const item = this.playlist[index]
    if (!item) return
    await this.joins.prepareBounds(item, () => this.scheduleGaplessBoundary())
  }

  /**
   * EveryAyah files carry encoded quiet on both sides. At the measured audible
   * end of the current clip, start the next verse immediately — skip the padded
   * silence and do not fade-out-then-fade-in (that sequence was the audible gap
   * between ayahs). Prefer a warm standby promote; otherwise load next early
   * rather than sitting in silence until natural `ended`.
   */
  private maybeAdvanceAtAudibleEnd() {
    if (this.gapless5Enabled || this.gaplessAdvancing || this.verseGap || this.awaitingClip || !this.state.isPlaying) return
    // The element repeats the verse by itself.
    if (this.nativeAyahLoop()) return
    if (!this.crossedClipEnd()) return
    if (this.verseGapApplies()) {
      this.holdVerseGap()
      return
    }

    const next = this.peekNextIndex({ forStandby: false })
    if (next == null) {
      // Nothing follows, and this element would loop rather than end.
      if (this.transport.singleElement) void this.advanceAfterClip()
      return
    }
    const nextItem = this.playlist[next]
    if (!nextItem) return

    // Dual-element: wait only if standby is still loading the wrong index.
    // Do not require next-clip bounds — seek-to-audible-start is best-effort.
    if (
      this.standby != null &&
      !this.joins.isStandbyReady(next) &&
      this.prefetcher.isWarm(nextItem.url)
    ) {
      // Blob is warm but element not ready — kick prepare and try again next tick.
      void this.prepareStandby()
      return
    }

    const fromIndex = this.index
    this.gaplessAdvancing = true
    this.prefetcher.pauseWarm()
    void (async () => {
      let advanced = false
      const moving = this.advanceTo(next)
      const token = this.playToken
      try {
        await moving
        advanced = this.index === next && this.state.isPlaying
      } finally {
        this.gaplessAdvancing = false
        // If advance failed, fall through so a dropped natural `ended` cannot
        // leave us silent on the padded tail.
        if (!advanced && token === this.playToken && this.state.isPlaying && this.index === fromIndex) {
          const ended =
            this.active.ended ||
            (Number.isFinite(this.active.duration) &&
              this.active.duration > 0 &&
              this.active.currentTime >= this.active.duration - 0.05)
          if (ended || this.crossedClipEnd()) {
            void this.advanceAfterClip()
            return
          }
        }
        this.scheduleGaplessBoundary()
        this.prefetcher.resumeWarm()
      }
    })()
  }

  /** Where the clip is left for the next one, or null to let it end by itself. */
  private clipEndS(): number | null {
    const duration = this.active.duration
    if (!Number.isFinite(duration) || duration <= 0) return null
    const bounds = this.joins.boundsFor(this.playlist[this.index])
    if (bounds && duration - bounds.endS >= MIN_END_TRIM_S) return bounds.endS
    return this.transport.singleElement ? duration - END_GUARD_S : null
  }

  private crossedClipEnd(): boolean {
    const endS = this.clipEndS()
    return endS != null && this.active.currentTime >= endS
  }

  /** Timer-backed boundary so a short trim window cannot fall between rAFs. */
  private scheduleGaplessBoundary() {
    if (this.gapless5Enabled) return
    if (this.gaplessTimer != null) window.clearTimeout(this.gaplessTimer)
    this.gaplessTimer = null
    if (!this.state.isPlaying || this.gaplessAdvancing || this.verseGap || this.awaitingClip || this.nativeAyahLoop()) return
    const endS = this.clipEndS()
    if (endS == null) return
    const remainingS = Math.max(0, endS - this.active.currentTime)
    const delayMs = Math.max(8, remainingS / Math.max(0.1, this.state.speed) * 1_000)
    const expectedIndex = this.index
    this.gaplessTimer = window.setTimeout(() => {
      this.gaplessTimer = null
      this.maybeAdvanceAtAudibleEnd()
      if (this.index === expectedIndex && this.state.isPlaying && !this.gaplessAdvancing) {
        this.scheduleGaplessBoundary()
      }
    }, delayMs)
  }

  private seekActiveToAudibleStart(index: number) {
    const startS = this.joins.boundsFor(this.playlist[index])?.startS ?? 0
    if (this.active.currentTime < startS) this.placeActive(startS * 1000)
  }

  /**
   * Load the next playlist item into the standby element (blob URL when warm).
   * Safe to call repeatedly; superseded work is ignored by JoinCoordinator.
   */
  private async prepareStandby(): Promise<void> {
    if (this.gapless5Enabled) return
    const nextIndex = this.peekNextIndex({ forStandby: true })
    if (nextIndex == null) {
      this.joins.clearStandby()
      return
    }
    const item = this.playlist[nextIndex]!
    await this.joins.prepareStandby(
      nextIndex,
      item,
      this.state.speed,
      () => this.scheduleGaplessBoundary(),
    )
  }

  /**
   * Next playlist index after the current item, honouring surah/range wrap.
   * Returns null when playback should stop, or when ayah-repeat is looping
   * the current clip (standby should stay empty).
   */
  private peekNextIndex(opts: { forStandby?: boolean } = {}): number | null {
    return peekPlaylistNextIndex(
      this.playlist.map((p) => p.ayah),
      this.index,
      {
        repeatMode: this.state.repeatMode,
        repeatRange: this.state.repeatRange,
        forStandby: opts.forStandby,
        skipLeadIn: this.skipRepeatedBasmalah && this.basmalahHeard,
      },
    )
  }

  /**
   * Build playlist from [startAyah]. When startAyah is 1 and the surah opens
   * with a basmalah preface, prepend the dedicated basmalah clip. Mid-surah
   * starts (word taps) skip the preface.
   *
   * [opts.warm] defaults true for play-from paths; openSurah passes false so
   * the sheet peel is not competing with a whole-surah MP3 warm.
   * [opts.quiet] skips Media Session / nowPlaying churn on chapter open.
   */
  loadSurah(
    content: SurahContent,
    reciter: Reciter,
    startAyah = 1,
    opts: { warm?: boolean; quiet?: boolean } = {},
  ) {
    // The chapter on screen has been replaced: whatever was playing has ended.
    this.endVerseGap()
    this.stopTick()
    // Played on to from the chapter before: its silence holds until this speaks.
    const playedOnTo = this.silent && this.state.finishedSurahId === content.surah.id - 1
    if (this.silent && !playedOnTo) this.dropSilence()
    if (this.gapless5Enabled) this.gapless5?.clear()
    else if (playedOnTo) { /* keep the element sounding */ }
    else if (!this.active.paused) this.active.pause()
    if (this.state.isPlaying || this.state.isBuffering) this.patch({ isPlaying: false, isBuffering: false })
    this.loadPlaylist(content, reciter, startAyah, opts.warm !== false)
    void this.playIndex(0, /*autoplay*/ false, { quiet: opts.quiet === true })
    if (!opts.quiet) this.updateMediaSession()
  }

  /** Point the queue at [content]; the caller says what it plays. */
  private loadPlaylist(content: SurahContent, reciter: Reciter, startAyah: number, warm = true) {
    this.playToken++
    this.content = content
    this.reciter = reciter
    this.surahId = content.surah.id
    this.state = { ...this.state, finishedSurahId: null }
    this.playlist = buildPlaylist(content, reciter, startAyah)
    this.index = 0
    this.basmalahHeard = false
    this.joins.clearStandby()
    this.gapless5?.clear()
    if (this.gapless5Enabled && !this.wantsGapless5()) {
      this.gapless5Enabled = false
      this.mediaSession.setPlaying(null)
    } else if (!this.gapless5Enabled && this.wantsGapless5()) {
      // Back on a reciter Gapless-5 can load: let the preference take effect again.
      void this.applyGapless5Transport()
    }
    const urls = this.playlistUrls()
    // Always read-ahead the opening window; whole-surah warm is optional, and
    // an empty one drops what is left of the chapter before.
    this.prefetcher.resumeWarm()
    this.prefetcher.warmSurah(warm ? urls : [])
    this.prefetcher.readAhead(urls, -1) // include index 0 as "next" from -1
  }

  /** Start (or resume) from a specific ayah; optionally skip basmalah. */
  async playFrom(ayah: number, includeBasmalah = ayah === 1) {
    if (!this.content || !this.reciter) return
    const start = includeBasmalah && ayah === 1 ? 1 : Math.max(1, ayah)
    this.loadPlaylist(this.content, this.reciter, start)
    if (!includeBasmalah || ayah > 1) {
      const idx = this.playlist.findIndex((p) => p.ayah === ayah)
      if (idx >= 0) this.index = idx
    }
    await this.playIndex(this.index, true)
  }

  /**
   * Seek to [positionMs] within [ayah] and play — Android `seekToWordAndPlay`.
   * Word taps never include the basmalah preface. Range-repeat is kept when
   * [ayah] is inside the loop; jumping outside abandons it.
   */
  async seekToWordAndPlay(ayah: number, positionMs: number) {
    if (!this.content || !this.reciter) return
    const range = this.state.repeatRange
    const keepRange =
      this.state.repeatMode === 'range' &&
      range != null &&
      ayah >= range.first &&
      ayah <= range.last
    if (this.state.repeatMode === 'range' && !keepRange) {
      this.patch({ repeatMode: 'off', repeatRange: null })
      this.active.loop = this.elementLoops()
    }

    const np = this.state.nowPlaying
    const sameSession =
      np != null &&
      np.surahId === this.surahId &&
      np.reciterId === this.reciter.id

    let idx = sameSession ? this.playlist.findIndex((p) => p.ayah === ayah) : -1
    const startMs = Math.max(0, positionMs)
    if (!sameSession || idx < 0) {
      // Fresh load or ayah outside a truncated mid-surah playlist.
      this.loadPlaylist(this.content, this.reciter, Math.max(1, ayah))
      idx = this.playlist.findIndex((p) => p.ayah === ayah)
      if (idx < 0) return
      await this.playIndex(idx, true, { startMs })
      return
    }

    if (this.index !== idx || np.ayah !== ayah) {
      await this.playIndex(idx, true, { startMs })
      return
    }
    // The place first, then the voice. A word of the finished verse, tapped in
    // its silence, is played from there: the seek ends the gap.
    this.seekMs(startMs)
    if (!this.state.isPlaying) await this.play()
  }

  private async playIndex(
    i: number,
    autoplay = true,
    opts: PlayIndexOptions = {},
  ) {
    // Any move (the gap's own continuation included) ends the silence. The
    // element is already paused, so a load that does not play says so here.
    if (this.verseGap) {
      this.endVerseGap(true)
      if (!autoplay) this.patch({ isPlaying: false })
    }
    // Kept into the verse it announced; a move anywhere else withdraws it.
    if (this.state.openingAyah != null && this.playlist[i]?.ayah !== this.state.openingAyah) {
      this.patch({ openingAyah: null })
    }
    if (i < 0 || i >= this.playlist.length) {
      this.setBuffering(false)
      this.patch({ isPlaying: false })
      return
    }
    this.notePerformance()
    this.backGrace.clear()
    const startMs = Math.max(0, opts.startMs ?? 0)
    this.startMs = startMs
    if (this.gapless5Enabled) {
      await this.playIndexGapless5(i, autoplay, opts)
      return
    }
    const token = ++this.playToken
    const quiet = opts.quiet === true
    this.joins.cancelFades()
    if (!opts.fadeIn) this.active.volume = 1

    // Fast path: standby already holds this index — swap and play immediately.
    if (
      autoplay &&
      this.joins.isStandbyReady(i)
    ) {
      this.joins.promoteStandby(i)
      this.index = i
      this.awaitingClip = false
      if (startMs > 0) this.placeActive(startMs)
      else this.seekActiveToAudibleStart(i)
      this.active.volume = opts.fadeIn ? 0 : 1
      // Intent before await play() so chrome recess does not wait on the
      // media element (and so a mid-await pause still sees isPlaying).
      this.publishNowPlaying({ playing: true, startMs })
      this.active.loop = this.elementLoops()
      // Prefer transport helper so defaultPlaybackRate stays in sync.
      this.transport.setSpeed(this.state.speed)
      this.updateMediaSession()
      try {
        this.setBuffering(false)
        await this.active.play()
        if (token !== this.playToken) return
        if (!this.state.isPlaying) {
          if (!opts.fadeIn) return
          // An ended/pause event from the retiring clip can land between the
          // standby promotion and play() resolution. The token proves that no
          // user pause superseded this automatic join.
          this.patch({ isPlaying: true, error: null })
        }
        if (opts.fadeIn) {
          void this.joins.fade(this.active, 'in', VERSE_FADE_IN_MS)
        }
        this.startTick()
        this.schedulePrefetch()
        this.prefetcher.resumeWarm()
      } catch (e) {
        if (token !== this.playToken) return
        this.active.volume = 1
        this.setBuffering(false)
        this.patch({
          error: describePlaybackError(e, 'play failed'),
          isPlaying: false,
        })
      }
      return
    }

    this.index = i
    this.awaitingClip = true
    const item = this.playlist[i]!
    // Quiet chapter-open: set nowPlaying without a store fan-out storm — patch
    // once after src is assigned. Loud path publishes intent immediately.
    if (!quiet) {
      this.publishNowPlaying({ playing: autoplay, startMs })
      this.updateMediaSession()
    } else {
      // Still record identity for the next Play tap without emitting yet.
      const nextNow = {
        surahId: this.surahId,
        ayah: item.ayah,
        reciterId: this.reciter?.id ?? 0,
      }
      this.state = {
        ...this.state,
        nowPlaying: nextNow,
        positionMs: startMs,
        positionReadAtMs: performance.now(),
        error: null,
      }
    }
    // Show the spinner while we fetch the clip before assigning its source.
    if (autoplay && !this.prefetcher.isWarm(item.url)) {
      this.setBuffering(true)
      // The verse that was left must not go on reciting under the new one.
      if (this.transport.singleElement) this.holdSilence()
      else if (!this.active.paused) {
        this.beginPauseSuppress()
        this.active.pause()
      }
    }
    // Quiet open: prefer the resolved source immediately; warm in background.
    // A range-sourced verse has no playable remote URL: it must be fetched (and cut) first.
    const warmedSrc = quiet && !isVerseClipUrl(item.url)
      ? this.prefetcher.resolveSrc(item.url)
      : await this.clipSource(item.url, token)
    if (token !== this.playToken) return
    // User may have paused while warming.
    if (autoplay && !this.state.isPlaying) {
      // The element still holds the verse before; Play loads this one again.
      this.setBuffering(false)
      return
    }
    // iOS gets one persistent media element and an ordinary HTTPS source.
    // The read-ahead fetch above warms the browser HTTP cache, while avoiding
    // WebKit's fragile blob-media and multi-element playback paths.
    // With the screen locked or no network, the copy in hand is the one that
    // is sure to start.
    const local = isVerseClipUrl(item.url) || (this.prefetcher.isWarm(item.url) && (pageHidden() || navigator.onLine === false))
    const src = this.transport.singleElement && !local ? item.url : warmedSrc
    if (quiet && this.silent) {
      // Still [awaitingClip]: Play fetches the verse, over the silence.
      this.patch({ durationMs: 0 })
      this.schedulePrefetch()
      return
    }

    // Only suppress the pause→isPlaying:false sync when we intend to keep
    // playing after the src swap. Quiet loads (openSurah) must still clear it.
    if (autoplay) this.beginPauseSuppress()
    this.clearSilence()
    this.transport.loadActive({
      src,
      loop: this.elementLoops(),
      playbackRate: this.state.speed,
      volume: opts.fadeIn ? 0 : 1,
    })
    this.awaitingClip = false
    if (this.startMs > 0) this.placeActive(this.startMs)
    if (quiet) {
      // One emit after src assign — listeners see nowPlaying without a second
      // mid-mount patch from publishNowPlaying.
      this.patch({
        nowPlaying: {
          surahId: this.surahId,
          ayah: item.ayah,
          reciterId: this.reciter?.id ?? 0,
        },
        positionMs: this.startMs,
        durationMs: Math.round((this.active.duration || 0) * 1000),
        error: null,
      })
      void this.prefetcher.ensure(item.url)
      this.schedulePrefetch()
      return
    }
    this.patch({
      durationMs: Math.round((this.active.duration || 0) * 1000),
    })
    this.schedulePrefetch()

    if (autoplay) {
      // Re-assert after the src swap — pause listener may have raced, and
      // chrome must stay recessed through canplay.
      this.patch({ isPlaying: true, error: null })
      try {
        // Asked for in the same task the last clip stopped in: iOS does not
        // grant it later to a locked page. A start inside the verse waits for
        // its place instead, so that the opening is never heard.
        const started = this.transport.singleElement && this.startMs === 0 ? this.active.play() : null
        started?.catch(() => {})
        if (this.active.readyState < HAVE_FUTURE_DATA) {
          this.setBuffering(true)
          await this.transport.waitForCanPlay()
        }
        if (token !== this.playToken || !this.state.isPlaying) {
          this.setBuffering(false)
          return
        }
        // After canplay: src/load can leave rate at 1 even when state.speed is
        // a restored 0.75. Cycling speed worked because it set rate on ready
        // media — do that here so the first Play is already correct.
        this.transport.setSpeed(this.state.speed)
        if (this.startMs > 0) this.placeActive(this.startMs)
        else this.seekActiveToAudibleStart(i)
        await (started ?? this.active.play())
        if (token !== this.playToken) return
        if (!this.state.isPlaying) {
          if (!opts.fadeIn) return
          this.patch({ isPlaying: true, error: null })
        }
        if (opts.fadeIn) {
          void this.joins.fade(this.active, 'in', VERSE_FADE_IN_MS)
        }
        this.setBuffering(false)
        this.startTick()
        this.prefetcher.resumeWarm()
      } catch (e) {
        if (token !== this.playToken) return
        this.active.volume = 1
        this.setBuffering(false)
        if (this.playlist[this.index]?.ayah === BASMALAH_PLAYLIST_AYAH) {
          void this.playIndex(this.index + 1)
          return
        }
        this.patch({
          error: describePlaybackError(e, 'play failed'),
          isPlaying: false,
        })
      }
    } else {
      this.setBuffering(false)
    }
  }

  /** The whole clip when it arrives in time, else its remote stream. */
  private async clipSource(url: string, token: number): Promise<string> {
    if (this.transport.singleElement && pageHidden()) {
      // Nothing is on screen to press Play again: outlast a lost connection
      // under the silence rather than stop on it.
      const until = performance.now() + LOCKED_RETRY_LIMIT_MS
      while (token === this.playToken && pageHidden() && performance.now() < until) {
        const kept = await this.prefetcher.ensure(url)
        if (kept) return kept
        await new Promise((resolve) => globalThis.setTimeout(resolve, LOCKED_RETRY_MS))
      }
    }
    const whole = this.prefetcher.ensure(url)
    // A range-sourced verse has no stream to fall back on.
    if (isVerseClipUrl(url)) return (await whole) ?? url
    let timer: ReturnType<typeof setTimeout> | undefined
    const late = new Promise<null>((resolve) => {
      timer = globalThis.setTimeout(() => resolve(null), CLIP_WAIT_MS)
    })
    const src = await Promise.race([whole, late])
    globalThis.clearTimeout(timer)
    return src ?? this.prefetcher.resolveSrc(url)
  }

  /**
   * Keep a single element sounding, silently, while it has no verse to give.
   * [limitMs] ends it if nothing comes.
   */
  private holdSilence(limitMs?: number) {
    this.awaitingClip = true
    if (!this.silent || this.active.paused) {
      this.silent = true
      this.transport.loadActive({ src: silentClipUrl(), loop: true, playbackRate: 1, volume: 1 })
      this.active.play().catch(() => {})
    }
    if (this.silenceTimer != null) globalThis.clearTimeout(this.silenceTimer)
    this.silenceTimer = limitMs == null ? null : globalThis.setTimeout(() => {
      if (this.silent && !this.state.isPlaying) this.active.pause()
    }, limitMs)
  }

  private clearSilence() {
    this.silent = false
    if (this.silenceTimer != null) globalThis.clearTimeout(this.silenceTimer)
    this.silenceTimer = null
  }

  /** Stop the silence; the element still needs its verse. */
  private dropSilence() {
    if (!this.silent) return
    this.active.pause()
    this.clearSilence()
  }

  /** Move the element without its `seeking` reading as a native loop. */
  private placeActive(ms: number) {
    if (Math.abs(this.active.currentTime * 1000 - ms) < 1) return
    this.programmedSeek = { targetMs: ms, atMs: performance.now() }
    this.active.currentTime = ms / 1000
  }

  /** Gapless-5 path for [playIndex] — same nowPlaying / Media Session contract. */
  private async playIndexGapless5(
    i: number,
    autoplay: boolean,
    opts: PlayIndexOptions,
  ) {
    const token = ++this.playToken
    const quiet = opts.quiet === true
    const startMs = Math.max(0, opts.startMs ?? 0)
    let backend = this.gapless5
    if (!backend) {
      backend = this.createGapless5Backend()
      this.gapless5 = backend
    }

    this.index = i
    const item = this.playlist[i]!
    if (!quiet) {
      this.publishNowPlaying({ playing: autoplay, startMs })
      this.updateMediaSession()
    } else {
      this.state = {
        ...this.state,
        nowPlaying: {
          surahId: this.surahId,
          ayah: item.ayah,
          reciterId: this.reciter?.id ?? 0,
        },
        positionMs: startMs,
        positionReadAtMs: performance.now(),
        error: null,
      }
    }

    if (autoplay) this.setBuffering(true)

    try {
      // Firefox: AudioContext must be created/resumed on the user-gesture stack.
      // Prefer bootSync (module preloaded when the flag was enabled) so we never
      // await import() before constructing the context.
      if (!backend.isReady()) {
        if (!backend.bootSync()) {
          await backend.ensureReady()
          if (token !== this.playToken) return
        }
      }
      // Kick resume immediately while still in the play-tap call stack.
      if (autoplay) void backend.resumeContext()

      backend.syncPlaylist(this.playlist, this.prefetcher)
      backend.applyRepeat(this.state.repeatMode)
      backend.setSpeed(this.state.speed)
      backend.startAt(startMs)
      // Warm HTTP cache (never pass blob: to Gapless-5 — breaks HTML5 path).
      void this.prefetcher.ensure(item.url)
      this.schedulePrefetch()

      if (quiet) {
        this.patch({
          nowPlaying: {
            surahId: this.surahId,
            ayah: item.ayah,
            reciterId: this.reciter?.id ?? 0,
          },
          positionMs: startMs,
          durationMs: backend.getDurationMs(),
          error: null,
        })
        this.setBuffering(false)
        return
      }

      if (autoplay) {
        // playToken is the only cancel signal — do not re-check isPlaying after
        // the library's stop/unload callbacks; those used to abort every start.
        if (token !== this.playToken) return
        // HTML5 element path starts here under the play gesture; WebAudio
        // promotes once decode finishes (Gapless-5 hybrid).
        backend.goto(i, true)
        this.startTick()
        this.prefetcher.resumeWarm()
      } else {
        backend.goto(i, false)
        this.setBuffering(false)
      }
    } catch (e) {
      if (token !== this.playToken) return
      this.setBuffering(false)
      this.patch({
        error: describePlaybackError(e, 'play failed'),
        isPlaying: false,
      })
    }
  }

  /**
   * Publish the current playlist item as nowPlaying.
   * When [opts.playing] is true, also set isPlaying immediately (play intent)
   * so UI chrome does not wait on buffer / `HTMLMediaElement.play()`.
   */
  private publishNowPlaying(opts: { playing?: boolean; startMs?: number } = {}) {
    const item = this.playlist[this.index]
    this.patch({
      nowPlaying: item
        ? {
            surahId: this.surahId,
            ayah: item.ayah,
            reciterId: this.reciter?.id ?? 0,
          }
        : null,
      positionMs: opts.startMs ?? 0,
      durationMs: Math.round((this.active.duration || 0) * 1000),
      error: null,
      ...(opts.playing ? { isPlaying: true } : {}),
    })
  }

  async toggle() {
    if (!this.playlist.length) return
    // Prefer play-intent state over the media element: optimistic isPlaying
    // can be true while still paused/buffering, and a second tap must pause
    // immediately (including mid-buffer).
    if (this.state.isPlaying) {
      this.pause()
      return
    }
    await this.play()
  }

  pause() {
    // Bump playToken so any in-flight playIndex / waitForCanPlay aborts without
    // restarting audio after the user already paused.
    this.playToken++
    // Paused in the silence: stay paused there, and go on from it on Play.
    if (this.verseGap) {
      this.clearVerseGapTimer()
      this.mediaSession.setPlaying(null)
    }
    // User intent to stop wins — never let a pending swap suppress this pause.
    this.pauseSuppressRemaining = 0
    this.recoveringStall = false
    this.joins.cancelFades()
    this.prefetcher.resumeWarm()
    if (this.gapless5Enabled) {
      this.gapless5?.pause()
    } else {
      this.active.pause()
    }
    this.setBuffering(false)
    this.stopTick()
    // Explicit — do not wait for the 'pause' event (none fires if play() never
    // started after an optimistic isPlaying).
    this.patch({ isPlaying: false, openingAyah: null })
  }

  async play() {
    if (!this.playlist.length) return
    if (this.verseGap) {
      // Play in the silence goes on at once to what follows the verse.
      this.endVerseGap(true)
      this.patch({ isPlaying: true, error: null })
      await this.continueAfterVerse()
      return
    }
    this.joins.cancelFades()
    // The reciter may have changed while nothing was sounding.
    this.updateMediaSession()
    // Recede chrome / flip the transport on the tap, before canplay.
    this.patch({ isPlaying: true, error: null })
    if (this.gapless5Enabled) {
      // Already on this track (pause mid-ayah): resume without gotoTrack, which
      // would restart the clip from the beginning.
      const backend = this.gapless5
      if (backend?.isReady() && backend.getIndex() === this.index && !backend.currentFailed()) {
        const token = ++this.playToken
        this.startTick()
        try {
          void backend.resumeContext()
          backend.setSpeed(this.state.speed)
          backend.play()
          if (token !== this.playToken || !this.state.isPlaying) return
          this.setBuffering(false)
          this.prefetcher.resumeWarm()
        } catch (e) {
          if (token !== this.playToken) return
          this.setBuffering(false)
          this.stopTick()
          this.patch({
            isPlaying: false,
            error: describePlaybackError(e, 'play failed'),
          })
        }
        return
      }
      // Cold start / new index — playIndex owns the playToken and must not
      // await full-surah work before starting audio (autoplay gesture).
      await this.playIndexGapless5(this.index, true, { startMs: this.positionMs })
      return
    }
    if (this.awaitingClip) {
      // Paused before the clip arrived: the element still holds another verse.
      await this.playIndex(this.index, true, { startMs: this.startMs })
      return
    }
    const token = ++this.playToken
    // Start the rAF position loop immediately so ink stays live even while
    // the media element is still warming (optimistic play intent).
    this.startTick()
    try {
      if (this.active.readyState < HAVE_FUTURE_DATA) {
        this.setBuffering(true)
        await this.transport.waitForCanPlay()
      }
      if (token !== this.playToken || !this.state.isPlaying) return
      // Restored non-1× must stick on resume of a quiet-open clip too.
      this.transport.setSpeed(this.state.speed)
      this.seekActiveToAudibleStart(this.index)
      await this.active.play()
      if (token !== this.playToken || !this.state.isPlaying) return
      this.setBuffering(false)
      this.startTick()
    } catch (e) {
      if (token !== this.playToken) return
      this.setBuffering(false)
      this.stopTick()
      this.patch({
        isPlaying: false,
        error: describePlaybackError(e, 'play failed'),
      })
    }
  }

  async next() {
    this.endVerseGap(true)
    // Media-session / UI next always advances (ayah-repeat only loops on ended).
    const next = this.peekNextIndex({ forStandby: false })
    if (next == null) {
      if (this.gapless5Enabled) this.gapless5?.pause()
      else this.active.pause()
      this.patch({ isPlaying: false })
      return
    }
    await this.playIndex(next, true)
  }

  /** Just after a repeat wrapped, Back means the verse it wrapped from. Answers once. */
  consumeRepeatBackAyah(): number | null {
    return this.backGrace.take(this.state.nowPlaying?.ayah)
  }

  async prev(voiceStartMs = 0) {
    const last = this.consumeRepeatBackAyah()
    if (last != null) {
      await this.playIndex(this.playlist.findIndex((p) => p.ayah === last), this.state.isPlaying)
      return
    }
    if (backRestartsVerse(this.positionMs, voiceStartMs)) {
      this.seekMs(0)
      return
    }
    const prev = this.index - 1
    if (prev < 0) {
      this.seekMs(0)
      return
    }
    await this.playIndex(prev, true)
  }

  /** Seek to [ayah] at [positionMs] within the loaded playlist (Android `seekTo`). */
  async seekToAyah(ayah: number, positionMs = 0) {
    let idx = this.playlist.findIndex((p) => p.ayah === ayah)
    const autoplay = this.state.isPlaying
    const startMs = Math.max(0, positionMs)
    // Mid-surah playlists (Continue / word-tap) may omit earlier ayahs — rebuild.
    if (idx < 0) {
      if (!this.content || !this.reciter) return
      this.loadPlaylist(this.content, this.reciter, Math.max(1, ayah))
      idx = this.playlist.findIndex((p) => p.ayah === ayah)
      if (idx < 0) return
      await this.playIndex(idx, autoplay, { startMs })
      return
    }
    if (this.index !== idx) await this.playIndex(idx, autoplay, { startMs })
    else this.seekMs(startMs)
  }

  /** Restart the chapter-opening basmalah clip (no-op when the playlist has none). */
  seekToBasmalah() {
    void this.seekToAyah(BASMALAH_PLAYLIST_AYAH, 0)
  }

  /** Seek to [ayah] in the loaded playlist and play from its start. */
  async playLoadedFromAyah(ayah: number) {
    const startAtBasmalah =
      ayah === 1 &&
      this.content != null &&
      surahOpensWithBasmalahPreface(this.content.surah.id)
    const target = startAtBasmalah ? BASMALAH_PLAYLIST_AYAH : ayah
    let idx = this.playlist.findIndex((p) => p.ayah === target)
    if (idx < 0) {
      // Truncated playlist — rebuild from the requested ayah (Android always
      // has the full chapter loaded; web may have started mid-surah).
      await this.playFrom(ayah, startAtBasmalah)
      return
    }
    await this.playIndex(idx, true)
  }

  async seekToWord(ayah: number, positionMs: number) {
    await this.seekToAyah(ayah, positionMs)
  }

  private notePerformance() {
    this.state = { ...this.state, clockRevision: (this.state.clockRevision ?? 0) + 1,
      inkGeneration: (this.state.inkGeneration ?? 0) + 1 }
  }

  seekMs(ms: number) {
    this.notePerformance()
    this.backGrace.clear()
    if (this.gapless5Enabled) {
      this.gapless5?.seekMs(ms)
      this.onTime()
      return
    }
    if (this.verseGap && this.silent) {
      // The finished verse has left the element: bring it back at that place.
      void this.playIndex(this.index, this.state.isPlaying, { startMs: ms })
      return
    }
    this.startMs = Math.max(0, ms)
    if (this.awaitingClip) {
      this.patch({ positionMs: this.startMs })
      return
    }
    // A seek within the finished verse during its silence plays on from there.
    const resumeFromGap = this.verseGap != null && this.state.isPlaying
    this.endVerseGap()
    this.programmedSeek = { targetMs: Math.max(0, ms), atMs: performance.now() }
    this.active.currentTime = Math.max(0, ms / 1000)
    this.onTime()
    if (resumeFromGap) {
      void this.play()
      return
    }
    this.scheduleGaplessBoundary()
  }

  setSpeed(speed: number) {
    this.transport.setSpeed(speed)
    this.patch({ speed })
    this.scheduleGaplessBoundary()
    // Non-1× → media path (preservesPitch); 1× → Gapless-5 if preferred.
    void this.applyGapless5Transport()
  }

  /** Apply a repeat-sheet choice, preserving a live utterance inside its range. */
  async applyRepeat(mode: PlayerState['repeatMode'], range: PlayerState['repeatRange']) {
    if (!this.content || !this.reciter) return
    const total = this.content.surah.ayahCount
    const bounds = mode === 'range' && range ? {
      first: Math.max(1, Math.min(total, Math.trunc(range.first))),
      last: Math.max(1, Math.min(total, Math.trunc(range.last))),
    } : null
    if (bounds) bounds.last = Math.max(bounds.first, bounds.last)
    const current = this.state.nowPlaying?.surahId === this.surahId
      ? this.state.nowPlaying.ayah : this.playlist[this.index]?.ayah ?? 1
    const inside = bounds != null && this.state.isPlaying && current >= bounds.first && current <= bounds.last
    const target = bounds && !inside ? bounds.first : current
    const position = bounds && !inside ? 0 : this.state.positionMs
    const autoplay = bounds != null || this.state.isPlaying
    const requiredStart = mode === 'surah' ? 1 : bounds?.first
    const full = requiredStart != null && !this.playlist.some(item => item.ayah === requiredStart)
    this.setRepeatMode(mode === 'range' && !bounds ? 'off' : mode, bounds)
    if (full) {
      this.playlist = buildPlaylist(this.content, this.reciter, 1)
      this.joins.clearStandby()
    }
    const index = this.playlist.findIndex(item => item.ayah === target)
    if (index >= 0 && (full || bounds && !inside)) {
      await this.playIndex(index, autoplay, { fadeIn: false, startMs: position })
    }
  }

  setRepeatMode(mode: PlayerState['repeatMode'], range: PlayerState['repeatRange'] = null) {
    this.backGrace.clear()
    this.patch({ repeatMode: mode, repeatRange: range })
    if (!this.silent) this.active.loop = this.elementLoops()
    this.gapless5?.applyRepeat(mode)
    // Standby target may change when entering/leaving range or surah repeat.
    void this.prepareStandby()
  }

  stop() {
    this.endVerseGap()
    this.playToken++
    this.pauseSuppressRemaining = 0
    this.recoveringStall = false
    this.clearSilence()
    this.joins.cancelFades()
    this.joins.stop()
    this.gapless5?.clear()
    this.prefetcher.resumeWarm()
    this.prefetcher.warmSurah([])
    this.awaitingClip = false
    this.backGrace.clear()
    this.playlist = []
    this.index = 0
    this.stopTick()
    // Sync survives a dismissed session and rejects lower revisions as stale.
    // Keep counters cumulative for this controller; the next play rearms ink.
    this.patch({
      ...initial,
      speed: this.state.speed,
      clockRevision: this.state.clockRevision,
      inkGeneration: this.state.inkGeneration,
    })
    this.mediaSession.clear()
  }

  private async onEnded() {
    if (this.gapless5Enabled || this.gaplessAdvancing || this.awaitingClip) return
    await this.advanceAfterClip()
  }

  /** Shared advance used by natural `ended` and the gapless safety net. */
  private async advanceAfterClip() {
    if (this.verseGap) return
    if (this.verseGapApplies()) {
      this.holdVerseGap()
      return
    }
    if (this.state.repeatMode === 'ayah') {
      // Prefer native loop; this is a fallback if loop was unset.
      this.active.currentTime = 0
      this.onVerseLooped()
      await this.active.play()
      return
    }
    const next = this.peekNextIndex({ forStandby: false })
    if (next == null) {
      this.setBuffering(false)
      this.finishRecitation()
      return
    }
    // If the next ayah is not warm yet, keep the play button spinning rather
    // than going silent at the verse boundary.
    const nextUrl = this.playlist[next]?.url
    if (nextUrl && !this.prefetcher.isWarm(nextUrl)) {
      this.setBuffering(true)
    }
    await this.advanceTo(next)
  }

  /** The recitation carries itself on to [next], remembering a repeat's wrap for Back. */
  private advanceTo(next: number): Promise<void> {
    const from = this.index
    const last = this.playlist[from]
    // Full volume — sequential join fades created an audible hole between ayahs.
    const moving = this.playIndex(next, true, { fadeIn: false })
    if (next <= from && last) this.backGrace.record(last.ayah, this.playlist[next]!.ayah)
    return moving
  }

  /** The chapter has played out by itself (never a pause, a stop or an error). */
  private finishRecitation() {
    if (!this.gapless5Enabled) {
      this.stopTick()
      if (this.transport.singleElement && this.playsOn && this.surahId < LAST_SURAH) this.holdSilence(NEXT_CHAPTER_WAIT_MS)
      else this.active.pause()
      if (this.transport.singleElement) {
        // Stopped short of its end, the element would not begin again by
        // itself: Play loads the verse afresh, from its opening.
        this.awaitingClip = true
        this.startMs = 0
      }
    }
    this.patch({ isPlaying: false, finishedSurahId: this.surahId })
  }

  /** Setting: another chapter follows, so the last verse takes its pause too. */
  setPlaysOn(on: boolean) {
    this.playsOn = on
  }

  /**
   * Seconds of silence after each verse. Ending the setting mid-silence goes
   * on at once, before the transport may change (Gapless-5 holds no gap).
   */
  setSkipRepeatedBasmalah(on: boolean) {
    this.skipRepeatedBasmalah = on
  }

  async setVerseGap(seconds: number): Promise<void> {
    this.verseGapSetting = seconds
    if (!this.silent) this.active.loop = this.elementLoops()
    if (this.verseGapSetting === 0 && this.verseGap) {
      const playing = this.verseGap.timer != null
      this.endVerseGap(playing)
      if (playing) await this.continueAfterVerse()
    }
    // A repeat clip must end (not loop natively) to take its silence.
    void this.prepareStandby()
    await this.applyGapless5Transport()
  }

  /** Ayah repeat loops in the element itself, unless each pass takes a gap. */
  private nativeAyahLoop(): boolean {
    return this.state.repeatMode === 'ayah' && this.verseGapSetting === 0
  }

  /** A lone element loops every clip, so it never reaches an end iOS would close the session at. */
  private elementLoops(): boolean {
    return this.transport.singleElement || this.nativeAyahLoop()
  }

  /** Whether the verse now loaded is followed by the silence. */
  verseGapApplies(): boolean {
    if (this.verseGapSetting === 0) return false
    const continues = this.state.repeatMode === 'ayah' || this.peekNextIndex() != null ||
      (this.playsOn && this.surahId < LAST_SURAH)
    return verseGapFollows(this.playlist[this.index]?.ayah, continues)
  }

  /** Silence the finished verse and carry on after the chosen pause. */
  private holdVerseGap() {
    this.endVerseGap()
    this.stopTick()
    this.joins.cancelFades()
    this.verseGap = { timer: null, openingTimer: null }
    if (this.transport.singleElement) this.holdSilence()
    else if (!this.active.paused) this.active.pause()
    this.setBuffering(false)
    // Re-assert: a clip's natural end pauses the element just before `ended`.
    this.patch({ isPlaying: true, error: null, openingAyah: null })
    this.mediaSession.setPlaying(true)
    const ayah = this.playlist[this.index]?.ayah
    const translation = this.content?.ayahs.find((a) => a.number === ayah)?.translation ?? ''
    const gapMs = verseGapDurationMs(this.verseGapSetting, translation)
    this.verseGap.timer = window.setTimeout(() => {
      if (!this.verseGap) return
      this.endVerseGap(true)
      void this.continueAfterVerse()
    }, gapMs)
    this.verseGap.openingTimer = window.setTimeout(() => {
      // Read now: the repeat may have been changed during the silence.
      const next = this.indexAfterVerse()
      const opening = next == null ? null : this.playlist[next]?.ayah
      if (ayah != null && opening === ayah + 1) this.patch({ openingAyah: opening })
    }, Math.max(0, gapMs - FADE_LEAD_MS))
  }

  private clearVerseGapTimer() {
    if (this.verseGap?.timer != null) window.clearTimeout(this.verseGap.timer)
    if (this.verseGap?.openingTimer != null) window.clearTimeout(this.verseGap.openingTimer)
    if (this.verseGap) this.verseGap.timer = this.verseGap.openingTimer = null
  }

  /** [goingOn] is set when what follows the verse starts at once; a silence
   * cut short any other way takes back the verse it had uncovered. */
  private endVerseGap(goingOn = false) {
    if (!this.verseGap) return
    this.clearVerseGapTimer()
    this.verseGap = null
    this.mediaSession.setPlaying(null)
    if (!goingOn && this.state.openingAyah != null) this.patch({ openingAyah: null })
  }

  /** The verse again on repeat, else what follows it in the playlist. */
  private indexAfterVerse(): number | null {
    return this.state.repeatMode === 'ayah' ? this.index : this.peekNextIndex()
  }

  /** After the silence. */
  private async continueAfterVerse() {
    const next = this.indexAfterVerse()
    if (next == null) this.finishRecitation()
    else await this.advanceTo(next)
  }

  private updateMediaSession() {
    if (!this.content || !this.reciter) return
    const ayah = this.state.nowPlaying?.ayah
    const title =
      ayah === BASMALAH_PLAYLIST_AYAH
        ? `${this.content.surah.nameTransliteration} — Basmalah`
        : `${this.content.surah.nameTransliteration} ${ayah ?? ''}`
    this.mediaSession.update({
      title,
      artist: this.reciter.name,
      album: 'Beautiful Quran',
      artwork: LOCK_SCREEN_ARTWORK,
    })
  }
}

function pageHidden(): boolean {
  return typeof document !== 'undefined' && document.visibilityState === 'hidden'
}

export const player = new PlayerController()
