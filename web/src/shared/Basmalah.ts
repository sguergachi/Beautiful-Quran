/** Web facade over the Kotlin/JS `:shared` module's `Basmalah` (Phase 1 KMP pilot). */
import * as shared from '@bq/shared'

export const BASMALAH_UTHMANI: string = shared.BASMALAH_UTHMANI_TEXT.get()
export const SURAH_WITHOUT_BASMALAH: number = shared.BASMALAH_SURAH_WITHOUT.get()
export const BASMALAH_PLAYLIST_AYAH: number = shared.BASMALAH_PLAYLIST_AYAH_ID.get()
export const BASMALAH_WORD_COUNT: number = shared.BASMALAH_WORD_COUNT_VALUE.get()
export const SURAH_FATIHA: number = shared.BASMALAH_SURAH_FATIHA_ID.get()

export function surahOpensWithBasmalahPreface(surahId: number): boolean {
  return shared.basmalahSurahOpensWithPreface(surahId)
}
