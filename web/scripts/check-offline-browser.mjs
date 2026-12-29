/** Optional check of the built app without a network: `npm run build` first.
 * Serves `dist` itself, so that it can stop answering. Requires Playwright:
 * PLAYWRIGHT_MODULE and CHROMIUM_EXECUTABLE select existing installations.
 */
import assert from 'node:assert/strict'
import { createServer } from 'node:http'
import { readFile } from 'node:fs/promises'
import { extname, join, normalize } from 'node:path'
import { fileURLToPath } from 'node:url'
const { chromium } = await import(process.env.PLAYWRIGHT_MODULE ?? 'playwright')

const dist = fileURLToPath(new URL('../dist', import.meta.url))
const TYPES = {
  '.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css', '.json': 'application/json',
  '.webmanifest': 'application/manifest+json', '.wasm': 'application/wasm', '.svg': 'image/svg+xml',
  '.png': 'image/png', '.ico': 'image/x-icon', '.mp3': 'audio/mpeg',
}
/** Paths the server refuses, for a deploy that is only half there. */
let missing = () => false
let online = true
/** Serve the worker as an earlier release of itself. */
let earlier = false
const server = createServer(async (req, res) => {
  if (!online) return req.socket.destroy()
  const path = normalize(new URL(req.url, 'http://x').pathname)
  const file = path === '/' ? '/index.html' : path
  let body = missing(file) ? null : await readFile(join(dist, file)).catch(() => null)
  if (earlier && file === '/sw.js') body = String(body).replace(/-v\d+'/g, "-v0'")
  res.writeHead(body ? 200 : 404, {
    'content-type': TYPES[extname(file)] ?? 'application/octet-stream',
    'cache-control': 'no-store',
  })
  res.end(body)
})
await new Promise((done) => server.listen(0, '127.0.0.1', done))
const base = `http://127.0.0.1:${server.address().port}/`

const browser = await chromium.launch({
  executablePath: process.env.CHROMIUM_EXECUTABLE,
  headless: true,
  args: ['--no-sandbox'],
})
const opened = (page) => page.waitForFunction(
  () => document.querySelector('[data-name="home"], .entrance-cover, .sheet') != null, null, { timeout: 20000 })
const shellKept = (page) => page.evaluate(async () => {
  const name = (await caches.keys()).find((key) => key.includes('offline-shell'))
  return name != null && (await (await caches.open(name)).keys()).length > 0
})
const untilKept = async (page) => {
  for (let i = 0; i < 100; i++) {
    if (await shellKept(page)) return
    await page.waitForTimeout(200)
  }
  throw new Error('the page was never kept')
}

try {
  // One visit, then no network: the whole app opens, fonts and timings too.
  const context = await browser.newContext({ viewport: { width: 412, height: 915 } })
  const page = await context.newPage()
  const errors = []
  page.on('pageerror', (error) => errors.push(error.message))
  await page.goto(base)
  await opened(page)
  await untilKept(page)
  await page.waitForFunction(async () => (await caches.match('timings/1.json') ?? (await Promise.all(
    (await caches.keys()).map(async (key) => (await (await caches.open(key)).keys()).some((r) => r.url.includes('/timings/'))),
  )).some(Boolean)))
  await page.evaluate(async () => {
    await (await caches.open('beautiful-quran-audio-keep-v1')).put('/kept-verse.mp3', new Response('voice'))
  })

  online = false
  for (const address of [base, `${base}?source=home#2:255`]) {
    await page.goto('about:blank')
    await page.goto(address)
    await opened(page)
    const state = await page.evaluate(async () => {
      await document.fonts.load('20px "Hafs Quran"')
      const timing = (await Promise.all((await caches.keys()).map(async (key) => (await (await caches.open(key)).keys())
        .map((request) => request.url).filter((url) => url.includes('/timings/'))))).flat()[0]
      return {
        hafs: document.fonts.check('20px "Hafs Quran"'),
        timing: (await fetch(timing)).ok,
        sheets: [...document.styleSheets].length,
      }
    })
    assert.deepEqual({ ...state, sheets: state.sheets > 1 }, { hafs: true, timing: true, sheets: true }, address)
  }
  if (process.env.SCREENSHOT) await page.screenshot({ path: process.env.SCREENSHOT })

  // A broken file offline must not make the page repair itself empty.
  await page.evaluate(() => {
    const link = document.createElement('link')
    link.rel = 'stylesheet'
    link.href = '/never-there.css'
    document.head.append(link)
  })
  await page.waitForTimeout(1500)
  assert.ok(await shellKept(page), 'the offline copy survives a failed file')

  // Online, the same fault does repair it, and still leaves the downloads.
  online = true
  await page.goto(base)
  await opened(page)
  await untilKept(page)
  const reloaded = page.waitForEvent('load')
  await page.evaluate(() => {
    const link = document.createElement('link')
    link.rel = 'stylesheet'
    link.href = '/never-there.css'
    document.head.append(link)
  })
  await reloaded
  await opened(page)
  assert.ok(await page.evaluate(async () => (await caches.match('/kept-verse.mp3')) != null), 'downloads survive a repair')
  assert.deepEqual(errors, [])
  await context.close()

  // Half a deploy is never kept: a page that could not open offline is worse than the notice.
  missing = (file) => file.startsWith('/fonts/cormorant')
  const half = await browser.newContext()
  const partial = await half.newPage()
  await partial.goto(base)
  await opened(partial)
  await partial.waitForFunction(async () => (await caches.match('/quran.db')) != null || (await caches.keys()).length > 0)
  await partial.waitForTimeout(3000)
  assert.equal(await shellKept(partial), false, 'an incomplete copy is not offered')
  missing = () => false
  await partial.reload()
  await untilKept(partial)
  await half.close()

  // A new release clears the old copy and reloads the open page, which must come back.
  earlier = true
  const old = await browser.newContext()
  const upgraded = await old.newPage()
  await upgraded.goto(base)
  await opened(upgraded)
  await untilKept(upgraded)
  earlier = false
  await upgraded.reload()
  await upgraded.waitForEvent('load')
  await opened(upgraded)
  await untilKept(upgraded)
  const names = await upgraded.evaluate(() => caches.keys())
  assert.ok(!names.some((name) => name.endsWith('-v0')), `the old copy is gone: ${names}`)
  await old.close()
  console.log('offline: ok')
} finally {
  await browser.close()
  server.close()
}
