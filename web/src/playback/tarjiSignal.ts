import type { AudioPrefetcher } from './audioPrefetch'
import type { VoiceAnswer, VoiceJob } from './voiceWorker'
import { VerseLoudness } from '../shared/VerseLoudness'
import type { VoiceTrack } from '../shared/VerseVoice'

/** Where the voice falls quiet, and what it does in between. */
interface Heard {
  loudness: VerseLoudness
  /** Undefined until it is asked for and found; null where the engine heard no voice. */
  track?: VoiceTrack | null
}

const KEPT = 12
const STALLED_MS = 15_000

/**
 * The player's clock, and each verse's own sound read ahead of it (Android
 * `VerseReading`): in a worker, by the engine Android runs. A verse that cannot
 * be read keeps the plain clock and a still light, never an invented pulse.
 */
class TarjiSignal {
  private cache = new Map<string, Heard>()
  private pending = new Map<string, Promise<void>>()
  private worker: Worker | null = null
  private jobs = new Map<number, (answer: VoiceAnswer | null) => void>()
  private serial = 0
  private chain = Promise.resolve()
  private wanted = new Set<string>()
  /** What was last asked for, to be asked again if the theme comes to need more of it. */
  private asked: { urls: string[]; reciterId: number; prefetcher: AudioPrefetcher } | null = null
  /** Whether the theme has a light for the voice to move: paper's ink has none. */
  private lit = false
  private key = ''
  private mediaMs = 0
  private playing = false
  private playbackSpeed = 1

  setClock(url: string, positionMs: number, playing: boolean, reciterId: number, speed = 1): void {
    this.key = `${reciterId}|${url}`
    this.mediaMs = positionMs
    this.playing = playing
    this.playbackSpeed = Math.max(0.1, speed)
  }
  get speed(): number {
    return this.playbackSpeed
  }
  get isPlaying(): boolean {
    return this.playing
  }
  get positionMs(): number {
    return this.mediaMs
  }
  get sourceKey(): string {
    return this.key
  }
  /** The playing verse's loudness, once worked out. */
  get loudness(): VerseLoudness | undefined {
    return this.cache.get(this.key)?.loudness
  }
  /** The playing verse's voice, once worked out, on a theme it lights. */
  get track(): VoiceTrack | undefined {
    return (this.lit && this.cache.get(this.key)?.track) || undefined
  }

  setLit(lit: boolean): void {
    if (lit === this.lit) return
    this.lit = lit
    if (lit && this.asked) this.prepare(this.asked.urls, this.asked.reciterId, this.asked.prefetcher)
  }

  /** Reads [urls] in order, and gives up on any other still waiting. */
  prepare(urls: string[], reciterId: number, prefetcher: AudioPrefetcher): void {
    this.asked = { urls, reciterId, prefetcher }
    this.wanted = new Set(urls.map((url) => `${reciterId}|${url}`))
    if (typeof Worker === 'undefined' || typeof WebAssembly === 'undefined') return
    for (const url of urls) {
      const key = `${reciterId}|${url}`
      if (this.known(key) || this.pending.has(key)) continue
      this.chain = this.chain.then(() => this.read(key, url, reciterId, prefetcher)).catch(() => {
        /* It cannot prevent or delay playback. Tried again on a later visit. */
      }).finally(() => this.pending.delete(key))
      this.pending.set(key, this.chain)
    }
  }

  private known(key: string): boolean {
    const heard = this.cache.get(key)
    return heard !== undefined && (!this.lit || heard.track !== undefined)
  }

  private async read(key: string, url: string, reciterId: number, prefetcher: AudioPrefetcher): Promise<void> {
    if (!this.wanted.has(key)) return
    // A stalled shared prefetch must not block every verse after it.
    let timer: ReturnType<typeof setTimeout> | undefined
    const stalled = new Promise<null>((resolve) => { timer = setTimeout(() => resolve(null), STALLED_MS) })
    const src = await Promise.race([prefetcher.ensure(url), stalled]).finally(() => clearTimeout(timer))
    if (!src || !this.wanted.has(key)) return
    const response = await fetch(src, { signal: AbortSignal.timeout(STALLED_MS) })
    if (!response.ok) return
    const mp3 = await response.arrayBuffer()
    // The theme may have changed while the verse was coming.
    const voice = this.lit
    await this.ask({ mp3, reciterId, voice }, (answer) => {
      if ('levels' in answer) this.keep(key, { ...this.cache.get(key), loudness: new VerseLoudness(answer.levels) })
      else if (voice && this.cache.has(key)) this.keep(key, { ...this.cache.get(key)!, track: answer.track })
    })
    if (this.lit && !voice) await this.read(key, url, reciterId, prefetcher)
  }

  private keep(key: string, heard: Heard): void {
    this.cache.set(key, heard)
    for (const old of this.cache.keys()) {
      if (this.cache.size <= KEPT) break
      if (old !== this.key && old !== key) this.cache.delete(old)
    }
  }

  private ask(job: Omit<VoiceJob, 'id'>, heard: (answer: VoiceAnswer) => void): Promise<void> {
    const worker = this.worker ??= this.hire()
    return new Promise((resolve) => {
      const id = ++this.serial
      this.jobs.set(id, (answer) => {
        if (answer) heard(answer)
        if (answer && !('done' in answer)) return
        this.jobs.delete(id)
        resolve()
      })
      worker.postMessage({ id, ...job } satisfies VoiceJob, [job.mp3])
    })
  }

  private hire(): Worker {
    const worker = new Worker(new URL('./voiceWorker.ts', import.meta.url), { type: 'module' })
    worker.onmessage = (event: MessageEvent<VoiceAnswer>) => this.jobs.get(event.data.id)?.(event.data)
    worker.onerror = () => {
      worker.terminate()
      this.worker = null
      for (const finish of [...this.jobs.values()]) finish(null)
    }
    return worker
  }
}
export const tarjiSignal = new TarjiSignal()
