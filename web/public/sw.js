/**
 * Offline shell for the GitHub Pages reader.
 *
 * Strategy:
 *   - Navigations / HTML → network-first. HTML is never served from cache
 *     while online (avoids a poisoned shell pointing at deleted hashed assets
 *     after a Pages deploy).
 *   - The offline page is kept by KEEP_OFFLINE, which the page posts after
 *     every good boot. It is stored last, once every file it needs is stored
 *     (`offline.json`, written by the build), so what opens offline is whole.
 *   - Hashed JS/CSS, wasm, fonts, quran.db, timing JSON → cache-first
 *   - After boot, the client may postMessage WARM_ASSETS for what this reader
 *     uses beyond that list: the chosen reciter's timings
 *   - sw.js itself is never cached through this worker
 *
 * Bump CACHE (and OFFLINE_SHELL) whenever quran.db data or this contract
 * changes. Activate deletes every other shell cache name and reloads open
 * clients so stale scripture data or a poisoned shell cannot stick.
 *
 * Recitation audio (`beautiful-quran-audio-*`, written by the page's
 * AudioPrefetcher and the Download manager) is not the shell: it holds
 * cross-origin everyayah MP3s that never go stale with a deploy, and wiping
 * it on every update silently deleted the reader's downloads and forced a
 * reload of every open tab. It is kept, and never counts as stale.
 */
const CACHE = 'beautiful-quran-web-v26'
const OFFLINE_SHELL = 'beautiful-quran-offline-shell-v26'
const BASE = self.registration.scope
/** Caches this worker never deletes: reader audio, not app shell. */
const AUDIO_CACHE_PREFIX = 'beautiful-quran-audio-'

function isKeptCache(name) {
  return name === CACHE || name === OFFLINE_SHELL || name.startsWith(AUDIO_CACHE_PREFIX)
}

function isNavigationRequest(req, url) {
  if (req.mode === 'navigate') return true
  if (url.pathname.endsWith('.html')) return true
  // Scope root (…/app/ or …/app)
  const path = url.pathname.endsWith('/') ? url.pathname : `${url.pathname}/`
  const basePath = new URL(BASE).pathname
  return path === basePath
}

function isServiceWorkerScript(url) {
  return url.pathname.endsWith('/sw.js') || url.pathname.endsWith('sw.js')
}

function isHtmlRequest(url) {
  if (url.pathname.endsWith('.html')) return true
  const path = url.pathname.endsWith('/') ? url.pathname : `${url.pathname}/`
  const basePath = new URL(BASE).pathname
  return path === basePath
}

function shouldCacheAsset(url) {
  if (!url.href.startsWith(BASE)) return false
  if (isServiceWorkerScript(url)) return false
  if (isHtmlRequest(url)) return false
  return (
    url.pathname.endsWith('.db') ||
    url.pathname.endsWith('.js') ||
    url.pathname.endsWith('.css') ||
    url.pathname.endsWith('.ttf') ||
    url.pathname.endsWith('.woff2') ||
    url.pathname.endsWith('.wasm') ||
    url.pathname.endsWith('.svg') ||
    url.pathname.endsWith('.json') ||
    url.pathname.endsWith('.webmanifest') ||
    url.pathname.endsWith('.png') ||
    url.pathname.endsWith('.mp3')
  )
}

self.addEventListener('install', () => {
  // Do not precache HTML or the core DB during install — HTML must stay
  // network-first, and addAll(quran.db) blows mobile cache quotas.
  self.skipWaiting()
})

self.addEventListener('activate', (event) => {
  event.waitUntil(
    (async () => {
      const keys = await caches.keys()
      const hadStale = keys.some((k) => !isKeptCache(k))
      const deletes = []
      for (const k of keys) {
        if (!isKeptCache(k)) deletes.push(caches.delete(k))
      }
      await Promise.all(deletes)

      // Older workers may have stored index.html under the asset cache.
      // Strip any HTML out of CACHE so it can never be replayed as an asset.
      let purgedHtml = false
      try {
        const cache = await caches.open(CACHE)
        const reqs = await cache.keys()
        const htmlReqs = reqs.filter((r) => isHtmlRequest(new URL(r.url)))
        if (htmlReqs.length > 0) {
          purgedHtml = true
          await Promise.all(htmlReqs.map((r) => cache.delete(r)))
        }
      } catch {
        /* ignore */
      }

      await self.clients.claim()

      // Only force-reload when we actually cleared a poisoned shell — a bare
      // first install must not bounce the user who just finished booting.
      if (hadStale || purgedHtml) {
        const clients = await self.clients.matchAll({
          type: 'window',
          includeUncontrolled: true,
        })
        // Not awaited: the reload is fetched through this worker, which answers
        // nothing until activation ends. Waiting for it here froze the tab.
        for (const client of clients) {
          if ('navigate' in client) void client.navigate(client.url).catch(() => undefined)
        }
      }
    })(),
  )
})

