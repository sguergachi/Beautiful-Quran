import { readdirSync } from 'node:fs'
import { join } from 'node:path'

/**
 * What the service worker keeps so the reader opens without a network, written
 * into every build as `offline.json` (sw.js, `keepOffline`).
 *
 * Left out, and kept only once they are used:
 *  - `timings/`: a megabyte or more per reciter; the page asks for the chosen one.
 *  - `lexicon.db`: 20 MB, opened from a word.
 *  - `sql-asm` and `sql-wasm.wasm`: stand-ins for the WebAssembly build listed here.
 */
const PUBLIC_FILES = [
  'quran.db',
  'search_concepts.json',
  'sql-wasm-browser.wasm',
  'dictionary.db',
  'fonts.css',
  'basmalah-naskh.svg',
  'manifest.webmanifest',
  'favicon.ico',
  'favicon.svg',
  'icon-192.png',
  'icon-512.png',
  'apple-touch-icon.png',
]
const PUBLIC_FOLDERS = ['fonts', 'sounds']

/** @returns {import('vite').Plugin} */
export function offlineList() {
  let publicDir = ''
  return {
    name: 'offline-list',
    apply: 'build',
    enforce: 'post',
    configResolved(config) {
      publicDir = config.publicDir
    },
    generateBundle(_options, bundle) {
      const top = new Set(readdirSync(publicDir))
      const files = [
        ...Object.keys(bundle).filter((name) => /\.(js|css|wasm)$/.test(name) && !/\/sql-asm-/.test(name)),
        ...PUBLIC_FOLDERS.flatMap((folder) => readdirSync(join(publicDir, folder)).map((name) => `${folder}/${name}`)),
        // dictionary.db is optional in a checkout; the rest always exist.
        ...PUBLIC_FILES.filter((name) => top.has(name)),
      ]
      this.emitFile({ type: 'asset', fileName: 'offline.json', source: JSON.stringify(files) })
    },
  }
}
