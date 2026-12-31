import { useSyncExternalStore } from 'react'
import { isIOSMediaEnvironment } from './playback/iosMedia'

/** Chromium's offer to install; Safari and Firefox have none. */
interface InstallPromptEvent extends Event {
  prompt(): Promise<unknown>
}

/**
 * How this browser can put the reader on the home screen: asked from the page,
 * by hand from iOS's Share menu, or not at all (already installed included).
 */
export type InstallWay = 'prompt' | 'share' | null

export function installWay(offered: boolean, installed: boolean, ios: boolean): InstallWay {
  if (installed) return null
  if (offered) return 'prompt'
  return ios ? 'share' : null
}

let offer: InstallPromptEvent | null = null
const listeners = new Set<() => void>()

function setOffer(next: InstallPromptEvent | null) {
  offer = next
  for (const listener of listeners) listener()
}

/** Before the first render: the browser makes its offer once, while the page loads. */
export function listenForInstall(): void {
  window.addEventListener('beforeinstallprompt', (event) => {
    // Settings holds the offer, so no banner lands over the page.
    event.preventDefault()
    setOffer(event as InstallPromptEvent)
  })
  window.addEventListener('appinstalled', () => setOffer(null))
}

/** An offer can be put once; the browser makes another if it is turned down. */
export function install(): void {
  const current = offer
  setOffer(null)
  void current?.prompt().catch(() => undefined)
}

function runsInstalled(): boolean {
  return window.matchMedia('(display-mode: standalone), (display-mode: fullscreen)').matches ||
    (navigator as Navigator & { standalone?: boolean }).standalone === true
}

export function useInstallWay(): InstallWay {
  return useSyncExternalStore(
    (listener) => {
      listeners.add(listener)
      return () => listeners.delete(listener)
    },
    () => installWay(offer != null, runsInstalled(), isIOSMediaEnvironment()),
  )
}
