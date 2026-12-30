import assert from 'node:assert/strict'
import test from 'node:test'
import { DURI_ENGLISH } from '../src/duriEnglish.mjs'
import { createQfProxy } from '../src/index.mjs'
import { createReadings, phraseHash, phraseWords, readingPart } from '../src/readings.mjs'

const env = { QF_CLIENT_ID: 'client-id', QF_CLIENT_SECRET: 'client-secret', QF_ENV: 'production' }
// Invented phrases: Quran Foundation's own never enter Git.
const phrase = '“Sing (loudly) and, then… rest awhile”'
const row = (slot, words, hash = phraseHash(phrase)) => [slot, 7, hash, words]
const chapter = (id, translation, pages = 1) => Response.json({
  junctures: [{ readings: [{ id, translation }] }], pagination: { total_pages: pages },
})
const read = async (response) => [response.status, await response.json()]

test('takes the marked words of a phrase, without its quotes and stops', async () => {
  assert.deepEqual(phraseWords(phrase), ['Sing', '(loudly)', 'and', 'then', 'rest', 'awhile'])
  const readings = createReadings(async () => chapter(7, phrase))
  assert.deepEqual(await read(await readings(env, {
    key: 'a', rows: [row('2:10:12', '0l 1'), row('2:10:13', '4 5')],
  }, {})), [200, { words: [[2, 10, 12, 'sing (loudly)'], [2, 10, 13, 'rest awhile']] }])
})

test('leaves out a word whose phrase was edited or removed', async () => {
  const readings = createReadings(async () => chapter(7, 'Something else now'))
  assert.deepEqual(await read(await readings(env, { key: 'a', rows: [row('2:10:12', '0'), ['3:1:1', 8, '0', '0']] }, {})),
    [200, { words: [] }])
})

test('asks each chapter once, page by page, and remembers the answer for an hour', async () => {
  const asked = []
  let time = 0
  const readings = createReadings(async (_, path) => {
    asked.push(path)
    return path.endsWith('page=2') ? chapter(7, phrase, 2) : chapter(1, 'x', path.includes('/2?') ? 2 : 1)
  }, () => time)
  const part = { key: 'a', rows: [row('2:1:1', '0'), row('2:1:2', '4'), row('5:1:1', '0')] }
  await readings(env, part, {})
  await readings(env, part, {})
  assert.deepEqual(asked.sort(), [
    '/api/v4/qiraat/matrix/by_chapter/2?per_page=100&page=1',
    '/api/v4/qiraat/matrix/by_chapter/2?per_page=100&page=2',
    '/api/v4/qiraat/matrix/by_chapter/5?per_page=100&page=1',
  ])
  time = 60 * 60 * 1_000
  await readings(env, part, {})
  assert.equal(asked.length, 6)
})

test('an outage is not remembered and is not a refusal', async () => {
  let up = false
  const readings = createReadings(async () => (up ? chapter(7, phrase) : new Response('busy', { status: 429 })))
  const part = { key: 'a', rows: [row('2:1:1', '0')] }
  assert.deepEqual(await read(await readings(env, part, {})), [503, { error: { code: 'qf_readings_unavailable' } }])
  up = true
  assert.equal((await readings(env, part, {})).status, 200)
})

test('uses its own scope, and losing it never withdraws the ordinary word content', async () => {
  const scopes = []
  let revoked = false
  const proxy = createQfProxy(async (url, init) => {
    if (url.endsWith('/oauth2/token')) {
      scopes.push(init.body)
      return Response.json({ access_token: init.body, expires_in: 3_600 })
    }
    if (url.includes('/qiraat/')) {
      assert.equal(init.headers['x-auth-token'], 'grant_type=client_credentials&scope=qiraat.read')
      return Response.json({ success: false, type: 'insufficient_scope' }, { status: 403 })
    }
    assert.equal(init.headers['x-auth-token'], 'grant_type=client_credentials&scope=content')
    return Response.json({ records: [] })
  })
  const bound = { ...env, QF_TIMING_CONTROL: undefined }
  Object.defineProperty(bound, 'QF_TIMING_STORE', { get() { revoked = true } })
  assert.deepEqual(await read(await proxy.fetch(new Request('https://worker.example/api/readings/duri/1'), bound)),
    [403, { error: { code: 'qf_access_revoked' } }])
  assert.equal(revoked, false)
  assert.equal((await proxy.fetch(
    new Request('https://worker.example/api/v4/resources/snapshots/mushafs/1'), env)).status, 200)
  assert.deepEqual(scopes.map((scope) => scope.split('scope=')[1]), ['qiraat.read', 'content'])
})

test('serves only the four ad-Duri parts', () => {
  const part = (path) => readingPart(new URL(path, 'https://worker.example'))
  assert.equal(part('/api/readings/duri/4').rows, DURI_ENGLISH[3])
  for (const path of ['duri', 'duri/0', 'duri/5', 'duri/1?x=1', 'warsh/1', 'constructor/1']) {
    assert.equal(part(`/api/readings/${path}`), null)
  }
})

test('every row is well formed, once, and a part stays inside a request\'s fifty calls', () => {
  const slots = DURI_ENGLISH.flat().map(([slot]) => slot)
  assert.equal(new Set(slots).size, slots.length)
  for (const [slot, reading, hash, words] of DURI_ENGLISH.flat()) {
    assert.match(slot, /^\d{1,3}:\d{1,3}:\d{1,3}$/)
    assert.ok(Number.isInteger(reading))
    assert.match(hash, /^[0-9a-f]{8}$/)
    assert.match(words, /^\d+l?( \d+l?)*$/)
  }
  for (const rows of DURI_ENGLISH) {
    assert.ok(new Set(rows.map(([slot]) => slot.split(':')[0])).size <= 16)
  }
})
