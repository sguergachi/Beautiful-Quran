import assert from 'node:assert/strict'
import test from 'node:test'
import { createQfProxy } from '../src/index.mjs'

const env = {
  QF_CLIENT_ID: 'client-id',
  QF_CLIENT_SECRET: 'client-secret',
  QF_ENV: 'prelive',
  ALLOWED_ORIGIN: 'https://sguergachi.github.io',
}
const bootstrap = '/api/v4/resources/sync?bootstrap=true&resources=mushafs%3A1%3Bword_by_word_translations%3A59%3Bword_by_word_transliterations%3A60'

test('proxies only the fixed Content Sync resource set', async () => {
  const calls = []
  const proxy = createQfProxy(async (url, init = {}) => {
    calls.push([url, init])
    if (url.includes('/oauth2/token')) return Response.json({ access_token: 'token', expires_in: 3_600 })
    return Response.json({ sync: { mutations: [], next_sync_token: 'checkpoint' } })
  })

  const response = await proxy.fetch(new Request(`https://worker.example${bootstrap}`, {
    headers: { Origin: env.ALLOWED_ORIGIN },
  }), env)

  assert.equal(response.status, 200)
  assert.equal(calls.length, 2)
  assert.match(calls[1][0], /^https:\/\/apis-prelive\.quran\.foundation\/content\/api\/v4\/resources\/sync/)
  assert.equal(calls[1][1].headers['x-auth-token'], 'token')
  assert.equal(calls[1][1].headers['x-client-id'], env.QF_CLIENT_ID)
  assert.equal(response.headers.get('cache-control'), 'no-store')
  assert.equal(response.headers.get('access-control-allow-origin'), env.ALLOWED_ORIGIN)
})

test('uses the QF production hosts when configured for production', async () => {
  const calls = []
  const proxy = createQfProxy(async (url) => {
    calls.push(url)
    return url.includes('/oauth2/token')
      ? Response.json({ access_token: 'token', expires_in: 3_600 })
      : Response.json({ sync: { mutations: [], next_sync_token: 'checkpoint' } })
  })

  const response = await proxy.fetch(
    new Request(`https://worker.example${bootstrap}`),
    { ...env, QF_ENV: 'production' },
  )
  assert.equal(response.status, 200)
  assert.equal(calls[0], 'https://oauth2.quran.foundation/oauth2/token')
  assert.match(calls[1], /^https:\/\/apis\.quran\.foundation\/content\/api\/v4\/resources\/sync/)
})

test('retries a content request once with a replacement token after 401', async () => {
  let tokenRequests = 0
  let contentRequests = 0
  const proxy = createQfProxy(async (url) => {
    if (url.includes('/oauth2/token')) {
      tokenRequests += 1
      return Response.json({ access_token: `token-${tokenRequests}`, expires_in: 3_600 })
    }
    contentRequests += 1
    return contentRequests === 1
      ? new Response(null, { status: 401 })
      : Response.json({ sync: { mutations: [], next_sync_token: 'checkpoint' } })
  })

  const response = await proxy.fetch(new Request(`https://worker.example${bootstrap}`), env)
  assert.equal(response.status, 200)
  assert.equal(tokenRequests, 2)
  assert.equal(contentRequests, 2)
})

test('reports revoked credentials without exposing the response body', async () => {
  const proxy = createQfProxy(async () => Response.json(
    { error: 'invalid_client', leaked_detail: 'must not escape' },
    { status: 401 },
  ))

  const response = await proxy.fetch(new Request(`https://worker.example${bootstrap}`), env)
  assert.equal(response.status, 403)
  assert.deepEqual(await response.json(), { error: { code: 'qf_access_revoked' } })
})

test('rejects untrusted origins and arbitrary upstream paths without fetching', async () => {
  let calls = 0
  const proxy = createQfProxy(async () => {
    calls += 1
    return Response.json({})
  })
  const origin = await proxy.fetch(new Request(`https://worker.example${bootstrap}`, {
    headers: { Origin: 'https://elsewhere.example' },
  }), env)
  const path = await proxy.fetch(new Request('https://worker.example/api/v4/chapters/1'), env)
  assert.equal(origin.status, 403)
  assert.equal(path.status, 404)
  assert.equal(calls, 0)
})

test('allows only declared resource snapshots', async () => {
  const proxy = createQfProxy(async (url) => {
    if (url.includes('/oauth2/token')) return Response.json({ access_token: 'token', expires_in: 3_600 })
    return Response.json({ records: [] })
  })
  const allowed = await proxy.fetch(new Request('https://worker.example/api/v4/resources/snapshots/mushafs/1'), env)
  const denied = await proxy.fetch(new Request('https://worker.example/api/v4/resources/snapshots/tafsirs/1'), env)
  assert.equal(allowed.status, 200)
  assert.equal(denied.status, 404)
})

