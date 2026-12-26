import { appStore } from '../../store/appStore'

export type SettingsLeaf = 'main' | 'reciters' | 'playback' | 'customize'

let requested: SettingsLeaf | null = null

/** Opens Settings already on [page] — the reader More panel's rows. */
export function openSettingsPage(page: SettingsLeaf) {
  requested = page
  appStore.setSheet('settings')
}

/** The leaf Settings was just asked to open on; asked once. */
export function takeSettingsPageRequest(): SettingsLeaf | null {
  const asked = requested
  requested = null
  return asked
}
