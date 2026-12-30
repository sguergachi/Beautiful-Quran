/**
 * The head of a scholar's ḥāshiya under the verse, three lines of it — Android `VerseTafsir`
 * (docs/ANNOTATIONS.md). A tap opens the whole of it on its own page.
 */
import type { TafsirPassage } from '../shared/Tafsir'

export function VerseTafsir({ passage, hidden, onOpen }: {
  passage: TafsirPassage
  /** Recitation clears commentary off the sheet. */
  hidden: boolean
  /** With the point tapped, which is the button's middle from the keyboard. */
  onOpen: (at: { x: number; y: number }) => void
}) {
  return (
    <aside className="verse-tafsir" data-hidden={hidden || undefined} inert={hidden}>
      <button
        type="button"
        className="verse-tafsir-inner"
        onClick={(event) => {
          const box = event.currentTarget.getBoundingClientRect()
          onOpen(event.detail > 0
            ? { x: event.clientX, y: event.clientY }
            : { x: box.left + box.width / 2, y: box.top + box.height / 2 })
        }}
      >
        <span className="verse-tafsir-label">
          {passage.scholar}{passage.fromAyah === passage.toAyah ? '' : ` · verses ${passage.fromAyah}–${passage.toAyah}`}
        </span>
        <span className="verse-tafsir-excerpt">{passage.excerpt()}</span>
      </button>
    </aside>
  )
}
