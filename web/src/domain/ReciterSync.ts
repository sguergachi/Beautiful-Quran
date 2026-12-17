/** Visual clock calibration for a reciter whose source-aligned ink lands late. */
export const HANI_AR_RIFAI_ID = 7
export const HANI_ADVANCE_MS = 100
export const YASSER_AL_DOSARI_ID = 9
export const YASSER_ADVANCE_MS = 200
export const TAWFEEK_AS_SAWAIGH_ID = 20
export const TAWFEEK_ADVANCE_MS = 100
/** Ghamdi, Maher, Ajmi, Fares Abbad, Hudhaify and Noreen Siddique: our own alignment, run as Tawfeek's. */
export const OWN_ALIGNMENT_FIRST_ID = 21
export const OWN_ALIGNMENT_LAST_ID = 26
export const OWN_ALIGNMENT_ADVANCE_MS = 100

/** Extra word-highlight lead; timing rows and non-word playback stay untouched. */
export function highlightAdvanceMs(reciterId: number): number {
  if (reciterId === HANI_AR_RIFAI_ID) return HANI_ADVANCE_MS
  if (reciterId === YASSER_AL_DOSARI_ID) return YASSER_ADVANCE_MS
  if (reciterId === TAWFEEK_AS_SAWAIGH_ID) return TAWFEEK_ADVANCE_MS
  if (reciterId >= OWN_ALIGNMENT_FIRST_ID && reciterId <= OWN_ALIGNMENT_LAST_ID) return OWN_ALIGNMENT_ADVANCE_MS
  return 0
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
  highlightAdvanceMs,
}
