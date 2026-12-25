/**
 * One second of silence, looped wherever a phone's recitation has nothing to
 * sound (the pause between verses, a verse still downloading, the turn to the
 * next chapter). iOS closes the audio session of a locked page that falls
 * quiet, and refuses `play()` until the page is opened again.
 */
const RATE = 8_000

let url: string | null = null

export function silentClipUrl(): string {
  if (url) return url
  const bytes = new Uint8Array(44 + RATE).fill(128) // 8-bit PCM rests at 128
  const view = new DataView(bytes.buffer)
  const text = (at: number, value: string) => [...value].forEach((c, i) => view.setUint8(at + i, c.charCodeAt(0)))
  text(0, 'RIFF')
  view.setUint32(4, 36 + RATE, true)
  text(8, 'WAVEfmt ')
  view.setUint32(16, 16, true)
  view.setUint16(20, 1, true) // PCM
  view.setUint16(22, 1, true) // mono
  view.setUint32(24, RATE, true)
  view.setUint32(28, RATE, true)
  view.setUint16(32, 1, true)
  view.setUint16(34, 8, true)
  text(36, 'data')
  view.setUint32(40, RATE, true)
  let binary = ''
  for (const byte of bytes) binary += String.fromCharCode(byte)
  url = `data:audio/wav;base64,${btoa(binary)}`
  return url
}
