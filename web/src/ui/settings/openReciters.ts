import { appStore } from '../../store/appStore'

let requested = false

/** Turns to Settings already open on its Reciters leaf (the player's picker). */
export function openReciters() {
  requested = true
  appStore.setSheet('settings')
}

/** Whether Settings was just asked to open on Reciters; asked once. */
export function takeRecitersRequest(): boolean {
  const asked = requested
  requested = false
  return asked
}
