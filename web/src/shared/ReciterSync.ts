/**
 * Web facade over the Kotlin/JS `:shared` module's `ReciterSync`.
 * Replaces the hand-ported `web/src/domain/ReciterSync.ts` (Phase 1 KMP pilot).
 */
import * as shared from '@bq/shared'

export const HANI_AR_RIFAI_ID: number = shared.RECITER_HANI_AR_RIFAI_ID.get()
export const HANI_ADVANCE_MS: number = shared.RECITER_HANI_ADVANCE_MS.get()
export const YASSER_AL_DOSARI_ID: number = shared.RECITER_YASSER_AL_DOSARI_ID.get()
export const YASSER_ADVANCE_MS: number = shared.RECITER_YASSER_ADVANCE_MS.get()
export const TAWFEEK_AS_SAWAIGH_ID: number = shared.RECITER_TAWFEEK_AS_SAWAIGH_ID.get()
export const TAWFEEK_ADVANCE_MS: number = shared.RECITER_TAWFEEK_ADVANCE_MS.get()
export const OWN_ALIGNMENT_FIRST_ID: number = shared.RECITER_OWN_ALIGNMENT_FIRST_ID.get()
export const OWN_ALIGNMENT_LAST_ID: number = shared.RECITER_OWN_ALIGNMENT_LAST_ID.get()
export const OWN_ALIGNMENT_ADVANCE_MS: number = shared.RECITER_OWN_ALIGNMENT_ADVANCE_MS.get()
export const PHONEME_ALIGNED_IDS: readonly number[] = Array.from(
  shared.RECITER_PHONEME_ALIGNED_IDS.get(),
)
export const PHONEME_ALIGNED_ADVANCE_MS: number = shared.RECITER_PHONEME_ALIGNED_ADVANCE_MS.get()

export function highlightAdvanceMs(reciterId: number): number {
  return shared.reciterHighlightAdvanceMs(reciterId)
}

export const ReciterSync = {
  HANI_AR_RIFAI_ID,
  HANI_ADVANCE_MS,
  YASSER_AL_DOSARI_ID,
  YASSER_ADVANCE_MS,
  TAWFEEK_AS_SAWAIGH_ID,
  TAWFEEK_ADVANCE_MS,
  OWN_ALIGNMENT_FIRST_ID,
  OWN_ALIGNMENT_LAST_ID,
  OWN_ALIGNMENT_ADVANCE_MS,
  PHONEME_ALIGNED_IDS,
  PHONEME_ALIGNED_ADVANCE_MS,
  highlightAdvanceMs,
}
