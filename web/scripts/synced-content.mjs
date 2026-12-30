/** Stand-ins for the content a reader syncs, which a local page may not ask the
 * server for: English under each word, and the printed lines of pages 1 to 3. */
const LINES = {
  1: [[1,1,1,4,2],[1,2,1,4,3],[1,3,1,2,4],[1,4,1,3,4],[1,5,1,4,5],[1,6,1,1,5],[1,6,2,3,6],[1,7,1,3,6],[1,7,4,7,7],[1,7,8,9,8]],
  2: [[2,1,1,1,3],[2,2,1,6,3],[2,2,7,7,4],[2,3,1,5,4],[2,3,6,8,5],[2,4,1,4,5],[2,4,5,12,6],[2,5,1,6,7],[2,5,7,8,8]],
  3: [[2,6,1,9,1],[2,6,10,11,2],[2,7,1,7,2],[2,7,8,12,3],[2,8,1,2,3],[2,8,3,11,4],[2,9,1,8,5],[2,9,9,10,6],[2,10,1,6,6],[2,10,7,12,7],[2,11,1,3,7],[2,11,4,11,8],[2,12,1,7,9],[2,13,1,2,9],[2,13,3,12,10],[2,13,13,19,11],[2,14,1,2,11],[2,14,3,12,12],[2,14,13,16,13],[2,15,1,4,13],[2,15,5,7,14],[2,16,1,4,14],[2,16,5,11,15]],
}
const ENGLISH = ['those who', 'believe', 'in the unseen', 'and establish', 'the prayer', 'and spend out of what', 'We have given them', 'for guidance', 'from', 'their Lord']

/** Opens [base] at [surah]:[ayah] with that content in place; leaves the store at `window.app`. */
export async function openSynced(page, base, surah, ayah) {
  await page.goto(base)
  await page.locator('.app-shell:not([data-booting])').waitFor()
  await page.keyboard.press('Escape')
  await page.getByRole('dialog', { name: 'The Noble Quran', exact: true }).waitFor({ state: 'detached' })
  await page.evaluate(async ([lines, english, s, a]) => {
    const load = async (path) => import(performance.getEntriesByType('resource')
      .find((entry) => new URL(entry.name).pathname === path)?.name ?? path)
    const { runtimeMushafCache: cache } = await load('/src/data/runtimeMushaf.ts')
    const pages = new Map(Object.entries(lines).map(([number, rows]) => [Number(number), rows.flatMap(([surah_id, ayah_number, first, last, line]) =>
      Array.from({ length: last - first + 1 }, (_, i) => ({
        surah_id, ayah_number, position: first + i, qcf_page: Number(number), ayah_page: Number(number), qcf_line: line, qcf_span_end: first + i,
      })))]))
    cache.layoutReady = () => true
    cache.pageWords = (page) => pages.get(page) ?? []
    cache.pageOfAyah = (su, ay) => [...pages].find(([, rows]) => rows.some((r) => r.surah_id === su && r.ayah_number === ay))?.[0] ?? 1
    cache.word = (su, ay, position) => ({
      surah_id: su, ayah_number: ay, position, translation_en: english[(ay * 3 + position) % english.length], transliteration: '',
    })
    // Chapters the app already laid out in the background hold no English.
    ;(await load('/src/data/repository.ts')).invalidateRuntimeMushafViews()
    window.app = (await load('/src/store/appStore.ts')).appStore
    await document.fonts.ready
    window.app.openReading(s, a)
  }, [LINES, ENGLISH, surah, ayah])
  await page.waitForTimeout(1500)
}
