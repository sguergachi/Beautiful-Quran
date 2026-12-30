import { createTimingService, qfRejectedAccess, qfRejectedClient, qfContentFailureStatus, isExtraTextPath } from './timings.mjs'
import { createReadings, readingPart } from './readings.mjs'

const RESOURCES = 'mushafs:1;word_by_word_translations:59;word_by_word_transliterations:60'
/** Ma'arif al-Qur'an, Ibn Kathir (Abridged) and Tazkirul Quran, in English. Each syncs alone, so none holds up the words. */
const TAFSIRS = [168, 169, 817]
/** Every English translation our access offers besides Saheeh International, which the apps bundle. */
const TRANSLATIONS = [19, 22, 84, 85, 95, 203]
const SYNC_FILTERS = new Set([
  RESOURCES, ...TAFSIRS.map((id) => `tafsirs:${id}`), ...TRANSLATIONS.map((id) => `translations:${id}`),
])
const SNAPSHOTS = new Set([
  '/api/v4/resources/snapshots/mushafs/1',
  '/api/v4/resources/snapshots/word_by_word_translations/59',
  '/api/v4/resources/snapshots/word_by_word_transliterations/60',
  ...TAFSIRS.map((id) => `/api/v4/resources/snapshots/tafsirs/${id}`),
  ...TRANSLATIONS.map((id) => `/api/v4/resources/snapshots/translations/${id}`),
])
const WORD_SUPPLEMENT_VERSES = new Set(['1:1', '2:181', '8:6', '9:1', '36:52'])
const ALLOWED_SYNC_KEYS = new Set(['bootstrap', 'resources', 'sync_token', 'cursor', 'per_page'])

/**
 * A deliberately narrow browser/mobile-safe proxy for QF Content Sync.
 * Word/QCF content passes through to the device cache. Reviewed timings use a
 * separate private source checkpoint and canonical view maintained by Python.
 */
export function createQfProxy(fetchImpl = fetch) {
  const contentToken = tokenSource(fetchImpl, 'content')
  const readingToken = tokenSource(fetchImpl, 'qiraat.read')

  async function qfResponse(env, path, token = contentToken) {
    for (let attempt = 0; attempt < 2; attempt += 1) {
      const response = await fetchImpl(`${contentBase(env)}${path}`, {
        headers: {
          Accept: 'application/json',
          'x-auth-token': await token.get(env),
          'x-client-id': requiredSecret(env, 'QF_CLIENT_ID'),
        },
      })
      if (response.status !== 401 || attempt === 1) return response
      token.clear()
    }
    throw new ProxyFailure(503, 'qf_content_unavailable')
  }

  const readings = createReadings((env, path) => qfResponse(env, path, readingToken))
  const timings = createTimingService()
  return {
    // The Durable Object reuses this OAuth implementation for timing sources
    // and word responses behind the same global authorization latch.
    qfResponse,
    scheduled: (event, env) => timings.scheduled(event, env),
    async fetch(request, env) {
      const url = new URL(request.url)
      const origin = request.headers.get('Origin')
      if (origin && origin !== allowedOrigin(env)) return failure(403, 'origin_not_allowed')
      const cors = corsHeaders(origin)

      if (request.method === 'OPTIONS') {
        return new Response(null, { status: 204, headers: cors })
      }
      const timingResponse = await timings.fetch(request, env, cors)
      if (timingResponse) return timingResponse
      if (request.method !== 'GET') return failure(405, 'method_not_allowed', cors)
      if (url.pathname === '/healthz') {
        return json({ ok: true, environment: qfEnvironment(env) }, 200, cors)
      }

      const part = readingPart(url)
      if (part) return readings(env, part, cors)

      const path = allowedContentPath(url)
      if (!path) return failure(404, 'not_found', cors)
      try {
        if (env.QF_TIMING_CONTROL) return await timings.content(env, path, cors)
        const upstream = await qfResponse(env, path)
        if (!upstream.ok) {
          if (await qfRejectedAccess(upstream)) {
            if (!isExtraTextPath(path)) await timings.revoke(env)
            return failure(403, 'qf_access_revoked', cors)
          }
          if (upstream.status === 410) {
            const body = await upstream.json().catch(() => null)
            if (body?.error?.code === 'resync_required') {
              return failure(410, 'resync_required', cors)
            }
          }
          return failure(qfContentFailureStatus(path, upstream.status), 'qf_content_unavailable', cors)
        }
        return new Response(upstream.body, {
          status: upstream.status,
          headers: {
            'Content-Type': upstream.headers.get('Content-Type') || 'application/json',
            'Cache-Control': 'no-store',
            ...cors,
          },
        })
      } catch (error) {
        if (error.status === 403 && error.code === 'qf_access_revoked') await timings.revoke(env)
        if (error instanceof ProxyFailure) return failure(error.status, error.code, cors)
        return failure(503, 'qf_content_unavailable', cors)
      }
    },
  }
}

