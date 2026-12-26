/**
 * Changing the theme dissolves the whole screen at once — Android
 * `ThemeDissolve` (#996), here the View Transitions API's crossfade.
 * The resolved theme is applied to the document inside the transition so
 * the new snapshot already wears it; the store update follows, and App's
 * effect re-applies the same value (plus the theme-color meta).
 */
export function dissolveToTheme(mode: string, apply: () => void) {
  const doc = document as Document & {
    startViewTransition?: (update: () => void) => {
      ready?: Promise<void>
      finished?: Promise<void>
    }
  }
  const reduced = window.matchMedia('(prefers-reduced-motion: reduce)').matches
  if (typeof doc.startViewTransition !== 'function' || reduced) {
    apply()
    return
  }
  const transition = doc.startViewTransition(() => {
    // Mirrors App.resolveTheme for the document attribute only.
    const resolved =
      mode === 'system'
        ? window.matchMedia('(prefers-color-scheme: dark)').matches
          ? 'dark'
          : 'light'
        : mode
    if (resolved === 'light') document.documentElement.removeAttribute('data-theme')
    else document.documentElement.setAttribute('data-theme', resolved)
    apply()
  })
  transition?.ready?.catch(() => {})
  transition?.finished?.catch(() => {})
}
