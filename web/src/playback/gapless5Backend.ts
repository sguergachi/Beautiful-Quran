/**
 * Default verse-join transport: Gapless-5 for seamless joins.
 * Position is per-track ms — the same contract HighlightEngine consumes from
 * the legacy dual-element path.
 *
 * Loaded dynamically so unit tests / cold boot never touch `window` from the
 * UMD package until the flag is on in a real browser.
 *
 * Important Gapless-5 constraints we work around:
 * - Its HTML5 blob path does `audio.srcObject = blob`, which modern browsers
 *   reject. We only pass remote HTTPS URLs (never `blob:`).
 * - Firefox (and Safari) refuse AudioContext start outside a user gesture.
 *   Constructing the player after `await import(...)` loses that gesture, so we
 *   preload the module early and construct/resume synchronously on play.
 * - Never block play on full-surah fetch; loadLimit keeps a small window warm.
 * - No crossfade — abut verses at full level.
 */
import type { AudioPrefetcher } from './audioPrefetch'
import type { PlaylistItem } from './playlistPlan'
import { describePlaybackError } from './playbackErrors'

/** Keep a small decoded window warm without holding a whole surah in PCM. */
const LOAD_LIMIT = 5

export interface Gapless5BackendHandlers {
  onTime(positionMs: number, durationMs: number, index: number): void
  onPlay(): void
  onPause(): void
  onIndex(index: number): void
  /** Ayah repeat has begun the verse again. */
  onLoop(): void
  onFinishedAll(): void
  /** Reached a verse whose look-ahead load failed; nothing will sound. */
  onFailedTrack(index: number): void
  /** The AudioContext was suspended while a verse was sounding. */
  onInterrupted(): void
  /** `message` is reader-facing copy; the raw error is already logged. */
  onError(message: string): void
  onBuffering(buffering: boolean): void
}

/** Minimal surface we touch on the Gapless-5 player instance. */
interface Gapless5Player {
  loop: boolean
  singleMode: boolean
  context: (Partial<EventTarget> & { resume: () => Promise<void>; state: string }) | null
  ontimeupdate: (ms: number, index: number) => void
  onplay: (path: string, analyser?: object) => void
  onpause: (path: string) => void
  onstop: (path: string) => void
  onnext: (from: string, to: string) => void
  onprev: (from: string, to: string) => void
  onfinishedall: () => void
  onfinishedtrack: (path: string) => void
  onswitchtowebaudio: () => void
  onerror: (path: string, error?: Error | string) => void
  onloadstart: (path: string) => void
  onload: (path: string, fullyLoaded: boolean) => void
  removeAllTracks(flush?: boolean): void
  addTrack(path: string): void
  gotoTrack(index: number, forcePlay?: boolean): void
  play(): void
  pause(): void
  stop(): void
  setPosition(ms: number): void
  setVolume(volume: number): void
  setPlaybackRate(rate: number): void
  setCrossfade(ms: number): void
  getPosition(): number
  currentLength(): number
  getIndex(): number
  isPlaying(): boolean
  /** Added by `patches/@regosen+gapless-5`: the audio's own clock is moving. */
  isAdvancing(): boolean
  /** Added by the same patch: what Web Audio has not yet sounded. */
  getOutputLatencyMs(): number
  totalTracks(): number
}

type Gapless5Module = {
  Gapless5?: new (opts: Record<string, unknown>) => Gapless5Player
  default?: new (opts: Record<string, unknown>) => Gapless5Player
}

export class Gapless5Backend {
  private g5: Gapless5Player | null = null
  private loadGen = 0
  private lastSrcsKey = ''
  private disposed = false
  private srcs: string[] = []
  /** Cached UMD module — import alone does not create AudioContext. */
  private module: Gapless5Module | null = null
  private modulePromise: Promise<Gapless5Module> | null = null
  /**
   * While we are driving play/goto/sync ourselves, ignore the library's
   * callbacks: a track teardown must not clear the controller's play intent,
   * nor a report of the old track undo the move to a new one.
   */
  private driving = 0
  /**
   * Where the current verse must begin, until it does. While a track loads the
   * library drops a position given to it, and starts the clip at its opening
   * with its clock at the asked one. The start is held here, silent, and
   * applied the moment the track sounds.
   */
  private startMs: number | null = null
  /** Play was asked for and has not sounded yet. */
  private starting = false
  /** Tracks that failed to load; the library never tries one again. */
  private readonly failed = new Set<string>()

  constructor(private readonly handlers: Gapless5BackendHandlers) {}

  isReady(): boolean {
    return this.g5 != null && !this.disposed
  }

