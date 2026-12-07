import type { ReactNode } from 'react'
import { reciterAudioLine, type Reciter } from '../../data/models'
import { PaperChoiceList } from '../kit/PaperChoiceList'
import { paperToggleHaptic } from '../kit/paperHaptics'

export type ReciterChoicesProps = {
  reciters: Reciter[]
  selectedId: number
  onSelect: (id: number) => void
  favorites?: number[]
  onToggleFavorite?: (id: number) => void
  /** Under each voice, in the names' column: the Reciters page's download line. */
  footer?: (reciter: Reciter) => ReactNode
}

/** Android's voice rows: a nuqta selects; a separate star keeps a favorite. */
export function ReciterChoices({ reciters, selectedId, onSelect, favorites, onToggleFavorite, footer }: ReciterChoicesProps) {
  return (
    <div className="reciter-choices">
    <PaperChoiceList
      aria-label="Reciter"
      value={String(selectedId)}
      options={reciters.map((reciter) => {
        const style = reciter.style !== 'Murattal' ? reciter.style : undefined
        const favorite = favorites?.includes(reciter.id) ?? false
        const name = style ? `${reciter.name} (${style})` : reciter.name
        return {
          value: String(reciter.id),
          label: reciter.name,
          // The full list sets every voice's facts (style, audio quality, source)
          // on a second line so rows share one height; favourites stay one line.
          description: onToggleFavorite ? reciterAudioLine(reciter) : undefined,
          footer: footer?.(reciter),
          trailing: onToggleFavorite ? (
            <button
              type="button"
              className="reciter-favorite"
              aria-label={`${favorite ? 'Remove' : 'Add'} ${name} ${favorite ? 'from' : 'to'} favorites`}
              aria-pressed={favorite}
              onClick={() => {
                paperToggleHaptic(!favorite)
                onToggleFavorite(reciter.id)
              }}
            >
              <svg viewBox="0 0 24 24" width="22" height="22" aria-hidden="true">
                <path
                  d="m12 3 2.8 5.7 6.3.9-4.5 4.4 1.1 6.2-5.7-3-5.7 3 1.1-6.2L2.9 9.6l6.3-.9Z"
                  fill={favorite ? 'currentColor' : 'none'}
                  stroke="currentColor"
                  strokeWidth="1.6"
                  strokeLinejoin="round"
                />
              </svg>
            </button>
          ) : undefined,
        }
      })}
      onChange={(id) => onSelect(Number(id))}
    />
    </div>
  )
}
