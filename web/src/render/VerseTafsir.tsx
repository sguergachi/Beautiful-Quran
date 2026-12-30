/**
 * A scholar's ḥāshiya under the verse — Android `VerseTafsir` (docs/ANNOTATIONS.md).
 * Folded it is three lines; a tap unfolds it where it stands, a page's worth at a time,
 * and a tap anywhere on it folds it, as does the pill floating at the page's foot.
 */
import { useEffect, useLayoutEffect, useRef, useState } from 'react'
import { openTafsirs } from './openTafsirs'
import { tafsirBlocksShown, type TafsirPassage } from '../shared/Tafsir'

export function VerseTafsir({ passage, hidden, onGatherTap }: {
  passage: TafsirPassage
  /** Recitation clears commentary off the sheet. */
  hidden: boolean
  /** While gathering, every tap chooses the verse instead. */
  onGatherTap?: () => void
}) {
  const [unfolds, setUnfolds] = useState(0)
  const root = useRef<HTMLElement>(null)
  // Folded from deep inside, the page would land some verses on: show this verse again.
  const folded = useRef(false)
  useLayoutEffect(() => {
    if (!folded.current) return
    folded.current = false
    const verse = root.current?.closest<HTMLElement>('.ayah-block')
    const scroller = root.current?.closest<HTMLElement>('.scroll')
    if (!verse || !scroller) return
    if (verse.getBoundingClientRect().top < scroller.getBoundingClientRect().top) verse.scrollIntoView({ block: 'start' })
  }, [unfolds])
  const close = () => {
    folded.current = true
    setUnfolds(0)
  }
  const isOpen = unfolds > 0
  useEffect(() => (isOpen && root.current ? openTafsirs.add(root.current, close) : undefined), [isOpen])
  const step = onGatherTap ?? (() => setUnfolds(unfolds + 1))
  const fold = onGatherTap ?? (() => {
    // Text being selected to copy is not a tap.
    if (window.getSelection()?.toString()) return
    close()
  })
  const blocks = unfolds === 0 ? [] : passage.blocks()
  const shown = tafsirBlocksShown(blocks, unfolds)
  const more = shown < blocks.length
  return (
    <aside ref={root} className="verse-tafsir" data-hidden={hidden || undefined} inert={hidden}>
      <div className="verse-tafsir-inner" onClick={unfolds === 0 ? step : fold}>
        <button
          type="button"
          className="verse-tafsir-label"
          aria-expanded={unfolds > 0}
          onClick={(event) => {
            event.stopPropagation()
            if (unfolds === 0) step()
            else fold()
          }}
        >
          Ibn Kathir{passage.fromAyah === passage.toAyah ? '' : ` · verses ${passage.fromAyah}–${passage.toAyah}`}
        </button>
        {unfolds === 0 ? <p className="verse-tafsir-excerpt">{passage.excerpt()}</p> : (
          <>
            {blocks.slice(0, shown).map((block, index) => (
              <p key={index} dir="auto" lang={block.kind === 'arabic' ? 'ar' : undefined} data-kind={block.kind}>
                {block.text}
              </p>
            ))}
            {more ? (
              <button
                type="button"
                className="verse-tafsir-action"
                onClick={(event) => {
                  event.stopPropagation()
                  step()
                }}
              >
                Read on
              </button>
            ) : null}
          </>
        )}
      </div>
    </aside>
  )
}
