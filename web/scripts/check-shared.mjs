import { existsSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import path from 'node:path'

const webRoot = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..')
const distDir = path.resolve(webRoot, '../shared/build/dist/js/productionLibrary')
const required = ['BeautifulQuran-shared.mjs', 'BeautifulQuran-shared.d.mts']
const missing = required.filter((file) => !existsSync(path.join(distDir, file)))

if (missing.length > 0) {
  console.error(
    `Missing Kotlin/JS :shared output (${missing.join(', ')}) in ${distDir}.\n` +
      'Build it from the repo root with:\n' +
      '  ./gradlew :shared:jsBrowserProductionLibraryDistribution',
  )
  process.exit(1)
}
