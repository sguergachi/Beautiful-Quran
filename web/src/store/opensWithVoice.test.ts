import { describe, expect, it } from 'vitest'
import { opensWithVoice } from './opensWithVoice'

const at = (surahId: number, ayah: number) => ({ nowPlaying: { surahId, ayah, reciterId: 1 } })
const open = (patch: Partial<Parameters<typeof opensWithVoice>[0]> = {}) =>
  opensWithVoice({ player: at(37, 20), surahId: 37, ayah: 100, intent: 'reading', followsVoice: false, ...patch })

describe('opening a verse of the chapter already loaded', () => {
  it('shows the verse asked for instead of running to the voice', () => {
    expect(open()).toBe(false)
    // A concordance jump names its verse without an intent.
    expect(open({ intent: 'chapter' })).toBe(false)
  })

  it('goes with the voice when the open belongs to it', () => {
    expect(open({ ayah: 20 })).toBe(true)
    expect(open({ followsVoice: true })).toBe(true)
    expect(open({ intent: 'restored' })).toBe(true)
    expect(open({ intent: 'chapter', ayah: 1 })).toBe(true)
    // Verse 1 under its basmalah.
    expect(open({ player: at(37, 0), ayah: 1 })).toBe(true)
  })

  it('has no voice to leave when another chapter is loaded', () => {
    expect(open({ player: { nowPlaying: null } })).toBe(true)
    expect(open({ player: at(2, 20) })).toBe(true)
  })
})
