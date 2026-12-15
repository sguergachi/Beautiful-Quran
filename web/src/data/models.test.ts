import { describe, expect, it } from 'vitest'
import { audioSourceHost, reciterAudioLine, reciterBitrateKbps, type Reciter } from './models'

const reciter = (slug: string, style = 'Murattal', sourceHost?: string): Reciter => ({
  id: 1,
  slug,
  name: 'Test',
  style,
  hasTimings: true,
  sourceHost,
})

describe('reciter audio facts (Android ReciterAudioLineTest)', () => {
  it('reads the bitrate from the catalogue slug', () => {
    expect(reciterBitrateKbps(reciter('Alafasy_128kbps'))).toBe(128)
    expect(reciterBitrateKbps(reciter('MaherAlMuaiqly128kbps'))).toBe(128)
    expect(reciterBitrateKbps(reciter('No_Rate'))).toBeNull()
  })

  it('names style, quality and source', () => {
    expect(reciterAudioLine(reciter('Minshawy_Mujawwad_192kbps', 'Mujawwad'))).toBe(
      'Mujawwad · 192 kbps · everyayah.com',
    )
    expect(reciterAudioLine(reciter('Saad_Al-Ghamdi_256kbps', 'Murattal', 'quranicaudio.com'))).toBe(
      'Murattal · 256 kbps · quranicaudio.com',
    )
    expect(reciterAudioLine(reciter('No_Rate'))).toBe('Murattal · everyayah.com')
  })

  it('names the site, not its CDN', () => {
    expect(audioSourceHost('https://download.quranicaudio.com/quran/fares/001.mp3')).toBe('quranicaudio.com')
    expect(audioSourceHost('https://cdn.mp3quran.net/audio/tawfeeq-sayegh/r1/001.mp3')).toBe('mp3quran.net')
  })
})