test('syncs each English tafsir and translation on its own checkpoint', async () => {
  const proxy = createQfProxy(async (url) => {
    if (url.includes('/oauth2/token')) return Response.json({ access_token: 'token', expires_in: 3_600 })
    return Response.json({ ok: true })
  })
  const status = async (path) => (await proxy.fetch(new Request(`https://worker.example/api/v4/resources${path}`), env)).status
  for (const id of [168, 169, 817]) {
    assert.equal(await status(`/sync?bootstrap=true&resources=tafsirs%3A${id}`), 200)
    assert.equal(await status(`/sync?sync_token=t&resources=tafsirs%3A${id}`), 200)
    assert.equal(await status(`/snapshots/tafsirs/${id}`), 200)
  }
  for (const id of [19, 22, 84, 85, 95, 203]) {
    assert.equal(await status(`/sync?bootstrap=true&resources=translations%3A${id}`), 200)
    assert.equal(await status(`/snapshots/translations/${id}`), 200)
  }
  assert.equal(await status('/sync?bootstrap=true&resources=translations%3A57'), 404)
  assert.equal(await status('/snapshots/translations/20'), 404)
  assert.equal(await status('/sync?bootstrap=true&resources=tafsirs%3A14'), 404)
  assert.equal(await status('/sync?bootstrap=true&resources=tafsirs%3A168%3Btafsirs%3A169'), 404)
  assert.equal(await status('/sync?bootstrap=true&resources=mushafs%3A1%3Btafsirs%3A169'), 404)
})

test('reads a tafsir ten verses at a time, and nothing wider', async () => {
  const asked = []
  const proxy = createQfProxy(async (url) => {
    if (url.includes('/oauth2/token')) return Response.json({ access_token: 'token', expires_in: 3_600 })
    asked.push(url)
    return Response.json({ tafsirs: [] })
  })
  const status = async (path) => (await proxy.fetch(new Request(`https://worker.example/api/v4/tafsirs/${path}`), env)).status
  assert.equal(await status('169/by_chapter/2?page=29&per_page=10'), 200)
  assert.equal(await status('168/by_chapter/114?page=1&per_page=10'), 200)
  assert.ok(asked[0].endsWith('/api/v4/tafsirs/169/by_chapter/2?page=29&per_page=10'))
  for (const path of ['169/by_chapter/2', '169/by_chapter/2?page=1&per_page=50', '169/by_chapter/2?page=0&per_page=10',
    '169/by_chapter/115?page=1&per_page=10', '169/by_chapter/0?page=1&per_page=10', '14/by_chapter/2?page=1&per_page=10',
    '169/by_chapter/2?page=1&page=2&per_page=10', '169/by_chapter/2?page=1&per_page=10&fields=x', '169/by_ayah/2:1']) {
    assert.equal(await status(path), 404, path)
  }
  assert.equal(asked.length, 2)
})

test('allows only the fixed word supplements', async () => {
  const proxy = createQfProxy(async (url) => {
    if (url.includes('/oauth2/token')) return Response.json({ access_token: 'token', expires_in: 3_600 })
    return Response.json({ verse: { verse_key: '1:1', words: [] } })
  })
  const allowed = await proxy.fetch(new Request(
    'https://worker.example/api/v4/verses/by_key/1:1?words=true&language=en',
  ), env)
  const wrongVerse = await proxy.fetch(new Request(
    'https://worker.example/api/v4/verses/by_key/1:2?words=true&language=en',
  ), env)
  const extraQuery = await proxy.fetch(new Request(
    'https://worker.example/api/v4/verses/by_key/1:1?words=true&language=en&audio=7',
  ), env)
  assert.equal(allowed.status, 200)
  assert.equal(wrongVerse.status, 404)
  assert.equal(extraQuery.status, 404)
})

test('preserves the resync-required machine code', async () => {
  const proxy = createQfProxy(async (url) => {
    if (url.includes('/oauth2/token')) return Response.json({ access_token: 'token', expires_in: 3_600 })
    return Response.json({ error: { code: 'resync_required' } }, { status: 410 })
  })
  const response = await proxy.fetch(new Request(`https://worker.example${bootstrap}`), env)
  assert.equal(response.status, 410)
  assert.deepEqual(await response.json(), { error: { code: 'resync_required' } })
})

