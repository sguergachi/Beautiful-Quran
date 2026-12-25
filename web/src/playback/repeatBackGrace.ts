/** How long after a repeat wraps Back still returns to the loop's last verse. */
export const REPEAT_BACK_GRACE_MS = 2_000

/**
 * One Back press may undo a recent repeat wrap (Android `RepeatBackGrace.kt`).
 * Reaching for Back as a loop turns over means the verse just heard, not the
 * one before the loop's first.
 */
export class RepeatBackGrace {
  private wrap: { last: number; first: number; atMs: number } | null = null

  record(last: number, first: number, nowMs = performance.now()) {
    this.wrap = { last, first, atMs: nowMs }
  }

  /** Consumed by the press, so rapid presses cannot keep returning to the loop's end. */
  take(ayah: number | undefined, nowMs = performance.now()): number | null {
    const wrap = this.wrap
    this.wrap = null
    return wrap && ayah === wrap.first && nowMs - wrap.atMs <= REPEAT_BACK_GRACE_MS ? wrap.last : null
  }

  clear() {
    this.wrap = null
  }
}
