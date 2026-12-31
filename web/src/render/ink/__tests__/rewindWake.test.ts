import { afterEach, describe, expect, it, vi } from 'vitest'
import { highlightTimeline } from '../../../playback/highlightTimeline'
import { paintRewind } from '../../rewindWash'
import { InkWord, inkStage } from '../inkStage'
import { newWordClock } from '../wordClock'

/** A word at rest on the GPU is only drawn again when woken. */
describe('a rewind over words the GPU holds', () => {
  afterEach(() => {
    highlightTimeline.rewindCovers = null
    highlightTimeline.rewindVerse = ''
    paintRewind()
    vi.restoreAllMocks()
    vi.unstubAllGlobals()
  })

  it('wakes each one it passes over, and again as it lets go', () => {
    class Observer { observe() {} unobserve() {} disconnect() {} }
    vi.stubGlobal('IntersectionObserver', Observer)
    vi.stubGlobal('ResizeObserver', Observer)
    const wake = vi.spyOn(inkStage, 'wake').mockImplementation(() => {})
    const shell = {
      closest: (selector: string) => (selector === '.scroll' ? shell : null),
      addEventListener() {},
      removeEventListener() {},
    } as unknown as HTMLElement
    const word = new InkWord(
      { shell, glyph: shell, rtl: true, verse: '2:17', position: 11, placement: 1 }, newWordClock())
    inkStage.hold(word)
    word.near = true

    highlightTimeline.rewindVerse = '2:17'
    highlightTimeline.rewindCovers = { from: 12, to: 10, running: true, orangeTarget: 0, at: () => 0 } as never
    paintRewind()
    expect(wake).toHaveBeenLastCalledWith(word)

    wake.mockClear()
    highlightTimeline.rewindCovers = null
    paintRewind()
    expect(wake).toHaveBeenCalledWith(word)

    inkStage.drop(word)
  })
})
