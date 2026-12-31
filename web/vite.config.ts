import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import { agsl } from './scripts/agsl.mjs'
import { offlineList } from './scripts/offline-list.mjs'

/** The site serves the reader from /app/ (`npm run build:site`). */
const base = process.env.VITE_BASE ?? '/'

export default defineConfig({
  plugins: [agsl(), react(), offlineList()],
  base,
  resolve: {
    alias: {
      // Built by `./gradlew :shared:jsBrowserProductionLibraryDistribution`.
      '@bq/shared': decodeURIComponent(
        new URL(
          '../shared/build/dist/js/productionLibrary/BeautifulQuran-shared.mjs',
          import.meta.url,
        ).pathname,
      ),
    },
  },
  server: {
    port: 5173,
  },
  optimizeDeps: {
    // sql.js publishes UMD browser files. Pre-bundling creates the ESM default
    // export Vite's dev server needs instead of serving that raw UMD file.
    // Gapless-5 is the same class of UMD package (developer-flag transport).
    include: ['sql.js', '@regosen/gapless-5'],
  },
  build: {
    // Gzipping every chunk only to print its size costs about a second.
    reportCompressedSize: false,
  },
  test: {
    globals: true,
    environment: 'node',
    include: ['src/**/*.test.ts'],
    // Each file gets its own module graph and globals. Sharing them was faster,
    // but files that stub `window`/`document` or import a library with global
    // state then passed or failed by which ran first, and the deploy build
    // (which runs these tests) failed on Cloudflare's order alone.
    pool: 'threads',
  },
})
