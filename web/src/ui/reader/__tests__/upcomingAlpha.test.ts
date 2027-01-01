import { afterEach, describe, expect, it, vi } from 'vitest'
import { getTuning, upcomingAlpha } from '../InkEngine'

const theme = (name: string | null) =>
  vi.stubGlobal('document', { documentElement: { getAttribute: () => name } })

describe('upcoming ink alpha on the darker themes', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('lifts the faded ink floor on Nightfall', () => {
    theme('dark')
    expect(upcomingAlpha()).toBeGreaterThan(getTuning().upcomingAlpha)
    expect(upcomingAlpha()).toBe(0.45)
  })

  it('keeps the shared paper value on Royal Green and light themes', () => {
    for (const name of ['royal_green', 'light', null]) {
      theme(name)
      expect(upcomingAlpha()).toBe(getTuning().upcomingAlpha)
    }
  })
})
