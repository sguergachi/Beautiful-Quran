export interface NavigatorMediaIdentity {
  userAgent: string
  platform: string
  maxTouchPoints: number
}

/**
 * Phones and tablets recite with the screen locked, which only a media element
 * survives: iOS stops Web Audio there, and Android gives it no media session to
 * keep the browser alive. A "desktop site" request hides Android's name but not
 * its ARM platform.
 */
export function needsLockScreenAudio(identity: NavigatorMediaIdentity = navigator): boolean {
  return isIOSMediaEnvironment(identity) || /Android/.test(identity.userAgent) ||
    (/^Linux (arm|aarch)/.test(identity.platform) && identity.maxTouchPoints > 0)
}

/**
 * True for iPhone/iPad browsers and home-screen apps. Modern iPads identify
 * as MacIntel, so touch capability is required for that branch.
 */
export function isIOSMediaEnvironment(
  identity: NavigatorMediaIdentity = navigator,
): boolean {
  return (
    /iPad|iPhone|iPod/.test(identity.userAgent) ||
    (identity.platform === 'MacIntel' && identity.maxTouchPoints > 1)
  )
}
