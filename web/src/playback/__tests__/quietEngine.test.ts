import { readFileSync } from 'node:fs'
import { beforeAll, describe, expect, it } from 'vitest'
// @ts-expect-error plain JavaScript, run as it is by whoever builds the engine
import { SECTION, sourceDigest, WASM } from '../../../../native/quiet/wasm/build.mjs'
import { VerseLoudness } from '../../shared/VerseLoudness'
import { readVerse } from '../quietEngine'

const file = (name: string) => readFileSync(new URL(`./quiet/${name}`, import.meta.url))
const kept = (name: string) => {
  const bytes = file(name)
  return bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.length) as ArrayBuffer
}

/** Android's C engine as the web runs it. What it must find is what the desktop build of the same C found (tools/test_voice_hops.py). */
describe('the voice engine in WebAssembly', () => {
  let engine: WebAssembly.Module
  beforeAll(async () => {
    engine = await WebAssembly.compile(readFileSync(WASM))
  })

  it('is built from the C that is in the repository', () => {
    const [digest] = WebAssembly.Module.customSections(engine, SECTION)
    expect(new TextDecoder().decode(digest), 'run `node native/quiet/wasm/build.mjs`').toBe(sourceDigest())
  })

  it("reads an MP3's levels, voice and trim as Android does", () => {
    const [rate, trim] = new Int32Array(kept('voice.tag'))
    const verse = readVerse(engine, file('voice.mp3'), true)!
    const hopMs = 576_000 / rate!
    expect(trim).toBeGreaterThan(0)
    expect(verse.levels.hopMs).toBe(hopMs)
    expect(verse.levels.originMs).toBeCloseTo(0.8 * hopMs - (trim! * 1000) / rate!, 9)
    expect(verse.voice!.originMs).toBeCloseTo((-trim! * 1000) / rate!, 9)
    expect(verse.levels.db).toEqual(new Float32Array(kept('voice.levels')))
    expect(verse.voice!.rows).toEqual(new Float32Array(kept('voice.hops')))
  })

  it('finds the breath, on the clock the player keeps', () => {
    const [breath] = new VerseLoudness(readVerse(engine, file('voice.mp3'), false)!.levels).pauses()
    expect(Math.abs(breath!.startMs - 1600)).toBeLessThan(40)
    expect(Math.abs(breath!.endMs - 2100)).toBeLessThan(40)
  })

  it('measures no voice unless asked', () => {
    expect(readVerse(engine, file('voice.mp3'), false)!.voice).toBeNull()
  })

  it('finds nothing where there is no MP3', () => {
    for (const bytes of [new Uint8Array(0), new Uint8Array(5000), Uint8Array.from({ length: 5000 }, (_, i) => (i * 7919) & 255)]) {
      expect(readVerse(engine, bytes, true)).toBeNull()
    }
  })
})
