import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { describe, expect, it } from 'vitest'
import { SCROLL_MARGIN } from '../scrollGrid'

const styles = readFileSync(
  fileURLToPath(new URL('../../theme/styles.css', import.meta.url)),
  'utf8',
)
const chrome = readFileSync(
  fileURLToPath(new URL('../readerChrome.css', import.meta.url)),
  'utf8',
)

describe('reader top bar grid', () => {
  it('centres the bar and puts its end marks on the 38px text rules', () => {
    expect(SCROLL_MARGIN).toBe(38)
    expect(styles).toContain('--top-bar-start: 24px;')
    expect(styles).toContain('--top-bar-end: 16px;')
    expect(styles).toContain(
      'padding: 0.65rem var(--top-bar-end) 0.25rem var(--top-bar-start);',
    )
    // The landscape notch rule must not override the bar's auto margins.
    expect(styles).not.toMatch(
      /\.sheet\[data-name='reader'\] :is\(\.scroll, \.player-bar, \.reader-top\)/,
    )
    expect(styles).toMatch(
      /\.sheet\[data-name='reader'\] \.reader-top \{[^}]*margin-left: auto;/s,
    )
  })

  it('hangs the More panel on the same text rules', () => {
    expect(chrome).toContain('padding: 4px var(--scroll-margin) 26px;')
    expect(chrome).toContain('--more-icon-bearing')
    expect(chrome).toContain('transform: translateX(7px);')
  })
})
