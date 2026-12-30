/** Optional browser check of the GPU's word ink: a word it draws at rest, read or
 * unread, must be the page's own word to the pixel, or taking a word over and
 * handing it back would show. Run the Vite dev server first; READER_URL,
 * PLAYWRIGHT_MODULE and CHROMIUM_EXECUTABLE select existing tools.
 */
import assert from 'node:assert/strict'
import { openSynced } from './synced-content.mjs'
const { chromium } = await import(process.env.PLAYWRIGHT_MODULE ?? 'playwright')
const base = process.env.READER_URL ?? 'http://localhost:5173/'
const gpu = process.env.INK_GPU_ARGS?.split(' ') ?? ['--use-angle=vulkan', '--enable-features=Vulkan']
// A true scale factor: an emulated one scales a page laid out for 1x, which no device does.
const launch = (dpr) => chromium.launch({
  executablePath: process.env.CHROMIUM_EXECUTABLE,
  args: ['--no-sandbox', '--ignore-gpu-blocklist', `--force-device-scale-factor=${dpr}`, '--window-size=430,860', ...gpu],
})
const only = process.argv[2]
const layouts = {
  gloss: { readingMode: 'arabic_english' },
  arabic: { readingMode: 'arabic_only' },
  english: { readingMode: 'english_only' },
  mushaf: { readingLayout: 'mushaf', readingMode: 'arabic_only' },
  book: { readingLayout: 'mushaf', readingMode: 'english_only' },
}

async function check(layout, theme, dpr) {
  const name = `${layout} ${theme} ${dpr}x`
  if (only && !name.includes(only)) return
  const browser = await launch(dpr)
  try {
    await compare(await (await browser.newContext({ viewport: null })).newPage(), name, layout, theme, dpr)
  } finally {
    await browser.close()
  }
}