  /** True when the dynamic import finished (player may not exist yet). */
  isModuleLoaded(): boolean {
    return this.module != null
  }

  /**
   * Prefetch the Gapless-5 chunk without constructing a player / AudioContext.
   * Call when the developer flag turns on so the first Play is gesture-safe.
   */
  preloadModule(): Promise<void> {
    if (this.disposed) return Promise.resolve()
    if (this.module) return Promise.resolve()
    this.modulePromise ??= import('@regosen/gapless-5')
      .then((mod) => {
        this.module = mod as unknown as Gapless5Module
        return this.module
      })
      .catch((err) => {
        this.modulePromise = null
        throw err
      })
    return this.modulePromise.then(() => undefined)
  }

  /**
   * Construct the player if the module is already loaded. Safe to call from a
   * click handler with no `await` so Firefox treats AudioContext as user-started.
   * Returns true when a player is available after the call.
   */
  bootSync(): boolean {
    if (this.disposed) return false
    if (this.g5) return true
    if (!this.module) return false
    this.constructFromModule(this.module)
    return this.g5 != null
  }

  /**
   * Ensure the player exists. Prefers a prior [preloadModule] + [bootSync] path;
   * falls back to import + construct (may lose autoplay on strict browsers).
   */
  async ensureReady(): Promise<void> {
    if (this.disposed) return
    if (this.g5) return
    await this.preloadModule()
    if (this.disposed) return
    if (!this.g5 && this.module) this.constructFromModule(this.module)
  }

  private constructFromModule(mod: Gapless5Module): void {
    if (this.g5 || this.disposed) return
    const Gapless5Ctor = mod.Gapless5 ?? mod.default
    if (typeof Gapless5Ctor !== 'function') {
      throw new Error('Gapless-5 module did not export Gapless5')
    }
    // HTML5 + WebAudio: HTML5 starts on the play gesture (Firefox-friendly);
    // WebAudio takes over once decoded for sample-accurate joins. HTTPS only
    // — never blob: (HTML5 blob path uses illegal srcObject = Blob).
    // No crossfade — abut verses at full level (recitation should not blend).
    const player = new Gapless5Ctor({
      useWebAudio: true,
      useHTML5Audio: true,
      loadLimit: LOAD_LIMIT,
      crossfade: 0,
      shuffleButton: false,
      loop: false,
      singleMode: false,
    })

    player.ontimeupdate = (ms, index) => {
      // A rate change reports the track being left, in the middle of a move.
      if (this.driving > 0) return
      this.handlers.onTime(
        this.startMs ?? Math.round(ms),
        Math.round(player.currentLength()),
        index,
      )
    }
    player.onplay = () => {
      if (this.applyStart()) return
      this.starting = false
      this.handlers.onPlay()
    }
    // Decoding can overtake the HTML5 start, which then never reports onplay.
    player.onswitchtowebaudio = () => {
      if (!this.applyStart()) this.starting = false
    }
    player.onfinishedtrack = () => {
      if (player.loop && player.singleMode) this.handlers.onLoop()
    }
    player.context?.addEventListener?.('statechange', () => {
      if (player.context?.state !== 'running' && player.isPlaying()) this.handlers.onInterrupted()
    })
    player.onpause = () => {
      if (this.driving > 0) return
      this.handlers.onPause()
    }
    player.onstop = () => {
      if (this.driving > 0) return
      this.handlers.onPause()
    }
    player.onnext = () => {
      this.handlers.onIndex(player.getIndex())
      if (this.currentFailed()) this.handlers.onFailedTrack(player.getIndex())
    }
    player.onprev = () => this.handlers.onIndex(player.getIndex())
    player.onfinishedall = () => this.handlers.onFinishedAll()
    player.onerror = (path, error) => {
      this.failed.add(path)
      // A look-ahead verse failed; the one being recited is untouched.
      if (this.srcs[player.getIndex()] !== path) return
      this.handlers.onError(describePlaybackError(error, 'gapless track failed'))
    }
    // The library also emits these for its look-ahead window. Loading a
    // future verse must never interrupt the current verse's playback UI.
    const isCurrent = (path: string) => this.srcs[player.getIndex()] === path
    player.onloadstart = (path) => {
      if (isCurrent(path) && !player.isPlaying()) this.handlers.onBuffering(true)
    }
    player.onload = (path) => {
      if (isCurrent(path)) this.handlers.onBuffering(false)
    }
    player.setCrossfade(0)
    this.g5 = player
  }

