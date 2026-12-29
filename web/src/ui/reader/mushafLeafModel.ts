import type { Riwaya, SurahContent } from '../../data/models'
import type { RuntimeMushafWord } from '../../data/runtimeMushaf'
import { buildMushafPage, pageAyahs } from '../../domain/mushafPage'

function buildLeafModel(page: number, rows: readonly RuntimeMushafWord[], contentOf: (id: number) => SurahContent) {
  const verses = new Map<string, SurahContent['ayahs'][number]>()
  const lastPositions = new Map<string, number>()
  const placements = rows.map((row) => {
    const key = `${row.surah_id}:${row.ayah_number}`
    let ayah = verses.get(key)
    if (!ayah) {
      ayah = contentOf(row.surah_id).ayahs.find((item) => item.number === row.ayah_number)
      if (ayah) {
        verses.set(key, ayah)
        lastPositions.set(key, Math.max(0, ...ayah.words.map((word) => word.position)))
      }
    }
    return {
      surahId: row.surah_id,
      ayah: row.ayah_number,
      position: row.position,
      line: row.qcf_line,
      arabic: ayah?.words.find((word) => word.position === row.position)?.arabic ?? '',
    }
  })
  return {
    // A slot this reading leaves empty is said by the word before it: no word, no gap.
    leaf: buildMushafPage(page, placements.filter((word) => word.arabic !== '')),
    headSurah: rows[0] ? contentOf(rows[0].surah_id).surah : null,
    englishAyahs: pageAyahs(placements).map((item) => ({
      ...item,
      translation: verses.get(`${item.surahId}:${item.ayah}`)?.translation,
    })),
    lastPositions,
    verseWords: new Map([...verses].map(([key, ayah]) => [key, ayah.words])),
  }
}

type Models = WeakMap<readonly RuntimeMushafWord[], ReturnType<typeof buildLeafModel>>
const models: Record<Riwaya, Models> = { hafs: new WeakMap(), duri: new WeakMap() }

/** Page rows are immutable until a cache refresh; all copies in one reading share their model. */
export function mushafLeafModel(
  page: number,
  rows: readonly RuntimeMushafWord[],
  contentOf: (id: number) => SurahContent,
  riwaya: Riwaya = 'hafs',
) {
  let model = models[riwaya].get(rows)
  if (!model) {
    model = buildLeafModel(page, rows, contentOf)
    models[riwaya].set(rows, model)
  }
  return model
}
