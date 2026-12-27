/**
 * Where a chapter opens (Android `ChapterPlace`). Every chapter remembers the
 * verse it was last on (scrolled, turned to, or heard); a plain open returns
 * there, and the reader offers "Back to start" for a short while. See
 * docs/DESIGN.md ("Chapter place").
 */
export interface ChapterOpen {
  /** Verse to open on, or null for the top of the chapter. */
  ayah: number | null
  /** True when [ayah] came from the chapter's memory, not from the request. */
  restored: boolean
}

/** How long "Back to start" and "Scroll back" wait before they go on their own. */
export const WAY_BACK_MS = 10_000

/**
 * An [explicitAyah] (search, dials, a bookmark) always wins and offers no way
 * back. Otherwise the chapter's remembered verse, or the last-heard place when
 * it is this chapter (from before per-chapter memory). Verse 1 is the start
 * already, and a stale verse past the chapter's end is no place at all.
 */
export function chapterOpen({ surahId, ayahCount, explicitAyah, rememberedAyah, lastSurah, lastAyah }: {
  surahId: number
  ayahCount: number
  explicitAyah: number | null
  rememberedAyah: number | null
  lastSurah: number
  lastAyah: number
}): ChapterOpen {
  if (explicitAyah != null && explicitAyah >= 1) return { ayah: explicitAyah, restored: false }
  const remembered = rememberedAyah ?? (lastSurah === surahId ? lastAyah : 0)
  return remembered > 1 && remembered <= ayahCount
    ? { ayah: remembered, restored: true }
    : { ayah: null, restored: false }
}