  /**
   * Replace the track list with remote HTTPS URLs only.
   * [prefetcher] is unused for src selection (blob: URLs break Gapless-5) but
   * kept so the caller can still warm the HTTP cache in parallel.
   */
  syncPlaylist(items: PlaylistItem[], _prefetcher: AudioPrefetcher): void {
    const player = this.g5
    if (!player || this.disposed) return

    const srcs = items.map((item) => item.url)
    const key = srcs.join('\0')
    if (key === this.lastSrcsKey && this.failed.size === 0 && player.totalTracks() === srcs.length) return

    this.whileDriving(() => {
      this.srcs = srcs
      this.failed.clear()
      this.lastSrcsKey = key
      player.removeAllTracks(true)
      for (const src of srcs) player.addTrack(src)
    })
  }

  /**
   * Unlock AudioContext. Must be invoked from a user-gesture stack (play tap
   * or flag toggle). Returns a promise for callers that want to await running.
   */
  resumeContext(): Promise<void> {
    const ctx = this.g5?.context
    if (!ctx) return Promise.resolve()
    if (ctx.state === 'running') return Promise.resolve()
    try {
      return ctx.resume().then(
        () => undefined,
        () => undefined,
      )
    } catch {
      return Promise.resolve()
    }
  }

  goto(index: number, autoplay: boolean): void {
    const player = this.g5
    if (!player) return
    this.starting = autoplay
    this.whileDriving(() => {
      player.setVolume(this.startMs == null ? 1 : 0)
      player.gotoTrack(index, autoplay)
      // gotoTrack only plays when forcePlay is set; re-assert play so a
      // same-index re-entry still starts after a prior silent load.
      if (autoplay) player.play()
    })
  }

  /** The next [goto] or [play] begins [ms] into the verse. */
  startAt(ms: number): void {
    this.startMs = ms > 0 ? ms : null
  }

  /** The current track could not be loaded: it needs a new [syncPlaylist]. */
  currentFailed(): boolean {
    return this.failed.has(this.srcs[this.getIndex()] ?? '')
  }

  /** The track sounds: put it where it was asked to begin. */
  private applyStart(): boolean {
    const player = this.g5
    if (!player || this.startMs == null) return false
    const ms = this.startMs
    this.startMs = null
    player.setVolume(1)
    // Restarts the source at [ms], so onplay comes again.
    player.setPosition(ms)
    return true
  }

  play(): void {
    if (!this.g5) return
    this.starting = !this.g5.isPlaying()
    this.g5.setVolume(this.startMs == null ? 1 : 0)
    this.g5.play()
  }

  pause(): void {
    this.starting = false
    this.g5?.pause()
  }

  /** Stop audio and drop tracks so the next sync starts clean. */
  clear(): void {
    this.loadGen++
    this.lastSrcsKey = ''
    this.srcs = []
    this.startMs = null
    this.starting = false
    this.failed.clear()
    this.whileDriving(() => {
      try {
        this.g5?.stop()
        this.g5?.removeAllTracks(true)
      } catch {
        // dispose path — ignore mid-teardown errors
      }
    })
  }

  seekMs(ms: number): void {
    const player = this.g5
    if (!player || this.starting || player.currentLength() <= 0) {
      this.startMs = Math.max(0, ms)
      player?.setVolume(0)
      return
    }
    this.startMs = null
    player.setPosition(Math.max(0, ms))
  }

  setSpeed(rate: number): void {
    this.whileDriving(() => this.g5?.setPlaybackRate(rate))
  }

  /**
   * Only a single verse loops inside the library. The player controller wraps
   * a range or a chapter itself: the library would wrap to track 0, which is
   * the basmalah.
   */
  applyRepeat(mode: 'off' | 'ayah' | 'surah' | 'range'): void {
    const player = this.g5
    if (!player) return
    if (mode === 'ayah') {
      player.singleMode = true
      player.loop = true
      return
    }
    player.singleMode = false
    player.loop = false
  }

  getPositionMs(): number {
    return Math.round(this.startMs ?? this.g5?.getPosition() ?? 0)
  }

  getDurationMs(): number {
    return Math.round(this.g5?.currentLength() ?? 0)
  }

  getIndex(): number {
    return this.g5?.getIndex() ?? -1
  }

  isPlaying(): boolean {
    return Boolean(this.g5?.isPlaying())
  }

  /** False through a stall, a start still pending, or a suspended context. */
  isAdvancing(): boolean {
    return Boolean(this.g5?.isAdvancing())
  }

  getOutputLatencyMs(): number {
    return this.g5?.getOutputLatencyMs() ?? 0
  }

  dispose(): void {
    this.disposed = true
    this.clear()
    this.g5 = null
    this.module = null
    this.modulePromise = null
  }

  private whileDriving(fn: () => void): void {
    this.driving++
    try {
      fn()
    } finally {
      this.driving--
    }
  }
}
