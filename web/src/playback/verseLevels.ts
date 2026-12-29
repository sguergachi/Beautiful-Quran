import type { VerseLevels } from '../shared/VerseLoudness'

/**
 * The levels [VerseLoudness] judges, from 8 kHz mono [pcm]. Android reads them
 * from the MP3's coded spectrum; the web has the decoded sound the tarjīʿ
 * worker already works on, taken on the same ~13 ms hop.
 */
export function pcmLevels(pcm: Float32Array, hopSamples = 104): VerseLevels {
  const db = new Float32Array(Math.floor(pcm.length / hopSamples))
  for (let h = 0; h < db.length; h++) {
    let sum = 0
    for (let i = h * hopSamples; i < (h + 1) * hopSamples; i++) sum += pcm[i]! ** 2
    db[h] = 10 * Math.log10(sum / hopSamples + 1e-12)
  }
  return { hopMs: hopSamples / 8, originMs: 0, db }
}
