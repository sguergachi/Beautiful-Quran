import { describe, expect, it } from 'vitest'
import { builtFiles, isNewerBuild } from './appUpdate'

const page = (script: string, style: string) =>
  `<link rel="stylesheet" href="/app/fonts.css"><script type="module" crossorigin src="/app/assets/${script}"></script>` +
  `<link rel="stylesheet" crossorigin href="/app/assets/${style}">`

describe('a newer build on the server', () => {
  const running = builtFiles(page('index-a1.js', 'index-b1.css'))

  it('knows its own files, and not the unhashed ones', () => {
    expect(running).toEqual(['/app/assets/index-a1.js', '/app/assets/index-b1.css'])
  })

  it('is one whose script or stylesheet has a new name', () => {
    expect(isNewerBuild(page('index-a1.js', 'index-b1.css'), running)).toBe(false)
    expect(isNewerBuild(page('index-a2.js', 'index-b1.css'), running)).toBe(true)
    expect(isNewerBuild(page('index-a1.js', 'index-b2.css'), running)).toBe(true)
  })

  it('is not read from a page that is not the reader, or in development', () => {
    expect(isNewerBuild('<h1>Sign in to the hotel Wi-Fi</h1>', running)).toBe(false)
    expect(isNewerBuild(page('index-a2.js', 'index-b1.css'), [])).toBe(false)
  })
})
