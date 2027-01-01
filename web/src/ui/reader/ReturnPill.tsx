/**
 * The reader's floating "take me back" control (Android `ReturnPill`): the
 * green action wash in the same language as the NEXT / Open pill (44 px
 * stadium, sans verb, 1.6 stroke chevron leading; the update prompt swaps the
 * chevron for a refresh mark), never gold — gold stays Quranic ornament.
 */
import {
  backToPlaceAyahLabel,
  backToPlaceChapterLabel,
  backToPlaceLabel,
} from '../root/backToPlace'
import { returnToPlace, useBackToPlaceTarget } from '../root/backToPlaceStore'
import './returnPill.css'

const CHEVRON = {
  back: 'M11.2 4 L6.8 9 L11.2 14',
  up: 'M4 11.2 L9 6.8 L14 11.2',
  down: 'M4 6.8 L9 11.2 L14 6.8',
}

/** Lucide's clockwise refresh arrow, fitted to the 18-unit mark. */
const REFRESH_PATHS = [
  'M15.75 9a6.75 6.75 0 1 1-6.75-6.75c1.89 0 3.7.75 5.06 2.06L15.75 6',
  'M15.75 2.25v3.75h-3.75',
]

export function ReturnPill({ label, detail, heading, description, onClick, onDismiss, dismissLabel = 'Stay here' }: {
  label: string
  /** The destination's reference, in green ink. */
  detail?: string
  heading: keyof typeof CHEVRON | 'refresh'
  description: string
  onClick: () => void
  /** Adds a quiet × as its own target at the end. */
  onDismiss?: () => void
  dismissLabel?: string
}) {
  return (
    <div className="return-pill">
      <button type="button" className="return-pill-go" aria-label={description} onClick={onClick}>
        <svg
          className="return-pill-chevron"
          viewBox="0 0 18 18"
          width="18"
          height="18"
          preserveAspectRatio="xMidYMid meet"
          aria-hidden="true"
        >
          {heading === 'refresh' ? (
            REFRESH_PATHS.map((d) => <path key={d} d={d} />)
          ) : (
            <path d={CHEVRON[heading]} />
          )}
        </svg>
        <span className="return-pill-label">{label}</span>
        {detail ? <span className="return-pill-detail">{` · ${detail}`}</span> : null}
      </button>
      {onDismiss ? (
        <button type="button" className="return-pill-dismiss" aria-label={dismissLabel} onClick={onDismiss}>
          <svg viewBox="0 0 44 44" aria-hidden="true">
            <path d="M18 18 L26 26 M18 26 L26 18" />
          </svg>
        </button>
      ) : null}
    </div>
  )
}

/** "‹ Back to {chapter} · {surah:ayah}" after a Root Viewer concordance jump.
 * Tap returns; a hand move arms the 30 s fade. */
export function BackToPlacePill() {
  const target = useBackToPlaceTarget()
  if (!target) return null
  return (
    <ReturnPill
      label={`Back to ${backToPlaceChapterLabel(target)}`}
      detail={backToPlaceAyahLabel(target)}
      heading="back"
      description={backToPlaceLabel(target)}
      onClick={returnToPlace}
    />
  )
}
