/** Android `FoldTafsirPill`: closes the open tafsir being read, however deep into it the page is. */
import { useEffect, useState, useSyncExternalStore } from 'react'
import { openTafsirs } from '../../render/openTafsirs'
import { tafsirIndexToFold } from '../../shared/Tafsir'
import { ReturnPill } from './ReturnPill'

export function FoldTafsirPill() {
  const open = useSyncExternalStore(openTafsirs.subscribe, openTafsirs.get)
  const [reading, setReading] = useState<HTMLElement | null>(null)
  useEffect(() => {
    // Folded, as nearly always, nothing follows the scroll.
    if (open.size === 0) return setReading(null)
    const passages = [...open.keys()]
    const page = passages[0].closest('.scroll')
    if (!page) return
    let frame = 0
    const measure = () => {
      frame = 0
      const index = tafsirIndexToFold(passages.map((passage) => passage.getBoundingClientRect()), page.getBoundingClientRect())
      setReading(passages[index] ?? null)
    }
    const schedule = () => { frame ||= requestAnimationFrame(measure) }
    measure()
    page.addEventListener('scroll', schedule, { passive: true })
    const resized = new ResizeObserver(schedule)
    for (const passage of [page, ...passages]) resized.observe(passage)
    return () => {
      page.removeEventListener('scroll', schedule)
      resized.disconnect()
      cancelAnimationFrame(frame)
    }
  }, [open])
  const fold = reading && open.get(reading)
  return fold ? <ReturnPill label="Fold" heading="up" description="Fold the tafsir" onClick={fold} /> : null
}
