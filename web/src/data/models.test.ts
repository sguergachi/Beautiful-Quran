import { describe, expect, it } from 'vitest'
import { audioSourceHost, reciterAudioLine, reciterBitrateKbps, type Reciter } from './models'

const reciter = (slug: string, style = 'Murattal', sourceHost?: string, riwaya?: Reciter['riwaya']): Reciter => ({
  id: 1,
  slug,
  name: 'Test',
  style,
  hasTimings: true,
  sourceHost,
  riwaya,
})

describe('reciter audio facts (Android ReciterAudioLineTest)', () => {
  it('reads the bitrate from the catalogue slug', () => {
    expect(reciterBitrateKbps(reciter('Alafasy_128kbps'))).toBe(128)
    expect(reciterBitrateKbps(reciter('MaherAlMuaiqly128kbps'))).toBe(128)
    expect(reciterBitrateKbps(reciter('No_Rate'))).toBeNull()
  })

  it('names style, riwaya, quality and source', () => {
    expect(reciterAudioLine(reciter('Minshawy_Mujawwad_192kbps', 'Mujawwad'))).toBe(
      'Mujawwad · Hafs · 192 kbps · everyayah.com',
    )
    expect(reciterAudioLine(reciter('Saad_Al-Ghamdi_256kbps', 'Murattal', 'quranicaudio.com'))).toBe(
      'Murattal · Hafs · 256 kbps · quranicaudio.com',
    )
    expect(reciterAudioLine(reciter('No_Rate'))).toBe('Murattal · Hafs · everyayah.com')
    expect(reciterAudioLine(reciter('Noreen_Siddiq_128kbps', 'Murattal', 'quranicaudio.com', 'duri'))).toBe(
      'Murattal · ad-Duri · 128 kbps · quranicaudio.com',
    )
  })

  it('names the site, not its CDN', () => {
    expect(audioSourceHost('https://download.quranicaudio.com/quran/fares/001.mp3')).toBe('quranicaudio.com')
    expect(audioSourceHost('https://cdn.mp3quran.net/audio/tawfeeq-sayegh/r1/001.mp3')).toBe('mp3quran.net')
  })
})
