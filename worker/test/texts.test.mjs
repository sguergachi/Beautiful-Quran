import assert from 'node:assert/strict'
import { DatabaseSync } from 'node:sqlite'
import test from 'node:test'
import { createTextService, snapshotRecords, TextController, TextStore } from '../src/texts.mjs'

const NAME = 'translations:19'
const DAY = 24 * 60 * 60 * 1_000
const own = { resource_group: 'translations', resource_id: 19 }
const sync = (mutations = [], token = 'token') =>
  Response.json({ sync: { mutations, next_page_url: null, next_sync_token: token } })
const verses = () => Array.from({ length: 6_236 }, (_, i) =>
  ({ id: i + 1, verse_id: i + 1, verse_key: `v:${i + 1}`, text: `Verse ${i + 1} "quoted" \\ {[ ﷺ ${'x'.repeat(90)}`, extra: { a: [1] } }))

function fixture(t) {
  const database = new DatabaseSync(':memory:')
  t.after(() => database.close())
  const store = new TextStore({
    sql: { exec: (query, ...bindings) => { const rows = database.prepare(query).all(...bindings); return { toArray: () => rows } } },
    transactionSync(callback) { database.exec('BEGIN'); callback(); database.exec('COMMIT') },
  })
  const f = { now: 0, asked: [], records: verses(), mutations: [{ type: 'RESOURCE_CREATE', ...own }], store }
  f.answer = (path) => path.includes('/snapshots/')
    ? Response.json({ schema_version: 1, ...own, records: f.records }) : sync(f.mutations, `token-${f.asked.length}`)
  f.controller = new TextController(NAME, store, {}, async (_, path) => { f.asked.push(path); return f.answer(path) }, () => f.now)
  f.parts = async () => (await (await f.controller.response()).json()).parts
  f.rows = async (parts) => (await Promise.all(parts.map(async ({ hash }) => (await (await f.controller.response(hash)).json()).records))).flat()
  return f
}

test('cuts a whole work into parts that add up to it, and downloads it once', async (t) => {
  const f = fixture(t)
  const [parts] = await Promise.all([f.parts(), f.parts()])
  assert.equal(f.asked.length, 2)
  assert.ok(parts.length > 3)
  assert.equal(parts[0].first, 1)
  const rows = await f.rows(parts)
  assert.deepEqual(rows.map(({ text }) => text), verses().map(({ text }) => text))
  assert.deepEqual(rows[4], { id: 5, verse_id: 5, verse_key: 'v:5', start_verse_id: 5, end_verse_id: 5, text: verses()[4].text })
  f.now = DAY - 1
  await f.parts()
  assert.equal(f.asked.length, 2)
})

test('a correction renames only the part it is in', async (t) => {
  const f = fixture(t)
  const before = await f.parts()
  f.now = DAY
  f.mutations = []
  assert.deepEqual(await f.parts(), before)
  assert.ok(f.asked.at(-1).includes('sync_token=token-1'))
  assert.equal(f.asked.length, 3)

  f.now = 2 * DAY
  f.mutations = [{ type: 'ROW_UPDATE', ...own }]
  f.records[3_000].text = f.records[3_000].text.replace('x', 'y')
  const after = await f.parts()
  assert.equal(after.filter(({ hash }, i) => hash !== before[i].hash).length, 1)
  const gone = before.find(({ hash }) => !after.some((part) => part.hash === hash))
  const response = await f.controller.response(gone.hash)
  assert.equal(response.status, 404)
  assert.equal((await response.json()).error.code, 'text_part_gone')
})

test('an outage or a broken copy leaves the last good one', async (t) => {
  const f = fixture(t)
  t.mock.method(console, 'warn', () => {})
  const before = await f.parts()
  f.now = DAY
  const good = f.answer
  for (const answer of [() => new Response(null, { status: 503 }),
    (path) => path.includes('/snapshots/') ? Response.json({ schema_version: 1, ...own, records: f.records.slice(0, 50) }) : good(path),
    (path) => path.includes('/snapshots/') ? new Response(JSON.stringify({ schema_version: 1, ...own, records: f.records }).slice(0, -90)) : good(path)]) {
    f.answer = answer
    assert.deepEqual(await f.parts(), before)
  }
  f.answer = (path) => path.includes('sync_token') ? new Response(null, { status: 410 }) : good(path)
  assert.deepEqual(await f.parts(), before)
  assert.ok(f.asked.at(-2).includes('bootstrap=true'))
})

test('a first sync that fails is an outage, not an empty work', async (t) => {
  const f = fixture(t)
  f.mutations = []
  assert.equal((await f.controller.response()).status, 503)
  assert.equal(f.store.copy(), null)
})

test('refused or withdrawn, the copy is deleted and the device is told', async (t) => {
  for (const answer of [() => Response.json({ success: false, type: 'forbidden' }, { status: 403 }),
    () => { throw Object.assign(new Error('refused'), { status: 403, code: 'qf_access_revoked' }) },
    () => sync([{ type: 'RESOURCE_DELETE', ...own }])]) {
    const f = fixture(t)
    const [{ hash }] = await f.parts()
    f.now = DAY
    f.answer = answer
    const response = await f.controller.response()
    assert.equal(response.status, 403)
    assert.equal((await response.json()).error.code, 'qf_access_revoked')
    assert.equal((await f.controller.response(hash)).status, 404)
  }
})

test('serves only the works we offer, and nothing once the words are withdrawn', async () => {
  let revoked = false
  const calls = []
  const env = { QF_TEXTS: { getByName: (name) => ({
    response: async (hash) => { calls.push([name, hash]); return new Response('{}') },
    clear: async () => { calls.push(['clear', name]) },
    maintain: async () => { calls.push(['maintain', name]) },
  }) } }
  const service = createTextService({ revoked: async () => revoked })
  const get = (path) => service.fetch(new Request(`https://worker.example${path}`), env, {})
  const hash = 'a'.repeat(32)
  await get('/api/texts/tafsirs/169')
  await get(`/api/texts/translations/203/${hash}`)
  assert.deepEqual(calls, [['tafsirs:169', undefined], ['translations:203', hash]])
  for (const path of ['/api/texts/tafsirs/14', '/api/texts/translations/20', '/api/texts/tafsirs/169/nope', '/api/texts/mushafs/1']) {
    assert.equal(await get(path), null, path)
  }
  await service.scheduled(env)
  assert.equal(calls.filter(([call]) => call === 'maintain').length, 9)
  revoked = true
  calls.length = 0
  assert.equal((await get('/api/texts/tafsirs/169')).status, 403)
  assert.deepEqual(calls, [['clear', 'tafsirs:169']])
})

test('reads records however the bytes are divided', async () => {
  const bytes = new TextEncoder().encode(JSON.stringify({ schema_version: 1, ...own, records: verses().slice(0, 3) }))
  for (const size of [1, 2, 3, 7, 1_000]) {
    const found = []
    const chunks = (async function* () { for (let at = 0; at < bytes.length; at += size) yield bytes.subarray(at, at + size) })()
    for await (const record of snapshotRecords(chunks, () => {})) found.push(record)
    assert.deepEqual(found, verses().slice(0, 3))
  }
})