for (const status of [400, 404, 410]) {
  test(`direct proxy preserves sync ${status} and recovers with bootstrap`, async () => {
    const paths = []
    const proxy = createQfProxy(async (url) => {
      if (url.includes('/oauth2/token')) return Response.json({ access_token: 'token', expires_in: 3_600 })
      const upstream = new URL(url)
      paths.push(upstream.pathname + upstream.search)
      if (upstream.searchParams.get('sync_token') === 'expired-checkpoint') {
        return Response.json({ error: { code: status === 410 ? 'resync_required' : 'checkpoint_rejected' } }, { status })
      }
      if (upstream.pathname === '/content/api/v4/resources/sync') {
        assert.equal(upstream.searchParams.get('bootstrap'), 'true')
        return Response.json({ sync: { mutations: [], has_more: false, next_sync_token: 'recovered-checkpoint' } })
      }
      return Response.json({ records: [{ record_key: 'word', data: { text: 'retained word' } }] })
    })
    const rejected = await proxy.fetch(new Request(`https://worker.example${bootstrap.replace('bootstrap=true', 'sync_token=expired-checkpoint')}`), env)
    assert.equal(rejected.status, status)
    assert.deepEqual(await rejected.json(), { error: { code: status === 410 ? 'resync_required' : 'qf_content_unavailable' } })
    const recovery = await proxy.fetch(new Request(`https://worker.example${bootstrap}`), env)
    assert.equal(recovery.status, 200)
    assert.equal((await recovery.json()).sync.next_sync_token, 'recovered-checkpoint')
    const snapshot = await proxy.fetch(new Request('https://worker.example/api/v4/resources/snapshots/mushafs/1'), env)
    assert.equal(snapshot.status, 200)
    assert.equal((await snapshot.json()).records[0].data.text, 'retained word')
    assert.equal(paths.length, 3)
  })
}

test('snapshot and word-supplement errors remain temporary rather than checkpoint-recovery signals', async () => {
  for (const status of [400, 404, 403, 429]) {
    const proxy = createQfProxy(async (url) => url.includes('/oauth2/token')
      ? Response.json({ access_token: 'token', expires_in: 3_600 }) : new Response(null, { status }))
    for (const path of ['/api/v4/resources/snapshots/mushafs/1', '/api/v4/verses/by_key/1:1?words=true&language=en']) {
      const response = await proxy.fetch(new Request(`https://worker.example${path}`), env)
      assert.equal(response.status, 503)
      assert.deepEqual(await response.json(), { error: { code: 'qf_content_unavailable' } })
    }
  }
})

test('turns rejected content access into the cache-purge signal', async () => {
  const proxy = createQfProxy(async (url) => {
    if (url.includes('/oauth2/token')) return Response.json({ access_token: 'token', expires_in: 3_600 })
    return Response.json({ success: false, type: 'forbidden', message: 'forbidden' }, { status: 403 })
  })
  const response = await proxy.fetch(new Request(`https://worker.example${bootstrap}`), env)
  assert.equal(response.status, 403)
  assert.deepEqual(await response.json(), { error: { code: 'qf_access_revoked' } })
})

test('a throttled token endpoint or bare edge 403 is an outage, not a revocation', async () => {
  const tokenOutages = [
    () => Response.json({ error: 'rate_limited' }, { status: 429 }),
    () => Response.json({ error: 'invalid_request' }, { status: 400 }),
    () => new Response(null, { status: 408 }),
  ]
  for (const outage of tokenOutages) {
    const proxy = createQfProxy(async () => outage())
    const response = await proxy.fetch(new Request(`https://worker.example${bootstrap}`), env)
    assert.equal(response.status, 503)
    assert.deepEqual(await response.json(), { error: { code: 'qf_auth_unavailable' } })
  }
  const rejected = createQfProxy(async () => Response.json({ error: 'invalid_client' }, { status: 400 }))
  assert.equal((await rejected.fetch(new Request(`https://worker.example${bootstrap}`), env)).status, 403)

  for (const blocked of [
    () => new Response('<html>blocked</html>', { status: 403, headers: { 'Content-Type': 'text/html' } }),
    () => new Response(null, { status: 403 }),
  ]) {
    const proxy = createQfProxy(async (url) =>
      url.includes('/oauth2/token') ? Response.json({ access_token: 'token', expires_in: 3_600 }) : blocked())
    const response = await proxy.fetch(new Request(`https://worker.example${bootstrap}`), env)
    assert.equal(response.status, 503)
    assert.deepEqual(await response.json(), { error: { code: 'qf_content_unavailable' } })
  }
})

test('rejects ambiguous sync queries before contacting QF', async () => {
  let calls = 0
  const proxy = createQfProxy(async () => {
    calls += 1
    return Response.json({})
  })
  const mixedCursor = await proxy.fetch(new Request(
    `https://worker.example${bootstrap}&cursor=next`,
  ), env)
  const falseBootstrap = await proxy.fetch(new Request(
    `https://worker.example${bootstrap.replace('bootstrap=true', 'bootstrap=false')}`,
  ), env)
  const duplicateResource = await proxy.fetch(new Request(
    `https://worker.example${bootstrap}&resources=mushafs%3A1`,
  ), env)

  assert.equal(mixedCursor.status, 404)
  assert.equal(falseBootstrap.status, 404)
  assert.equal(duplicateResource.status, 404)
  assert.equal(calls, 0)
})
