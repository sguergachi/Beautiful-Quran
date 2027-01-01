import { afterEach, describe, expect, it, vi } from 'vitest'
import { getTuning, upcomingAlpha } from '../InkEngine'

const theme = (name: string | null) =>
  vi.stubGlobal('document', { documentElement: { getAttribute: () => name } })

describe('upcoming ink alpha on the darker themes', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('lifts the faded ink floor on Nightfall and Royal Green', () => {
    for (const name of ['dark', 'royal_green']) {
      theme(name)
      expect(upcomingAlpha()).toBeGreaterThan(getTuning().upcomingAlpha)
      expect(upcomingAlpha()).toBe(0.36)
    }
  })

  it('keeps the shared paper value on light themes', () => {
    for (const name of ['light', null]) {
      theme(name)
      expect(upcomingAlpha()).toBe(getTuning().upcomingAlpha)
    }
  })
})
