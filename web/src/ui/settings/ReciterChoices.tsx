import type { ReactNode } from 'react'
import { reciterAudioLine, type Reciter } from '../../data/models'
import { PaperChoiceList } from '../kit/PaperChoiceList'

export type ReciterChoicesProps = {
  reciters: Reciter[]
  selectedId: number
  onSelect: (id: number) => void
  /** Under each voice, in the names' column: the Reciters page's download line. */
  footer?: (reciter: Reciter) => ReactNode
  /** Under the whole voice, past its chevron: the Reciters page's gauge and chapters. */
  below?: (reciter: Reciter) => ReactNode
  /** When set, a tap on the voice opens its chapters; only the nuqta chooses. */
  open?: (reciter: Reciter) => { expanded: boolean; label: string; onToggle: () => void }
}

/**
 * Android's voice rows: a nuqta selects; every voice sets its facts (style,
 * audio quality, source) on a second line so rows share one height. No star:
 * Android's favourites fill the player's quick picker, which the web player
 * does not have, so a star here would do nothing.
 */
export function ReciterChoices({ reciters, selectedId, onSelect, footer, below, open }: ReciterChoicesProps) {
  return (
    <div className="reciter-choices">
      <PaperChoiceList
        aria-label="Reciter"
        value={String(selectedId)}
        options={reciters.map((reciter) => ({
          value: String(reciter.id),
          label: reciter.name,
          description: reciterAudioLine(reciter),
          footer: footer?.(reciter),
          below: below?.(reciter),
          open: open?.(reciter),
        }))}
        onChange={(id) => onSelect(Number(id))}
      />
    </div>
  )
}
