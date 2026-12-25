import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { fetchUntilStalled } from '../stallTimeout'

describe('fetchUntilStalled', () => {
  beforeEach(() => { vi.useFakeTimers() })
  afterEach(() => { vi.useRealTimers() })

  function slowServer() {
    let out!: ReadableStreamDefaultController<Uint8Array>
    const fetchImpl = async (_url: string, init?: RequestInit) => {
      const body = new ReadableStream<Uint8Array>({ start(controller) { out = controller } })
      init?.signal?.addEventListener('abort', () => out.error(init.signal!.reason))
      return new Response(body, { headers: { 'Content-Type': 'audio/mpeg' } })
    }
    return { fetchImpl, send: () => out.enqueue(new Uint8Array(10)), end: () => out.close() }
  }

  it('lets a slow download take longer than the limit while bytes keep coming', async () => {
    const { fetchImpl, send, end } = slowServer()
    const response = await fetchUntilStalled(fetchImpl, 'u', {}, 1000)
    const bytes = response.arrayBuffer()
    for (let i = 0; i < 5; i++) {
      await vi.advanceTimersByTimeAsync(800)
      send()
    }
    end()
    expect((await bytes).byteLength).toBe(50)
    expect(response.headers.get('content-type')).toBe('audio/mpeg')
  })

  it('gives up when nothing more arrives', async () => {
    const { fetchImpl, send } = slowServer()
    const response = await fetchUntilStalled(fetchImpl, 'u', {}, 1000)
    const failed = expect(response.arrayBuffer()).rejects.toMatchObject({ name: 'TimeoutError' })
    send()
    await vi.advanceTimersByTimeAsync(1100)
    await failed
  })

  it('gives up on a server that never answers, and passes on a cancel', async () => {
    const silent = (_url: string, init?: RequestInit) => new Promise<Response>((_, reject) =>
      init!.signal!.addEventListener('abort', () => reject(init!.signal!.reason)))
    const late = expect(fetchUntilStalled(silent, 'u', {}, 1000)).rejects.toMatchObject({ name: 'TimeoutError' })
    await vi.advanceTimersByTimeAsync(1000)
    await late
    const cancel = new AbortController()
    const cancelled = expect(fetchUntilStalled(silent, 'u', { signal: cancel.signal }, 1000)).rejects.toMatchObject({ name: 'AbortError' })
    cancel.abort()
    await cancelled
  })
})
