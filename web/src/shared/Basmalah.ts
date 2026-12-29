/** `Basmalah.kt`, from Kotlin/JS. */
import * as shared from '@bq/shared'

export const BASMALAH_UTHMANI: string = shared.BASMALAH_UTHMANI_TEXT.get()
/** At-Tawbah opens without one. */
export const SURAH_WITHOUT_BASMALAH: number = shared.BASMALAH_SURAH_WITHOUT.get()
/** The playlist's stand-in ayah number for a chapter's opening basmalah. */
export const BASMALAH_PLAYLIST_AYAH: number = shared.BASMALAH_PLAYLIST_AYAH_ID.get()
export const BASMALAH_WORD_COUNT: number = shared.BASMALAH_WORD_COUNT_VALUE.get()
export const SURAH_FATIHA: number = shared.BASMALAH_SURAH_FATIHA_ID.get()

/** True when the basmalah stands before ayah 1 rather than being it (1) or absent (9). */
export function surahOpensWithBasmalahPreface(surahId: number): boolean {
  return shared.basmalahSurahOpensWithPreface(surahId)
}
