/**
 * Tells a reader still running an older build that a newer one is published.
 * An installed app can sit in memory for days, and the worker's own file does
 * not change with a deploy, so the page asks: does the server's index.html
 * still name the files this page is made of?
 */
import { useEffect, useState } from 'react'

/** Often enough for a page left open; a return to the app asks at once. */
const ASK_EVERY_MS = 30 * 60 * 1000
/** Switching in and out of the app must not fetch every time. */
const NOT_AGAIN_WITHIN_MS = 60 * 1000

/** The hashed script and stylesheets [html] is made of. */
export function builtFiles(html: string): string[] {
  return [...html.matchAll(/(?:src|href)="([^"]*\/assets\/[^"]+\.(?:js|css))"/g)].map((match) => match[1]!)
}

/** Whether [html] is a different build from the one made of [running]. */
export function isNewerBuild(html: string, running: readonly string[]): boolean {
  const served = builtFiles(html)
  // Anything that is not the reader's page (an error, a portal) says nothing.
  return running.length > 0 && served.length > 0 && served.some((file) => !running.includes(file))
}

export function useUpdateReady(): boolean {
  const [ready, setReady] = useState(false)
  useEffect(() => {
    // The dev server's page has no hashed files, and reloads itself.
    const running = builtFiles(document.head.innerHTML)
    if (ready || running.length === 0) return
    let asked = 0
    const ask = () => {
      if (document.visibilityState !== 'visible' || Date.now() - asked < NOT_AGAIN_WITHIN_MS) return
      asked = Date.now()
      void fetch(import.meta.env.BASE_URL, { cache: 'no-store' })
        .then(async (res) => {
          if (res.ok && isNewerBuild(await res.text(), running)) setReady(true)
        })
        // Offline: ask again later.
        .catch(() => undefined)
    }
    ask()
    const timer = window.setInterval(ask, ASK_EVERY_MS)
    document.addEventListener('visibilitychange', ask)
    window.addEventListener('online', ask)
    return () => {
      window.clearInterval(timer)
      document.removeEventListener('visibilitychange', ask)
      window.removeEventListener('online', ask)
    }
  }, [ready])
  return ready
}