/** One short-lived token per scope: a refused scope must never take another's content down. */
function tokenSource(fetchImpl, scope) {
  let cachedToken = null
  let tokenRequest = null

  async function get(env) {
    if (cachedToken && cachedToken.expiresAtMs > Date.now()) return cachedToken.value
    if (tokenRequest) return tokenRequest
    tokenRequest = (async () => {
      const clientId = requiredSecret(env, 'QF_CLIENT_ID')
      const clientSecret = requiredSecret(env, 'QF_CLIENT_SECRET')
      const response = await fetchImpl(`${oauthBase(env)}/oauth2/token`, {
        method: 'POST',
        headers: {
          Authorization: `Basic ${btoa(`${clientId}:${clientSecret}`)}`,
          'Content-Type': 'application/x-www-form-urlencoded',
          Accept: 'application/json',
        },
        body: `grant_type=client_credentials&scope=${scope}`,
      })
      if (!response.ok) {
        // Throttling (429), timeouts and malformed requests are outages, not
        // revocation: only a definite client rejection may purge every cache.
        if (await qfRejectedClient(response)) throw new ProxyFailure(403, 'qf_access_revoked')
        throw new ProxyFailure(503, 'qf_auth_unavailable')
      }
      const body = await response.json()
      if (typeof body.access_token !== 'string' || !body.access_token) {
        throw new ProxyFailure(503, 'qf_auth_unavailable')
      }
      const expiresInSeconds = Number(body.expires_in)
      const lifetimeMs = Number.isFinite(expiresInSeconds)
        ? Math.max(0, expiresInSeconds * 1_000 - 30_000)
        : 0
      cachedToken = { value: body.access_token, expiresAtMs: Date.now() + lifetimeMs }
      return cachedToken.value
    })()
    try {
      return await tokenRequest
    } finally {
      tokenRequest = null
    }
  }

  return { get, clear: () => { cachedToken = null } }
}

function allowedContentPath(url) {
  if (url.pathname === '/api/v4/resources/sync') {
    const keys = [...url.searchParams.keys()]
    if (keys.some((key) => !ALLOWED_SYNC_KEYS.has(key))) return null
    if (keys.some((key) => url.searchParams.getAll(key).length !== 1)) return null
    const cursor = url.searchParams.get('cursor')
    if (cursor) {
      if (keys.some((key) => key !== 'cursor' && key !== 'per_page')) return null
      return url.pathname + url.search
    }
    const resources = url.searchParams.get('resources')
    const bootstrap = url.searchParams.get('bootstrap')
    const token = url.searchParams.get('sync_token')
    if (bootstrap !== null && bootstrap !== 'true') return null
    if (!SYNC_FILTERS.has(resources) || (bootstrap === 'true') === Boolean(token)) return null
    return url.pathname + url.search
  }
  if (SNAPSHOTS.has(url.pathname) && url.searchParams.size === 0) return url.pathname
  // A few verses of a tafsir to read at once, while its whole snapshot is on its way.
  const [, tafsir, chapter] = url.pathname.match(/^\/api\/v4\/tafsirs\/(\d{1,3})\/by_chapter\/([1-9]\d{0,2})$/) ?? []
  if (TAFSIRS.includes(Number(tafsir)) && Number(chapter) <= 114 && url.searchParams.size === 2 &&
      /^[1-9]\d?$/.test(url.searchParams.get('page') ?? '') && url.searchParams.get('per_page') === '10') {
    return url.pathname + url.search
  }
  const verse = url.pathname.match(/^\/api\/v4\/verses\/by_key\/(\d{1,3}:\d{1,3})$/)?.[1]
  if (verse && WORD_SUPPLEMENT_VERSES.has(verse) &&
      url.searchParams.size === 2 && url.searchParams.get('words') === 'true' &&
      url.searchParams.get('language') === 'en') {
    return url.pathname + url.search
  }
  return null
}

function qfEnvironment(env) {
  const value = env.QF_ENV || 'prelive'
  if (value !== 'prelive' && value !== 'production') throw new ProxyFailure(503, 'qf_proxy_misconfigured')
  return value
}

function oauthBase(env) {
  return qfEnvironment(env) === 'production'
    ? 'https://oauth2.quran.foundation'
    : 'https://prelive-oauth2.quran.foundation'
}

function contentBase(env) {
  return qfEnvironment(env) === 'production'
    ? 'https://apis.quran.foundation/content'
    : 'https://apis-prelive.quran.foundation/content'
}

function requiredSecret(env, name) {
  const value = env[name]
  if (!value) throw new ProxyFailure(503, 'qf_proxy_unconfigured')
  return value
}

function allowedOrigin(env) {
  return env.ALLOWED_ORIGIN || 'https://sguergachi.github.io'
}

function corsHeaders(origin) {
  return origin
    ? {
        'Access-Control-Allow-Origin': origin,
        'Access-Control-Allow-Methods': 'GET, OPTIONS',
        'Access-Control-Allow-Headers': 'Content-Type',
        Vary: 'Origin',
      }
    : {}
}

function json(body, status, headers = {}) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json', 'Cache-Control': 'no-store', ...headers },
  })
}

function failure(status, code, headers = {}) {
  return json({ error: { code } }, status, headers)
}

class ProxyFailure extends Error {
  constructor(status, code) {
    super(code)
    this.status = status
    this.code = code
  }
}

const proxy = createQfProxy()
export default {
  fetch: (request, env) => proxy.fetch(request, env),
  scheduled: (event, env, ctx) => ctx.waitUntil(proxy.scheduled(event, env)),
}
