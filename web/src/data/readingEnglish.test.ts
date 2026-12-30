import { afterAll, describe, expect, it, vi } from 'vitest'

vi.mock('./runtimeMushaf', () => ({
  QF_CONTENT_BASE_URL: 'https://worker.example',
  QF_MAX_CACHE_AGE_MS: 7 * DAY,
  QF_REVALIDATE_AFTER_MS: 6 * DAY,
  runtimeMushafCache: { subscribe: () => () => undefined, status: () => ({ lastError: null }) },
}))
const DAY = 24 * 60 * 60 * 1_000
const { ReadingEnglish } = await import('./readingEnglish')

function setup() {
  const saved = new Map<string, string>()
  const store = {
    getItem: (key: string) => saved.get(key) ?? null,
    setItem: (key: string, value: string) => void saved.set(key, value),
    removeItem: (key: string) => void saved.delete(key),
  }
  const world = { now: 0, status: 200, asked: [] as string[], saved }
  const fetchImpl = (async (url: string) => {
    world.asked.push(url)
    const part = Number(url.at(-1))
    return Response.json(world.status === 200 ? { words: [[part, 1, 2, `word ${part}`]] } : {}, { status: world.status })
  }) as typeof fetch
  const open = () => new ReadingEnglish('https://worker.example', store, fetchImpl, () => world.now)
  return { world, open }
}
const settled = () => new Promise((resolve) => setTimeout(resolve, 0))

// The worker's other files share its modules: leave none holding these mocks.
afterAll(() => vi.resetModules())

describe('ReadingEnglish', () => {
  it('asks nothing for Hafs, and once for a reading, then tells who is listening', async () => {
    const { world, open } = setup()
    const reading = open()
    const heard: string[] = []
    reading.subscribe((riwaya) => heard.push(riwaya))
    expect(reading.words('hafs').size).toBe(0)
    expect(world.asked).toEqual([])
    expect(reading.words('duri').size).toBe(0)
    reading.words('duri')
    await settled()
    expect(world.asked).toEqual([1, 2, 3, 4].map((part) => `https://worker.example/api/readings/duri/${part}`))
    expect(heard).toEqual(['duri'])
    expect(reading.words('duri').get('3:1:2')).toBe('word 3')
  })

  it('keeps it for the next visit, renews it from the sixth day and drops it after the seventh', async () => {
    const { world, open } = setup()
    open().words('duri')
    await settled()
    world.now = 6 * DAY
    expect(open().words('duri').size).toBe(4)
    expect(world.asked).toHaveLength(4)

    world.status = 503
    world.now = 7 * DAY
    expect(open().words('duri').size).toBe(4)
    await settled()
    expect(world.asked).toHaveLength(8)
    expect(world.saved.size).toBe(1)

    world.now = 7 * DAY + 1
    expect(open().words('duri').size).toBe(0)
    expect(world.saved.size).toBe(0)
  })

  it('waits a minute after a failure unless the network comes back', async () => {
    const { world, open } = setup()
    const reading = open()
    world.status = 503
    reading.words('duri')
    await settled()
    reading.words('duri')
    expect(world.asked).toHaveLength(4)
    world.status = 200
    reading.retry()
    await settled()
    expect(reading.words('duri').size).toBe(4)
  })

  it('deletes everything when access is refused or withdrawn', async () => {
    const { world, open } = setup()
    const reading = open()
    reading.words('duri')
    await settled()
    world.now = 6 * DAY + 1
    world.status = 403
    reading.words('duri')
    await settled()
    expect(world.saved.size).toBe(0)
    expect(reading.words('duri').size).toBe(0)

    // A download under way when access goes keeps nothing either.
    world.status = 200
    reading.retry()
    reading.clear()
    await settled()
    expect(world.saved.size).toBe(0)
    expect(reading.words('duri').size).toBe(0)
  })

  it('works where storage is blocked or holds something else', async () => {
    const { world, open } = setup()
    world.saved.set('bq-qf-reading-duri', '{"updatedAtMs":0,"rows":[[1,1,1,""]]}')
    const reading = open()
    expect(reading.words('duri').size).toBe(0)
    await settled()
    expect(reading.words('duri').size).toBe(4)
  })
})
