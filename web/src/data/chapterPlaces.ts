/**
 * The verse each chapter was last on, under its own key so a scroll never
 * rewrites the settings (Android `SettingsRepository.chapterPlace`).
 */
const KEY = 'beautiful-quran-chapter-places'

/** A verse the page rests on this long is written (Android `CHAPTER_PLACE_SETTLE_MS`). */
const SETTLE_MS = 400

/** Readable at once, so a quick leave-and-reopen still lands here. */
const pending = new Map<number, number>()
let timer: ReturnType<typeof setTimeout> | undefined

const isVerse = (value: unknown): value is number => Number.isInteger(value) && (value as number) >= 1

function stored(): Record<string, unknown> {
  try {
    const value: unknown = JSON.parse(localStorage.getItem(KEY) ?? '{}')
    return value != null && typeof value === 'object' && !Array.isArray(value) ? { ...value } : {}
  } catch {
    return {}
  }
}

export function chapterPlace(surahId: number): number | null {
  const ayah = pending.get(surahId) ?? stored()[surahId]
  return isVerse(ayah) ? ayah : null
}

export function rememberChapterPlace(surahId: number, ayah: number): void {
  if (!isVerse(surahId) || surahId > 114 || !isVerse(ayah)) return
  pending.set(surahId, ayah)
  clearTimeout(timer)
  timer = setTimeout(flushChapterPlaces, SETTLE_MS)
}

/** Merges into what is stored now, so another tab's chapters are kept. */
export function flushChapterPlaces(): void {
  clearTimeout(timer)
  if (pending.size === 0) return
  try {
    localStorage.setItem(KEY, JSON.stringify({ ...stored(), ...Object.fromEntries(pending) }))
    pending.clear()
  } catch {
    // Full or blocked storage: the places still hold for this visit.
  }
}

if (typeof window !== 'undefined') window.addEventListener('pagehide', flushChapterPlaces)
