import { DURI_ENGLISH } from './duriEnglish.mjs'
import { qfRejectedAccess } from './timings.mjs'

const PARTS = { duri: DURI_ENGLISH }
/** Quran Foundation lets its content be kept a week; an hour spares it repeated asks. */
const KEEP_MS = 60 * 60 * 1_000

/** `/api/readings/duri/1`..`4`, or null. */
export function readingPart(url) {
  const [, riwaya, number] = url.pathname.match(/^\/api\/readings\/([a-z]+)\/([1-9])$/) ?? []
  const rows = Object.hasOwn(PARTS, riwaya ?? '') ? PARTS[riwaya][number - 1] : null
  return rows && url.searchParams.size === 0 ? { key: `${riwaya}/${number}`, rows } : null
}

/**
 * The English of the words a reading recites differently from Hafs, taken from
 * Quran Foundation's Qira'at API: `{ words: [[surah, ayah, position, english]] }`.
 *
 * It has its own token and its own failures. Nothing here may reach the content
 * revocation latch in timings.mjs: losing these few hundred words must not empty
 * every reader's Mushaf.
 */
export function createReadings(ask, now = Date.now) {
  const kept = new Map()
  return async (env, part, cors) => {
    try {
      let found = kept.get(part.key)
      if (!found || found.untilMs <= now()) {
        found = { words: await englishOf(part.rows, (path) => ask(env, path)), untilMs: now() + KEEP_MS }
        kept.set(part.key, found)
      }
      return reply({ words: found.words }, 200, cors)
    } catch (error) {
      const refused = error.status === 403
      return reply({ error: { code: refused ? 'qf_access_revoked' : 'qf_readings_unavailable' } }, refused ? 403 : 503, cors)
    }
  }
}

async function englishOf(rows, ask) {
  const chapters = [...new Set(rows.map(([slot]) => slot.split(':')[0]))]
  const phrases = new Map((await Promise.all(chapters.map((chapter) => phrasesOf(chapter, ask)))).flat())
  return rows.flatMap(([slot, reading, hash, words]) => {
    const phrase = phrases.get(reading)
    // An edited phrase may have moved the word: leave the slot its usual English.
    if (!phrase || phraseHash(phrase) !== hash) return []
    return [[...slot.split(':').map(Number), wordsAt(phrase, words)]]
  })
}

/** Every `[reading id, English phrase]` of a chapter. */
async function phrasesOf(chapter, ask) {
  const found = []
  for (let page = 1, pages = 1; page <= pages; page += 1) {
    const response = await ask(`/api/v4/qiraat/matrix/by_chapter/${chapter}?per_page=100&page=${page}`)
    if (!response.ok) {
      throw Object.assign(new Error('qf_readings'), { status: await qfRejectedAccess(response) ? 403 : 503 })
    }
    const body = await response.json()
    pages = Math.min(body.pagination.total_pages, 3)
    for (const juncture of body.junctures) {
      for (const reading of juncture.readings) found.push([reading.id, reading.translation])
    }
  }
  return found
}

export function phraseWords(phrase) {
  return phrase.split(/\s+|(?<=…)|(?<=\.\.\.)/).filter(Boolean)
    .map((word) => (/[a-z]'s$/.test(word) ? word : word.replace(/^[“”"'‘.…,;:!?]+|[“”"'’.…,;:!?]+$/g, '')))
}

function wordsAt(phrase, places) {
  const words = phraseWords(phrase)
  return places.split(' ').map((place) => {
    const word = words[parseInt(place, 10)]
    return place.endsWith('l') ? word[0].toLowerCase() + word.slice(1) : word
  }).join(' ')
}

/** 32-bit FNV-1a of the phrase, in hex. */
export function phraseHash(phrase) {
  let hash = 0x811c9dc5
  for (const byte of new TextEncoder().encode(phrase)) hash = Math.imul(hash ^ byte, 0x01000193) >>> 0
  return hash.toString(16).padStart(8, '0')
}

function reply(body, status, cors) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json', 'Cache-Control': 'no-store', ...cors },
  })
}
