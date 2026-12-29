import { useEffect, useState, type CSSProperties } from 'react'
import type { ThemeMode } from '../../data/settings'
import { THEME_TOKENS } from '../theme/tokens'

type Swatch = { paper: string; gold: string }

/** Main paper colour and gold for each theme (Android `ThemeColorPreview`). */
export function themeSwatch(mode: ThemeMode, systemDark: boolean): Swatch {
  return THEME_TOKENS[mode === 'system' ? (systemDark ? 'dark' : 'light') : mode]
}

/** A small sample of the theme's paper edged with a hairline of its gold. */
export function ThemeSwatches({ mode }: { mode: ThemeMode }) {
  const [systemDark, setSystemDark] = useState(() =>
    typeof window !== 'undefined'
      ? window.matchMedia('(prefers-color-scheme: dark)').matches
      : false,
  )

  useEffect(() => {
    const mq = window.matchMedia('(prefers-color-scheme: dark)')
    const onChange = () => setSystemDark(mq.matches)
    mq.addEventListener('change', onChange)
    return () => mq.removeEventListener('change', onChange)
  }, [])

  const { paper, gold } = themeSwatch(mode, systemDark)
  return (
    <span
      className="theme-paint"
      aria-hidden="true"
      style={
        {
          background: paper,
          '--swatch-gilt': gold,
        } as CSSProperties
      }
    />
  )
}
