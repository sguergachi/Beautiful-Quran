import { useEffect, useState } from 'react'

/** True while [active], and for [ms] after, so what it mounts can leave. */
export function useLinger(active: boolean, ms: number): boolean {
  const [shown, setShown] = useState(active)
  useEffect(() => {
    if (active) {
      setShown(true)
      return
    }
    const done = window.setTimeout(() => setShown(false), ms)
    return () => window.clearTimeout(done)
  }, [active, ms])
  return active || shown
}
