/** A download that has brought nothing for this long is given up. */
export const STALL_TIMEOUT_MS = 60_000

type FetchLike = (input: string, init?: RequestInit) => Promise<Response>

/**
 * Fetch, aborted once nothing arrives for [stallMs]. Never by total time: a
 * long verse on a slow line takes minutes, and each retry would start again
 * from its first byte.
 */
export async function fetchUntilStalled(
  fetchImpl: FetchLike,
  url: string,
  init: RequestInit = {},
  stallMs = STALL_TIMEOUT_MS,
): Promise<Response> {
  const controller = new AbortController()
  const outer = init.signal
  const cancel = () => controller.abort(outer?.reason)
  if (outer?.aborted) cancel()
  outer?.addEventListener('abort', cancel, { once: true })
  let timer: ReturnType<typeof setTimeout> | undefined
  const settle = () => {
    clearTimeout(timer)
    outer?.removeEventListener('abort', cancel)
  }
  const wait = () => {
    clearTimeout(timer)
    timer = setTimeout(() => {
      settle()
      controller.abort(new DOMException('The download stalled', 'TimeoutError'))
    }, stallMs)
  }
  wait()
  try {
    const response = await fetchImpl(url, { ...init, signal: controller.signal })
    if (!response.body) {
      settle()
      return response
    }
    wait()
    const body = response.body.pipeThrough(new TransformStream<Uint8Array, Uint8Array>({
      transform(chunk, out) {
        wait()
        out.enqueue(chunk)
      },
      flush: settle,
    }))
    return new Response(body, { status: response.status, statusText: response.statusText, headers: response.headers })
  } catch (error) {
    settle()
    throw error
  }
}
