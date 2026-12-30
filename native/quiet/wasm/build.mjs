/**
 * Builds the engine for the web: `node native/quiet/wasm/build.mjs`, with clang
 * and lld on the machine. The result is committed, so that a build of the web
 * needs neither; it carries a digest of the C it was made from, which
 * web/src/playback/__tests__/quietEngine.test.ts holds to the C in the repo.
 */
import { spawnSync } from 'node:child_process'
import { createHash } from 'node:crypto'
import { mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const native = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..')
export const WASM = path.resolve(native, '../../web/src/playback/quiet.wasm')
/** The custom section of the module that holds [sourceDigest]. */
export const SECTION = 'sources'

const SOURCES = ['src/quiet.c', 'src/hops.c', 'wasm/libc.c']
const HEADERS = [
  'include/quiet.h', 'third_party/minimp3/minimp3_quiet.h',
  'wasm/include/math.h', 'wasm/include/stdlib.h', 'wasm/include/string.h',
]
const FLAGS = [
  // Memory instructions rather than loops: every browser since 2021. No SIMD, which Safari has only from 16.4.
  '--target=wasm32', '-mbulk-memory', '-O2', '-fno-math-errno', '-std=c11', '-nostdlib', '-Wall', '-Wno-unused-function',
  '-Wl,--no-entry,--gc-sections,--strip-all,--stack-first,-z,stack-size=262144',
  ...['qs_read', 'qs_step', 'qs_hops'].map((name) => `-Wl,--export=${name}`),
]

export function sourceDigest() {
  const digest = createHash('sha256').update(FLAGS.join('\n'))
  for (const file of [...SOURCES, ...HEADERS]) digest.update(`\n${file}\n`).update(readFileSync(path.join(native, file)))
  return digest.digest('hex')
}

/** A custom section (wasm core spec 5.5.3): its id, its size, its name, its bytes. */
function section(name, text) {
  const body = [name.length, ...Buffer.from(name), ...Buffer.from(text)]
  if (body.length > 127) throw new Error('a longer section needs a longer size')
  return Buffer.from([0, body.length, ...body])
}

function build() {
  const folder = mkdtempSync(path.join(tmpdir(), 'quiet-wasm-'))
  try {
    const out = path.join(folder, 'quiet.wasm')
    const { status, error } = spawnSync('clang', [
      ...FLAGS, '-Iwasm/include', '-Iinclude', '-Ithird_party/minimp3', ...SOURCES, '-o', out,
    ], { cwd: native, stdio: 'inherit' })
    if (error || status !== 0) throw error ?? new Error('clang could not build the engine')
    const made = Buffer.concat([readFileSync(out), section(SECTION, sourceDigest())])
    new WebAssembly.Module(made)
    writeFileSync(WASM, made)
    console.log(`${path.relative(process.cwd(), WASM)}: ${made.length} bytes`)
  } finally {
    rmSync(folder, { recursive: true })
  }
}

if (process.argv[1] === fileURLToPath(import.meta.url)) build()
