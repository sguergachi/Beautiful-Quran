import { install, useInstallWay } from '../../install'

/** Settings' row for the home screen. No chevron: it opens no page. */
export function InstallRow() {
  const way = useInstallWay()
  if (way == null) return null
  const copy = (
    <span className="settings-nav-copy">
      <span className="settings-nav-label">Install app</span>
      <span className="settings-nav-note">
        {way === 'share' ? 'Tap Share, then Add to Home Screen' : 'Opens from your home screen, even offline'}
      </span>
    </span>
  )
  return way === 'share' ? (
    <div className="settings-nav settings-nav-still">{copy}</div>
  ) : (
    <button type="button" className="settings-nav" onClick={install}>
      {copy}
    </button>
  )
}
