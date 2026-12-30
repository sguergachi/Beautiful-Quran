import { createHash } from 'node:crypto'
import { existsSync, readdirSync, readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import path from 'node:path'

const webRoot = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..')
const shared = path.resolve(webRoot, '../shared')
const distDir = path.join(shared, 'build/dist/js/productionLibrary')
const required = ['BeautifulQuran-shared.mjs', 'BeautifulQuran-shared.d.mts']
const missing = required.filter((file) => !existsSync(path.join(distDir, file)))

function stop(problem) {
  console.error(
    `${problem}\nBuild it from the repo root with:\n` +
      '  ./gradlew :shared:jsBrowserProductionLibraryDistribution',
  )
  process.exit(1)
}

if (missing.length > 0) stop(`Missing Kotlin/JS :shared output (${missing.join(', ')}) in ${distDir}.`)

// The same digest as `stampWebSources` in shared/build.gradle.kts. By content,
// not by date: a checkout touches files it does not change.
const files = ['src/commonMain', 'src/jsMain'].flatMap((dir) =>
  readdirSync(path.join(shared, dir), { recursive: true, withFileTypes: true })
    .filter((entry) => entry.isFile())
    .map((entry) => path.relative(shared, path.join(entry.parentPath, entry.name)).split(path.sep).join('/')))
const digest = createHash('sha256')
for (const file of files.sort()) digest.update(`${file}\n`).update(readFileSync(path.join(shared, file)))
const stamp = path.join(shared, 'build/dist/js/sources.sha256')
if (!existsSync(stamp) || readFileSync(stamp, 'utf8').trim() !== digest.digest('hex')) {
  stop('The Kotlin/JS :shared library is not built from the Kotlin in shared/src: it would run the old logic.')
}

// The same trap one folder over: the player calls what `patches/` adds, and an
// install from before a patch lacks it.
const gapless = path.join(webRoot, 'node_modules/@regosen/gapless-5/gapless5.js')
if (existsSync(gapless) && !readFileSync(gapless, 'utf8').includes('readClock')) {
  console.error('@regosen/gapless-5 is installed without its patch.\nRun `npm install` in web/.')
  process.exit(1)
}
