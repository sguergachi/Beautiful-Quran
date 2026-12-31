import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import { VerseBookmarkRibbon } from '../VerseBookmarkRibbon'

const render = (chromeAlpha?: number) => renderToStaticMarkup(createElement(VerseBookmarkRibbon, {
  bookmarked: false, placeMarked: true, focused: false, side: 'right', chromeAlpha, onToggle: () => true,
}))

describe('the reader ribbons while reciting', () => {
  // The stylesheet hides them (`.scroll[data-reciting] .verse-ribbon`); an inline
  // opacity would outrank it and leave the green ribbon showing under the voice.
  it('leaves opacity to the stylesheet unless dimmed', () => {
    expect(render()).not.toContain('opacity')
    expect(render(0.4)).toContain('opacity:0.4')
  })
})
