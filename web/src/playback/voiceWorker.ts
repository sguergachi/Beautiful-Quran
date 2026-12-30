import { judgeVoice, type VoiceTrack } from '../shared/VerseVoice'
import type { VerseLevels } from '../shared/VerseLoudness'
import { readVerse } from './quietEngine'
import wasm from './quiet.wasm?url'

/** A verse's MP3 to be read; [voice] for its light too, not only its pauses. */
export interface VoiceJob { id: number; mp3: ArrayBuffer; reciterId: number; voice: boolean }
/** What is found, as it is found: `levels` first, which the ink wants soonest, then `done`. */
export type VoiceAnswer = { id: number } & ({ levels: VerseLevels } | { done: true; track: VoiceTrack | null })

let engine: Promise<WebAssembly.Module> | null = null

/** Not `compileStreaming`: it refuses a server that does not name the file's type. */
async function open(): Promise<WebAssembly.Module> {
  const response = await fetch(wasm)
  if (!response.ok) throw new Error(`the voice engine: HTTP ${response.status}`)
  return WebAssembly.compile(await response.arrayBuffer())
}

const answer = (message: VoiceAnswer, transfer: Transferable[] = []) => self.postMessage(message, { transfer })

async function read({ id, mp3, reciterId, voice }: VoiceJob): Promise<void> {
  let track: VoiceTrack | null = null
  try {
    engine ??= open()
    const module = await engine.catch((failed: unknown) => {
      engine = null // Offline before it was kept: asked for again with the next verse.
      throw failed
    })
    const verse = readVerse(module, new Uint8Array(mp3), voice)
    if (verse) answer({ id, levels: verse.levels }, [verse.levels.db.buffer])
    if (verse?.voice) track = judgeVoice(verse.voice, reciterId)
  } catch (failed) {
    // The verse is read as it would be without its voice: still light, the plain clock.
    console.warn(`the verse's voice could not be read: ${String(failed)}`)
  }
  const buffers = track && Object.values(track).flatMap((part) => ArrayBuffer.isView(part) ? [part.buffer] : [])
  answer({ id, done: true, track }, buffers ?? [])
}

self.onmessage = (event: MessageEvent<VoiceJob>) => void read(event.data)
