import { afterEach, describe, expect, it, vi } from 'vitest'
import {
  _resetDatabaseForTests,
  fetchBytes,
  fetchBytesAsync,
  LOCAL_WASM_CANDIDATES,
  resolveWasmAsset,
} from './database'

afterEach(() => {
  _resetDatabaseForTests()
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

describe('resolveWasmAsset', () => {
  it('keeps the browser build filename sql.js actually requests', () => {
    expect(resolveWasmAsset('sql-wasm-browser.wasm')).toContain(
      'sql-wasm-browser.wasm',
    )
    expect(resolveWasmAsset('sql-wasm-browser.wasm')).not.toContain(
      'sql-wasm.wasm',
    )
  })

  it('also resolves the legacy sql-wasm.wasm alias', () => {
    expect(resolveWasmAsset('sql-wasm.wasm')).toContain('sql-wasm.wasm')
  })

  it('strips path prefixes from locateFile arguments', () => {
    expect(resolveWasmAsset('./sql-wasm-browser.wasm')).toContain(
      'sql-wasm-browser.wasm',
    )
  })
})

describe('LOCAL_WASM_CANDIDATES', () => {
  it('tries the browser filename before the legacy alias', () => {
    expect(LOCAL_WASM_CANDIDATES[0]).toBe('sql-wasm-browser.wasm')
    expect(LOCAL_WASM_CANDIDATES).toContain('sql-wasm.wasm')
  })
})

describe('fetchBytesAsync', () => {
  it('returns the array buffer on success', async () => {
    const payload = new Uint8Array([1, 2, 3, 4]).buffer
    vi.stubGlobal(
      'fetch',
      vi.fn(async () =>
        new Response(payload, {
          status: 200,
          headers: { 'content-length': '4' },
        }),
      ),
    )
    const buf = await fetchBytesAsync('/quran.db')
    expect(new Uint8Array(buf)).toEqual(new Uint8Array([1, 2, 3, 4]))
  })

  it('reports progress when a body stream is available', async () => {
    const payload = new Uint8Array([9, 8, 7, 6])
    const progress: Array<{ loaded: number; total: number }> = []
    vi.stubGlobal(
      'fetch',
      vi.fn(async () =>
        new Response(payload, {
          status: 200,
          headers: { 'content-length': String(payload.byteLength) },
        }),
      ),
    )
    await fetchBytesAsync('/quran.db', (loaded, total) => {
      progress.push({ loaded, total })
    })
    expect(progress.length).toBeGreaterThan(0)
    expect(progress[progress.length - 1]).toEqual({ loaded: 4, total: 4 })
  })

  it('throws on non-OK responses', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => new Response(null, { status: 404 })),
    )
    await expect(fetchBytesAsync('/missing.db')).rejects.toThrow(/404/)
  })
})

describe('fetchBytes', () => {
  it('tries once more when the connection drops', async () => {
    const fetchMock = vi.fn()
      .mockRejectedValueOnce(new Error('network down'))
      .mockResolvedValueOnce(new Response(new Uint8Array([1, 1, 1])))
    vi.stubGlobal('fetch', fetchMock)
    const buf = await fetchBytes('/quran.db')
    expect(new Uint8Array(buf)).toEqual(new Uint8Array([1, 1, 1]))
    expect(fetchMock).toHaveBeenCalledTimes(2)
  })

  it('surfaces the second failure', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => { throw new Error('still down') }))
    await expect(fetchBytes('/quran.db')).rejects.toThrow(/still down/)
  })
})