self.addEventListener('message', (event) => {
  const data = event.data
  if (!data) return
  if (data.type === 'KEEP_OFFLINE') event.waitUntil(keepOffline())
  if (data.type === 'WARM_ASSETS' && Array.isArray(data.urls)) event.waitUntil(warmAssets(data.urls))
})

self.addEventListener('fetch', (event) => {
  const req = event.request
  if (req.method !== 'GET') return

  const url = new URL(req.url)
  if (!url.href.startsWith(BASE)) return

  // Always hit the network for the worker script so updates are not pinned.
  if (isServiceWorkerScript(url)) {
    event.respondWith(fetch(req))
    return
  }

  if (isNavigationRequest(req, url)) {
    event.respondWith(networkFirstNavigation(req))
    return
  }

  event.respondWith(cacheFirstAsset(req, url))
})

async function networkFirstNavigation(req) {
  try {
    return await fetch(req)
  } catch {
    // One page, whatever the query: the place in it is the hash's.
    const cached = isHtmlRequest(new URL(req.url)) && (await caches.match(BASE, { cacheName: OFFLINE_SHELL }))
    if (cached) return cached
    return new Response(
      `<!DOCTYPE html><html lang="en"><head><meta charset="UTF-8"/><meta name="viewport" content="width=device-width,initial-scale=1"/><title>Beautiful Quran</title></head><body style="margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;background:#FAF3E8;color:#1C1B18;font-family:Georgia,serif;text-align:center;padding:2rem"><div><h1 style="font-weight:500;letter-spacing:.02em">Beautiful Quran</h1><p style="opacity:.7">You appear to be offline. Reconnect and reload.</p></div></body></html>`,
      {
        status: 503,
        headers: { 'Content-Type': 'text/html; charset=utf-8' },
      },
    )
  }
}

/** Two at once (two tabs, a quick reload) would fetch everything twice. */
let keeping = null
function keepOffline() {
  keeping ??= storeOfflinePage()
    // Offline, or out of room: the copy already kept stays as it was.
    .catch(() => undefined)
    .finally(() => {
      keeping = null
    })
  return keeping
}

async function storeOfflinePage() {
  const [page, list] = await Promise.all([
    fetch(BASE, { cache: 'no-store', credentials: 'same-origin' }),
    fetch(new URL('offline.json', BASE), { cache: 'no-store', credentials: 'same-origin' }),
  ])
  if (!page.ok || !list.ok) return
  const html = await page.clone().text()
  const files = (await list.json()).map((name) => new URL(name, BASE).href)
  // A deploy landing between the two requests: the next visit keeps the pair.
  const scripts = [...html.matchAll(/<script[^>]*\ssrc="([^"]+)"/g)].map((match) => new URL(match[1], BASE).href)
  if (scripts.length === 0 || !scripts.every((src) => files.includes(src))) return

  const cache = await caches.open(CACHE)
  for (const file of files) {
    if (await cache.match(file)) continue
    const res = await fetch(file, { credentials: 'same-origin' })
    if (!res.ok) return
    await cache.put(file, res)
  }
  const shell = await caches.open(OFFLINE_SHELL)
  await shell.put(BASE, page)
}

async function warmAssets(urls) {
  const cache = await caches.open(CACHE)
  await Promise.all(
    urls.map(async (href) => {
      try {
        const url = new URL(href, self.location.href)
        if (!shouldCacheAsset(url)) return
        if (await cache.match(href)) return
        const res = await fetch(href, { credentials: 'same-origin' })
        if (res.ok) await cache.put(href, res)
      } catch {
        /* optional warm */
      }
    }),
  )
}

async function cacheFirstAsset(req, url) {
  const cached = await caches.match(req)
  if (cached) return cached
  try {
    const res = await fetch(req)
    if (res.ok && shouldCacheAsset(url)) {
      const copy = res.clone()
      void caches.open(CACHE).then((c) => c.put(req, copy))
    }
    return res
  } catch {
    return cached || Response.error()
  }
}