async function compare(page, name, layout, theme, dpr) {
  const errors = []
  page.on('pageerror', (error) => errors.push(error.message))
  page.on('console', (message) => message.text().startsWith('Ink shader') && errors.push(message.text()))
  await page.addInitScript((settings) => localStorage.setItem('beautiful-quran-settings', JSON.stringify(settings)),
    { themeMode: theme, educationGuidesEnabled: false, gapless5Playback: false, ...layouts[layout] })
  const english = layout === 'english' || layout === 'book'
  await openSynced(page, base, layout === 'english' ? 3 : 2, 3)
  // Its own copy of the engine draws every word on the screen, all at once.
  const words = await page.evaluate(async ({ english, book }) => {
    await document.fonts.ready
    const { InkWord, inkStage } = await import('/src/render/ink/inkStage.ts')
    const { newWordClock } = await import('/src/render/ink/wordClock.ts')
    const shells = [...document.querySelectorAll(`.sheet[data-name="reader"] ${book ? '.mushaf-english-word' : ':is(.hafs-shell, .word-stack)'}`)].filter((shell) => {
      const { top, bottom, left, right } = shell.getBoundingClientRect()
      const x = (left + right) / 2, y = (top + bottom) / 2
      return top > 60 && bottom < innerHeight - 150 && left >= 0 && right <= innerWidth && shell.contains(document.elementFromPoint(x, y))
        // Broken over two lines, or with a quiet bracket in it: the page keeps it.
        && (!book || (shell.getClientRects().length === 1 && !/[[\]1]/.test(shell.textContent)))
    })
    window.inked = shells.map((shell) => {
      const clock = newWordClock()
      return new InkWord({ shell, glyph: book ? shell : shell.querySelector('.word-ink-slot > :first-child'), rtl: !english, verse: '0:0', position: 1, placement: 1 }, clock)
    })
    window.rest = (state) => {
      for (const ink of window.inked) {
        const unread = state === 'Upcoming'
        Object.assign(ink.clock, unread
          ? { state, wash: 1, letters: 1, ahead: -0.9999, joined: 1e-6, joinedLetters: 1e-6 }
          : { state, wash: 0.99999, letters: 0.99999, ahead: -1, joined: 0 })
        inkStage.wake(ink)
      }
    }
    window.shade = (state) => {
      for (const ink of window.inked) inkStage.drop(ink)
      for (const { parts: { shell } } of window.inked) {
        const cover = shell.querySelector('.ink-paper-cover')
        if (cover) cover.style.cssText += `;transition:none;opacity:${state === 'Upcoming' ? 0.7339 : 0}!important`
      }
    }
    return shells.map((shell) => { const r = shell.getBoundingClientRect(); return [r.left, r.top, r.width, r.height, shell.textContent] })
  }, { english, book: layout === 'book' })
  assert(words.length > 8, `${name}: only ${words.length} words on the screen`)
  const shot = async () => (await page.screenshot()).toString('base64')
  // An unread English word is dimmed by its own box, not by the ink.
  for (const state of english ? ['Recited'] : ['Recited', 'Upcoming']) {
    await page.evaluate((s) => window.shade(s), state)
    const before = await shot()
    await page.evaluate((s) => window.rest(s), state)
    await page.waitForFunction(() => {
      // A word this far read when its ink is ready would stay with the page.
      for (const ink of window.inked) ink.latched = false
      return window.inked.every((ink) => ink.clock.drawn)
    }, null, { timeout: 8000 }).catch(() => {})
    await page.waitForTimeout(50)
    const drawn = await page.evaluate(() => window.inked.filter((ink) => ink.clock.drawn).length)
    const after = await shot()
    const result = await page.evaluate(async ([a, b, boxes, dpr]) => {
      const read = async (data) => {
        const image = new Image()
        image.src = `data:image/png;base64,${data}`
        await image.decode()
        const canvas = document.createElement('canvas')
        canvas.width = image.width
        canvas.height = image.height
        const context = canvas.getContext('2d')
        context.drawImage(image, 0, 0)
        return context.getImageData(0, 0, image.width, image.height)
      }
      const [was, is] = [await read(a), await read(b)]
      return boxes.map(([left, top, width, height, text]) => {
        let worst = 0, total = 0, ink = 0
        const page = was.data[(Math.round(70 * dpr) * was.width + 4) * 4]
        for (let y = Math.floor((top - 6) * dpr); y < (top + height + 6) * dpr; y++) {
          for (let x = Math.floor((left - 4) * dpr); x < (left + width + 4) * dpr; x++) {
            const i = (y * was.width + x) * 4
            const off = Math.abs(was.data[i] - is.data[i])
            worst = Math.max(worst, off)
            total += off
            ink += Math.abs(was.data[i] - page)
          }
        }
        return { text, worst, share: total / Math.max(1, ink) }
      })
    }, [before, after, words, dpr])
    const worst = [...result].sort((a, b) => b.share - a.share)[0]
    const mean = result.reduce((sum, it) => sum + it.share, 0) / result.length
    console.log(name, state, `${drawn}/${words.length} drawn, off by ${(mean * 100).toFixed(2)}% of the ink, worst ${(worst.share * 100).toFixed(1)}% (${worst.worst}/255) ${worst.text.trim()}`)
    if (process.env.INK_SHOTS) for (const [part, data] of [['page', before], ['gpu', after]]) {
      const { writeFile } = await import('node:fs/promises')
      await writeFile(`${process.env.INK_SHOTS}/${layout}-${theme}-${dpr}-${state}-${part}.png`, Buffer.from(data, 'base64'))
    }
    assert.equal(drawn, words.length, `${name}: words the GPU never drew`)
    // A leaf's widened lines are matched to half a pixel, and a line of prose may fall on one. Where an unread word's marks reach over
    // a neighbour, the page dims them twice, once under each word's cover; the GPU does not.
    const [meanLimit, worstLimit] = layout === 'mushaf' ? [0.2, 0.5] : layout === 'book' ? [0.05, 0.5] : state === 'Upcoming' ? [0.1, 0.25] : [0.01, 0.05]
    if (!process.env.INK_REPORT) assert(mean < meanLimit && worst.share < worstLimit, `${name}: the GPU's words are not the page's`)
  }
  assert.deepEqual(errors, [])
}
const cases = []
for (const layout of Object.keys(layouts)) for (const [theme, dpr] of [['light', 1], ['light', 2.625], ['dark', 2], ['royal_green', 3]]) cases.push([layout, theme, dpr])
let failed = 0
await Promise.all(Array.from({ length: 4 }, async () => {
  for (let next; (next = cases.shift());) await check(...next).catch((error) => { failed++; console.error(error.message) })
}))
process.exit(failed ? 1 : 0)
