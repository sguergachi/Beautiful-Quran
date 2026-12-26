import { describe, expect, it } from 'vitest'
import { backRestartsVerse, sinceVoiceMs, START_SEEK_GRACE_MS } from './backSeek'

describe('Back restart window (Android #995 parity)', () => {
  it('uses the 1.3 s window', () => {
    expect(START_SEEK_GRACE_MS).toBe(1_300)
  })

  it('restarts once the verse has been heard past the window', () => {
    expect(backRestartsVerse(2_400, 600)).toBe(true)
    expect(backRestartsVerse(900, 600)).toBe(false)
  })

  it('measures from the voice, not the clip start, past a quiet opening', () => {
    // Hani 4:148 is entered at 3933 ms; 200 ms later Back goes back one.
    expect(sinceVoiceMs(4_133, 3_933)).toBe(200)
    expect(backRestartsVerse(4_133, 3_933)).toBe(false)
    expect(backRestartsVerse(5_300, 3_933)).toBe(true)
  })

  it('clamps before the first word to zero', () => {
    expect(sinceVoiceMs(100, 3_933)).toBe(0)
  })
})
