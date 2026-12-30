// Builds the web reader into _site/app/, beside the product page that
// scripts/stage_site.mjs has staged. Cloudflare runs both on every deploy
// (wrangler.jsonc `build`), on a machine with Node but no Java or Android SDK:
// so the JDK comes along, and Gradle is told to leave Android out of it.
import { execFileSync } from 'node:child_process'
import { createHash } from 'node:crypto'
import { existsSync, mkdirSync, mkdtempSync, readFileSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'

const JDK = {
  url: 'https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.13.1%2B2/OpenJDK21U-jdk_x64_linux_hotspot_21.0.13.1_2.tar.gz',
  sha256: 'bb8a93f9ae6e7a693b2b721e85dbeff26ae1a77447985a8d7afcdd9c7cf6222e',
}
/** Cloudflare refuses any single file larger than this. */
const LARGEST_FILE = 25 * 1024 * 1024

const root = join(dirname(fileURLToPath(import.meta.url)), '..')
const web = join(root, 'web')
const app = join(root, '_site', 'app')

const run = (command, args, options = {}) => {
  console.log(`> ${command} ${args.join(' ')}`)
  execFileSync(command, args, { cwd: root, stdio: 'inherit', ...options })
}

/** A JAVA_HOME holding Java 21: this machine's, or one fetched for the build. */
async function javaHome() {
  const here = process.env.JAVA_HOME
  if (here && existsSync(join(here, 'release')) && /JAVA_VERSION="21\./.test(readFileSync(join(here, 'release'), 'utf8'))) return here
  const response = await fetch(JDK.url)
  if (!response.ok) throw new Error(`The JDK: HTTP ${response.status}`)
  const archive = Buffer.from(await response.arrayBuffer())
  const digest = createHash('sha256').update(archive).digest('hex')
  if (digest !== JDK.sha256) throw new Error(`The JDK is not the one expected: ${digest}`)
  const home = mkdtempSync(join(tmpdir(), 'jdk-21-'))
  const file = join(home, 'jdk.tar.gz')
  writeFileSync(file, archive)
  run('tar', ['-xzf', file, '-C', home, '--strip-components=1'])
  return home
}

run('./gradlew', ['--no-daemon', ':shared:jsBrowserProductionLibraryDistribution'], {
  env: { ...process.env, JAVA_HOME: await javaHome(), BQ_SHARED_ONLY: '1' },
})
if (process.env.CI || !existsSync(join(web, 'node_modules'))) run('npm', ['ci', '--no-audit', '--no-fund'], { cwd: web })
// Nothing reaches readers that fails its tests.
run('npm', ['test', '--', '--reporter=dot'], { cwd: web })
mkdirSync(app, { recursive: true })
run('npm', ['run', 'build:site'], { cwd: web })

const listed = JSON.parse(readFileSync(join(app, 'offline.json'), 'utf8'))
for (const name of ['index.html', 'sw.js', 'lexicon.db', 'timings/1.json', ...listed]) {
  const file = join(app, name)
  if (!existsSync(file)) throw new Error(`The reader was built without ${name}`)
  if (readFileSync(file).length > LARGEST_FILE) throw new Error(`${name} is too large for Cloudflare to serve`)
}
if (!readFileSync(join(app, 'index.html'), 'utf8').includes('/app/assets/')) throw new Error('The reader is not built for /app/')
writeFileSync(join(root, '_site', '_headers'), [
  // Named by their contents, so never out of date.
  '/app/assets/*',
  '  Cache-Control: public, max-age=31536000, immutable',
  // Cloudflare compresses by type, and not the type it gives a .db: this binary
  // one it does, which takes quran.db from 18 MB to about 6 on the way out.
  '/app/*.db',
  '  Content-Type: application/x-protobuf',
  '',
].join('\n'))
console.log(`Built the reader into _site/app/ (${listed.length} files kept for offline)`)
