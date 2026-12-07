/**
 * "‹ Back to {chapter} · {surah:ayah}" after a Root Viewer concordance jump —
 * Android `BackToOriginPill` / `ReturnPill`: the reader's green action wash in
 * the same language as the NEXT / Open pill (44 px stadium, sans verb, 1.6
 * stroke chevron), never gold — gold stays Quranic ornament. Tap returns; a
 * hand move arms the 30 s fade.
 */
import {
  backToPlaceAyahLabel,
  backToPlaceChapterLabel,
  backToPlaceLabel,
} from '../root/backToPlace'
import { returnToPlace, useBackToPlaceTarget } from '../root/backToPlaceStore'
import './backToPlacePill.css'

export function BackToPlacePill() {
  const target = useBackToPlaceTarget()
  if (!target) return null
  return (
    <button
      type="button"
      className="back-to-place"
      aria-label={backToPlaceLabel(target)}
      onClick={returnToPlace}
    >
      <svg className="back-to-place-chevron" viewBox="0 0 18 18" aria-hidden="true">
        <path
          d="M11.2 4 L6.8 9 L11.2 14"
          fill="none"
          stroke="currentColor"
          strokeWidth="1.6"
          strokeLinecap="round"
          strokeLinejoin="round"
        />
      </svg>
      <span className="back-to-place-label">Back to {backToPlaceChapterLabel(target)}</span>
      <span className="back-to-place-detail">{` · ${backToPlaceAyahLabel(target)}`}</span>
    </button>
  )
}
